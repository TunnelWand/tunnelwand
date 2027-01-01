use axum::{
    extract::{
        ws::{Message, WebSocket, WebSocketUpgrade},
        Path, Query, State,
    },
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Json, Response},
};
use futures::{SinkExt, StreamExt};
use std::time::Duration;
use tokio::sync::{broadcast, mpsc, watch};

use crate::features::auth::domain::Claims;
use crate::features::auth::handlers::{authenticate_token, extract_bearer};
use crate::features::server::router::ServerState;
use crate::features::watchtogether::{domain::SyncMessage, service};

/// Drift beyond which a follower is considered genuinely out of sync.
///
/// Correcting drift by seeking is a positive feedback loop unless it is damped:
/// a seek rebuffers, the rebuffer causes more drift, which triggers another
/// seek. Widening this threshold alone only delays the onset — the three
/// devices below are what actually break the loop. Values follow Syncplay
/// (4s rewind / 5s fast-forward, sustained 3.25s, +0.25s overshoot) and
/// Jellyfin (1.5s post-correction lockout).
const MAX_DRIFT_SECS: f64 = 4.0;

/// A single bad sample must never move anyone. The client has to stay out of
/// sync continuously for this long before we act.
const DRIFT_SUSTAIN_MS: i64 = 3_000;

/// After correcting, ignore this client's reports entirely — otherwise we
/// measure the rebuffer our own seek just caused and correct again.
const CORRECTION_LOCKOUT_MS: i64 = 2_000;

/// Seek slightly PAST the target: the seek itself takes time, so landing
/// exactly on the target means arriving already late.
const SEEK_OVERSHOOT_SECS: f64 = 0.25;

/// Per-connection damping state for drift correction.
#[derive(Default)]
struct SyncCorrectionState {
    /// When this client first went out of sync (cleared once back in sync).
    out_of_sync_since_ms: Option<i64>,
    /// When we last corrected it.
    last_correction_ms: Option<i64>,
}

const BROADCAST_CAPACITY: usize = 256;
const CLIENT_CHANNEL_CAPACITY: usize = 100;
/// Client messages are tiny; this stops one frame from allocating megabytes.
const MAX_MESSAGE_BYTES: usize = 8 * 1024;
/// A client that cannot take a message for this long is disconnected.
const PING_EVERY: Duration = Duration::from_secs(60);
const SEND_TIMEOUT: Duration = Duration::from_secs(10);
/// How often an idle socket is checked for revocation or departure.
const ACCESS_RECHECK: Duration = Duration::from_secs(1);

#[derive(serde::Deserialize)]
pub struct WsTokenQuery {
    token: Option<String>,
}

/// Get (or lazily create) the broadcast channel for a single session.
async fn session_channel(state: &ServerState, session_id: &str) -> broadcast::Sender<String> {
    let mut channels = state.app_state.sync_channels.write().await;
    channels
        .entry(session_id.to_string())
        .or_insert_with(|| broadcast::channel(BROADCAST_CAPACITY).0)
        .clone()
}

pub async fn syncplay_ws_handler(
    State(state): State<ServerState>,
    Path(session_id): Path<String>,
    Query(query): Query<WsTokenQuery>,
    headers: HeaderMap,
    ws: WebSocketUpgrade,
) -> Response {
    // `?token=` is kept for clients that cannot set headers on the upgrade.
    let Some(token) = extract_bearer(&headers).or(query.token.as_deref()) else {
        return (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!({"error": "Missing authentication token"})),
        )
            .into_response();
    };

    let claims = match authenticate_token(token, &state.app_state).await {
        Ok(auth) => auth.0,
        Err(rejection) => return *rejection,
    };
    let (device_id, device_name) = (claims.sub.clone(), claims.device_name.clone());

    // Existence is not enough to let a socket in. This stream both carries
    // `SessionUpdate` (the whole `WatchSession`, invite code and chat
    // transcript included) and accepts Play/Pause/Seek, so a device that
    // never joined must not be able to subscribe to it or drive playback.
    let Ok(session) = service::get_session(&state.app_state.watch_sessions, &session_id).await
    else {
        return (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({"error": "Session not found"})),
        )
            .into_response();
    };

    if !session.is_participant(&device_id) {
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({"error": "Join the session before connecting"})),
        )
            .into_response();
    }

    tracing::info!(
        "SyncPlay WS: upgrading connection for {} on session {}",
        device_name,
        session_id
    );
    // Subscribed before the upgrade so a stop that races it is not missed.
    let server_stopped = state.app_state.server_generation.subscribe();
    ws.max_message_size(MAX_MESSAGE_BYTES)
        .max_frame_size(MAX_MESSAGE_BYTES)
        .on_upgrade(move |socket| handle_socket(socket, state, session_id, claims, server_stopped))
}

/// Access is re-checked for as long as the socket lives: the device may be
/// revoked, or leave the session, long after the upgrade.
async fn still_allowed(state: &ServerState, session_id: &str, claims: &Claims) -> bool {
    if let Some(db) = state.app_state.database.read().await.as_ref() {
        if !db
            .is_session_current(&claims.sub, claims.sid.as_deref())
            .await
            .unwrap_or(false)
        {
            return false;
        }
    }
    service::get_session(&state.app_state.watch_sessions, session_id)
        .await
        .is_ok_and(|session| session.is_participant(&claims.sub))
}

async fn handle_socket(
    socket: WebSocket,
    state: ServerState,
    session_id: String,
    claims: Claims,
    mut server_stopped: watch::Receiver<u64>,
) {
    let (device_id, device_name) = (claims.sub.clone(), claims.device_name.clone());
    let (mut ws_sender, mut ws_receiver) = socket.split();
    let (tx, mut rx) = mpsc::channel::<String>(CLIENT_CHANNEL_CAPACITY);

    let event_tx = session_channel(&state, &session_id).await;
    let mut broadcast_rx = event_tx.subscribe();
    let mut correction = SyncCorrectionState::default();

    let mut send_task = tokio::spawn(async move {
        // Pings keep a quiet room's connection from being dropped as idle.
        let start = tokio::time::Instant::now() + PING_EVERY;
        let mut ping = tokio::time::interval_at(start, PING_EVERY);
        loop {
            let msg = tokio::select! {
                msg = rx.recv() => match msg {
                    Some(msg) => Message::Text(msg),
                    None => break,
                },
                _ = ping.tick() => Message::Ping(Vec::new()),
            };
            let sent = tokio::time::timeout(SEND_TIMEOUT, ws_sender.send(msg)).await;
            if !matches!(sent, Ok(Ok(()))) {
                break;
            }
        }
    });
    let mut recheck = tokio::time::interval(ACCESS_RECHECK);

    // Send the current session state so a joining client starts in sync.
    if let Ok(session) = service::get_session(&state.app_state.watch_sessions, &session_id).await {
        if let Ok(json) =
            serde_json::to_string(&SyncMessage::SessionUpdate(session.for_broadcast()))
        {
            let _ = tx.send(json).await;
        }
    }

    loop {
        tokio::select! {
            _ = &mut send_task => break,
            _ = server_stopped.changed() => break,
            _ = recheck.tick() => {
                if !still_allowed(&state, &session_id, &claims).await {
                    break;
                }
            }

            incoming = ws_receiver.next() => {
                match incoming {
                    Some(Ok(Message::Text(text))) => {
                        if !still_allowed(&state, &session_id, &claims).await {
                            break;
                        }
                        match serde_json::from_str::<SyncMessage>(&text) {
                            Ok(msg) => {
                                handle_sync_message(msg, &state, &session_id, &device_id, &device_name, &tx, &event_tx, &mut correction).await;
                            }
                            Err(e) => {
                                let error = SyncMessage::Error { message: format!("Parse error: {}", e) };
                                if let Ok(json) = serde_json::to_string(&error) {
                                    let _ = tx.send(json).await;
                                }
                            }
                        }
                    }
                    Some(Ok(Message::Close(_))) | None => break,
                    Some(Ok(_)) => {}
                    Some(Err(e)) => {
                        tracing::warn!("SyncPlay WS error for {}: {}", device_name, e);
                        break;
                    }
                }
            }

            broadcast_msg = broadcast_rx.recv() => {
                match broadcast_msg {
                    Ok(msg) => {
                        if !still_allowed(&state, &session_id, &claims).await {
                            break;
                        }
                        if tx.try_send(msg).is_err() {
                            break;
                        }
                    }
                    Err(broadcast::error::RecvError::Lagged(_)) => continue,
                    Err(broadcast::error::RecvError::Closed) => break,
                }
            }
        }
    }

    send_task.abort();

    // Drop the session's channel once the last subscriber disconnects.
    let mut channels = state.app_state.sync_channels.write().await;
    if let Some(sender) = channels.get(&session_id) {
        if sender.receiver_count() == 0 {
            channels.remove(&session_id);
        }
    }
}

async fn handle_sync_message(
    msg: SyncMessage,
    state: &ServerState,
    session_id: &str,
    device_id: &str,
    device_name: &str,
    tx: &mpsc::Sender<String>,
    event_tx: &broadcast::Sender<String>,
    correction: &mut SyncCorrectionState,
) {
    // Sessions created with host-only control ignore everyone else's transport
    // commands, including Buffering/Ready, which pause and resume the room.
    // SyncCheck stays open so followers can still be drift-corrected.
    if matches!(
        msg,
        SyncMessage::Play { .. }
            | SyncMessage::Pause { .. }
            | SyncMessage::Seek { .. }
            | SyncMessage::Buffering { .. }
            | SyncMessage::Ready { .. }
    ) {
        if let Ok(session) = service::get_session(&state.app_state.watch_sessions, session_id).await
        {
            if session.host_only_control && !session.is_host(device_id) {
                let error = SyncMessage::Error {
                    message: "Only the host can control playback in this session".to_string(),
                };
                if let Ok(json) = serde_json::to_string(&error) {
                    let _ = tx.send(json).await;
                }
                return;
            }
        }
    }

    let result = match msg {
        SyncMessage::Play { position_secs } => {
            service::update_playback(
                &state.app_state.watch_sessions,
                session_id,
                "playing",
                position_secs,
            )
            .await
        }
        SyncMessage::Pause { position_secs } => {
            service::update_playback(
                &state.app_state.watch_sessions,
                session_id,
                "paused",
                position_secs,
            )
            .await
        }
        SyncMessage::Seek { position_secs } => {
            let sessions = state.app_state.watch_sessions.read().await;
            let status = sessions
                .iter()
                .find(|s| s.id == session_id)
                .map(|s| s.status.clone())
                .unwrap_or_else(|| "paused".to_string());
            drop(sessions);

            service::update_playback(
                &state.app_state.watch_sessions,
                session_id,
                &status,
                position_secs,
            )
            .await
        }
        SyncMessage::Buffering { .. } => {
            service::handle_buffering(&state.app_state.watch_sessions, session_id).await
        }
        SyncMessage::Ready { .. } => {
            service::handle_ready(&state.app_state.watch_sessions, session_id).await
        }
        SyncMessage::Ping { client_sent_ms } => {
            let recv = crate::features::watchtogether::domain::now_ms();
            let pong = SyncMessage::Pong {
                client_sent_ms,
                server_recv_ms: recv,
                server_send_ms: crate::features::watchtogether::domain::now_ms(),
            };
            if let Ok(json) = serde_json::to_string(&pong) {
                let _ = tx.send(json).await;
            }
            return;
        }
        SyncMessage::SyncCheck { position_secs, .. } => {
            // The HOST defines the clock. Its reported position becomes the
            // session's truth, so the host is never corrected against an
            // idealised wall-clock that it can't keep up with (buffering,
            // decode jitter). Everyone else is measured against the host.
            if let Ok(session) =
                service::get_session(&state.app_state.watch_sessions, session_id).await
            {
                if session.is_host(device_id) {
                    let _ = service::update_playback(
                        &state.app_state.watch_sessions,
                        session_id,
                        &session.status,
                        position_secs,
                    )
                    .await;
                    return;
                }
            }

            // Correct only the drifting client, no broadcast — and only when
            // the drift is real, sustained, and we have not just corrected.
            if let Ok(session) =
                service::get_session(&state.app_state.watch_sessions, session_id).await
            {
                let now = crate::features::watchtogether::domain::now_ms();
                let server_position = session.effective_position_secs();
                let drift = (position_secs - server_position).abs();

                if drift <= MAX_DRIFT_SECS {
                    // Back in sync — forget any run of bad samples.
                    correction.out_of_sync_since_ms = None;
                    return;
                }

                // Cooldown: a seek rebuffers, and that rebuffer looks exactly
                // like drift. Measuring it would restart the loop.
                if correction
                    .last_correction_ms
                    .is_some_and(|at| now - at < CORRECTION_LOCKOUT_MS)
                {
                    return;
                }

                // Debounce: require the drift to persist, so one late or
                // stale sample can never trigger a disruptive seek.
                let since = *correction.out_of_sync_since_ms.get_or_insert(now);
                if now - since < DRIFT_SUSTAIN_MS {
                    return;
                }

                let target = server_position + SEEK_OVERSHOOT_SECS;
                tracing::debug!(
                    "SyncPlay: sustained drift {:.3}s for {}, correcting to {:.3}s",
                    drift,
                    device_name,
                    target
                );
                correction.last_correction_ms = Some(now);
                correction.out_of_sync_since_ms = None;

                let seek = SyncMessage::Seek {
                    position_secs: target,
                };
                if let Ok(json) = serde_json::to_string(&seek) {
                    let _ = tx.send(json).await;
                }
            }
            return;
        }
        SyncMessage::SessionUpdate(_) | SyncMessage::Error { .. } | SyncMessage::Pong { .. } => {
            tracing::warn!("SyncPlay WS: ignoring server-only message from client");
            return;
        }
    };

    match result {
        Ok(session) => {
            if let Ok(json) =
                serde_json::to_string(&SyncMessage::SessionUpdate(session.for_broadcast()))
            {
                let _ = event_tx.send(json);
            }
        }
        Err(e) => {
            if let Ok(json) = serde_json::to_string(&SyncMessage::Error { message: e }) {
                let _ = tx.send(json).await;
            }
        }
    }
}
