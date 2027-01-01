use axum::{
    extract::{Path, State},
    http::StatusCode,
    response::{IntoResponse, Json, Response},
};
use serde::{Deserialize, Serialize};

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::server::{
    media_lookup::{configured_library_roots, database_pool, ensure_video_id, json_error},
    router::ServerState,
};
use crate::features::watchtogether::{
    domain::{SessionMessage, SessionParticipant, WatchSession},
    service,
};

#[derive(Debug, Deserialize)]
pub struct CreateSyncPlaySessionRequest {
    name: Option<String>,
    video_id: Option<String>,
    video_path: Option<String>,
    host_only_control: Option<bool>,
    /// Optional headcount cap, host included. Omitted means uncapped, so a
    /// host who doesn't care never has to set it.
    max_participants: Option<usize>,
}

#[derive(Debug, Deserialize)]
pub struct UpdateSyncPlayVideoRequest {
    video_id: Option<String>,
    video_path: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct SetHostOnlyControlRequest {
    host_only_control: bool,
}

#[derive(Debug, Deserialize)]
pub struct JoinSyncPlaySessionRequest {
    invite_code: String,
}

#[derive(Debug, Deserialize)]
pub struct SendSyncPlayMessageRequest {
    text: String,
}

/// Session messages live in memory for the life of the session, so an
/// unbounded message is an unbounded allocation.
const MAX_SESSION_MESSAGE_CHARS: usize = 2000;

/// Join attempts allowed per device per minute.
///
/// Invite codes are 6 digits (see `INVITE_CODE_DIGITS`), so the keyspace is
/// only 10^6 and the code alone is not a strong secret. At this rate a single
/// device needs about ten weeks of sustained guessing to cover the space,
/// while sessions expire after half a day without playback.
pub const JOIN_RATE_LIMIT_PER_MINUTE: u32 = 10;

/// Largest headcount cap a host may set. Sessions are in-memory, so this
/// bounds what one request can make the server hold.
const MAX_PARTICIPANT_CAP: usize = 100;

/// Longest video reference (a path or an id) a session may store.
const MAX_VIDEO_REFERENCE_BYTES: usize = 4096;

#[derive(Debug, Serialize)]
struct SyncPlaySessionResponse {
    id: String,
    name: String,
    /// Empty for devices that have not joined. The lobby lists sessions for
    /// discovery, but handing the invite code to every paired device would
    /// make the join-by-code check meaningless.
    ///
    /// Redacted to `""` rather than omitted from the JSON on purpose: the
    /// Android DTO types this as a non-null `String` with a Kotlin default,
    /// and Gson does not apply Kotlin defaults — a missing key would leave a
    /// null in a field declared non-null and NPE at the use site.
    invite_code: String,
    video_id: String,
    video_path: String,
    video_name: String,
    thumbnail_path: Option<String>,
    thumbnail_url: Option<String>,
    host_name: String,
    participants: Vec<SyncPlayParticipantResponse>,
    state: String,
    position: i64,
    position_secs: f64,
    duration_secs: f64,
    host_only_control: bool,
    /// `null` when the session is uncapped.
    max_participants: Option<usize>,
    /// Whether the room is at its cap right now — lets a client grey out join
    /// without having to compare counts itself.
    is_full: bool,
    created_at: String,
}

#[derive(Debug, Serialize)]
struct SyncPlayParticipantResponse {
    id: String,
    name: String,
    is_host: bool,
    is_ready: bool,
}

#[derive(Debug, Serialize)]
struct LinkedDeviceResponse {
    device_id: String,
    device_name: String,
    ip_address: Option<String>,
    last_seen_at: String,
    is_online: bool,
    is_current_device: bool,
}

#[derive(Debug, sqlx::FromRow)]
struct LinkedDeviceRow {
    device_id: String,
    device_name: String,
    ip_address: Option<String>,
    last_seen_at: String,
    is_online: bool,
}

#[derive(Debug, Serialize)]
struct SyncPlayMessageResponse {
    id: String,
    sender_id: String,
    sender_name: String,
    text: String,
    created_at: String,
}

pub async fn syncplay_list_sessions_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
) -> impl IntoResponse {
    let sessions = service::list_sessions(&state.app_state.watch_sessions).await;
    Json(
        sessions
            .into_iter()
            .map(|session| to_syncplay_session_response(session, &claims.sub))
            .collect::<Vec<_>>(),
    )
    .into_response()
}

pub async fn syncplay_get_session_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
) -> impl IntoResponse {
    match service::get_session(&state.app_state.watch_sessions, &id).await {
        Ok(session) => Json(to_syncplay_session_response(session, &claims.sub)).into_response(),
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

pub async fn syncplay_create_session_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Json(body): Json<CreateSyncPlaySessionRequest>,
) -> impl IntoResponse {
    let video_reference = body
        .video_path
        .or(body.video_id)
        .unwrap_or_default()
        .trim()
        .to_string();
    let max_participants = body.max_participants;
    if let Some(cap) = max_participants {
        if cap == 0 {
            return json_error(
                StatusCode::BAD_REQUEST,
                "A session must allow at least one participant",
            );
        }
        if cap > MAX_PARTICIPANT_CAP {
            return json_error(
                StatusCode::BAD_REQUEST,
                format!("Participant cap must be {MAX_PARTICIPANT_CAP} or fewer"),
            );
        }
    }

    if video_reference.len() > MAX_VIDEO_REFERENCE_BYTES {
        return json_error(StatusCode::BAD_REQUEST, "Video reference is too long");
    }

    let device_id = claims.sub.clone();
    let video_metadata = if video_reference.is_empty() {
        ResolvedVideoMetadata::default()
    } else {
        match resolve_video_metadata(&state, &video_reference).await {
            Ok(metadata) => metadata,
            Err(response) => return *response,
        }
    };
    // No video reference means an idle room the host will point at something
    // later, so the empty path must not be stored as if it were a video.
    let video_path = Some(video_metadata.path).filter(|path| !path.is_empty());
    // Name the room after whatever it opens with, falling back to the host —
    // "<host>'s room" reads better in a list than a generic label.
    let name = body
        .name
        .filter(|value| !value.trim().is_empty())
        .or_else(|| video_metadata.name.clone())
        .unwrap_or_else(|| format!("{}'s room", claims.device_name));

    match service::create_session(
        &state.app_state.watch_sessions,
        name,
        video_path,
        video_metadata.name,
        video_metadata.duration_secs,
        video_metadata.thumbnail_path,
        device_id.clone(),
        claims.device_name,
        body.host_only_control.unwrap_or(false),
        max_participants,
    )
    .await
    {
        Ok(session) => Json(to_syncplay_session_response(session, &device_id)).into_response(),
        Err(e) => json_error(StatusCode::BAD_REQUEST, e),
    }
}

pub async fn syncplay_join_session_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Json(body): Json<JoinSyncPlaySessionRequest>,
) -> impl IntoResponse {
    // Codes are digits now, so accept whatever separators or spacing the user
    // typed (or a QR payload carried) and compare on the digits alone.
    let invite_code: String = body
        .invite_code
        .chars()
        .filter(|c| c.is_ascii_digit())
        .collect();
    if invite_code.is_empty() {
        return json_error(StatusCode::BAD_REQUEST, "Missing invite code");
    }

    let device_id = claims.sub.clone();

    // Bound invite-code guessing. Keyed by device rather than IP: joining
    // already requires a valid token, and several phones behind one NAT must
    // not share a budget.
    if !state.syncplay_join_limiter.check(&device_id).await {
        return json_error(
            StatusCode::TOO_MANY_REQUESTS,
            "Too many join attempts. Please try again in a minute.",
        );
    }

    match service::join_by_code(
        &state.app_state.watch_sessions,
        &invite_code,
        device_id.clone(),
        claims.device_name,
    )
    .await
    {
        Ok(session) => Json(to_syncplay_session_response(session, &device_id)).into_response(),
        Err(e) if e == "This session is full" => json_error(StatusCode::CONFLICT, e),
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

/// Repoints a session at a different video — used when the host opens
/// something else while a session is live, so it never goes stale.
pub async fn syncplay_update_video_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
    Json(body): Json<UpdateSyncPlayVideoRequest>,
) -> impl IntoResponse {
    let session = match service::get_session(&state.app_state.watch_sessions, &id).await {
        Ok(session) => session,
        Err(e) => return json_error(StatusCode::NOT_FOUND, e),
    };

    // Changing the video is always host-only: it resets everyone's playback.
    if !session.is_host(&claims.sub) {
        return json_error(
            StatusCode::FORBIDDEN,
            "Only the host can change the session video",
        );
    }

    let video_reference = body
        .video_path
        .or(body.video_id)
        .unwrap_or_default()
        .trim()
        .to_string();
    if video_reference.is_empty() {
        return json_error(StatusCode::BAD_REQUEST, "Missing video reference");
    }

    if video_reference.len() > MAX_VIDEO_REFERENCE_BYTES {
        return json_error(StatusCode::BAD_REQUEST, "Video reference is too long");
    }

    let metadata = match resolve_video_metadata(&state, &video_reference).await {
        Ok(metadata) => metadata,
        Err(response) => return *response,
    };
    let video_name = metadata.name.unwrap_or_else(|| "unknown".to_string());

    match service::update_video(
        &state.app_state.watch_sessions,
        &id,
        metadata.path,
        video_name,
        metadata.duration_secs,
        metadata.thumbnail_path,
    )
    .await
    {
        Ok(session) => {
            broadcast_session_update(&state, &id, &session).await;
            Json(to_syncplay_session_response(session, &claims.sub)).into_response()
        }
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

/// Push a session's state to every client on its playback-sync WebSocket.
async fn broadcast_session_update(state: &ServerState, session_id: &str, session: &WatchSession) {
    if let Some(sender) = state.app_state.sync_channels.read().await.get(session_id) {
        let update = crate::features::watchtogether::domain::SyncMessage::SessionUpdate(
            session.for_broadcast(),
        );
        if let Ok(json) = serde_json::to_string(&update) {
            let _ = sender.send(json);
        }
    }
}

/// Host-only: flip who is allowed to drive playback, after creation. Lets the
/// choice live on the session screen instead of being a decision the host has
/// to make up-front with no context.
pub async fn syncplay_set_control_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
    Json(body): Json<SetHostOnlyControlRequest>,
) -> impl IntoResponse {
    let session = match service::get_session(&state.app_state.watch_sessions, &id).await {
        Ok(session) => session,
        Err(e) => return json_error(StatusCode::NOT_FOUND, e),
    };

    if !session.is_host(&claims.sub) {
        return json_error(
            StatusCode::FORBIDDEN,
            "Only the host can change who controls playback",
        );
    }

    match service::set_host_only_control(
        &state.app_state.watch_sessions,
        &id,
        body.host_only_control,
    )
    .await
    {
        Ok(session) => {
            broadcast_session_update(&state, &id, &session).await;
            Json(to_syncplay_session_response(session, &claims.sub)).into_response()
        }
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

pub async fn syncplay_leave_session_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
) -> impl IntoResponse {
    match service::leave_session(&state.app_state.watch_sessions, &id, &claims.sub).await {
        Ok(()) => {
            // Tells those who stayed who is gone and who hosts now.
            if let Ok(session) = service::get_session(&state.app_state.watch_sessions, &id).await {
                broadcast_session_update(&state, &id, &session).await;
            }
            Json(serde_json::json!({ "success": true })).into_response()
        }
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

pub async fn syncplay_list_messages_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
) -> impl IntoResponse {
    match service::list_messages(&state.app_state.watch_sessions, &id, &claims.sub).await {
        Ok(messages) => Json(
            messages
                .into_iter()
                .map(to_syncplay_message_response)
                .collect::<Vec<_>>(),
        )
        .into_response(),
        Err(e) if e.starts_with("Join the session") => json_error(StatusCode::FORBIDDEN, e),
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

pub async fn syncplay_send_message_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
    Json(body): Json<SendSyncPlayMessageRequest>,
) -> impl IntoResponse {
    let text = body.text.trim().to_string();
    if text.is_empty() {
        return json_error(StatusCode::BAD_REQUEST, "Missing message text");
    }
    if text.chars().count() > MAX_SESSION_MESSAGE_CHARS {
        return json_error(
            StatusCode::BAD_REQUEST,
            format!("Message must be {MAX_SESSION_MESSAGE_CHARS} characters or fewer"),
        );
    }

    match service::send_message(
        &state.app_state.watch_sessions,
        &id,
        claims.sub,
        claims.device_name,
        text,
    )
    .await
    {
        Ok(message) => Json(to_syncplay_message_response(message)).into_response(),
        Err(e) if e.starts_with("Join the session") => json_error(StatusCode::FORBIDDEN, e),
        // The only other failure: no open session with this id.
        Err(e) => json_error(StatusCode::NOT_FOUND, e),
    }
}

/// `GET /api/v1/syncplay/sessions/:id/qr` — a scannable join code for the
/// session, so a guest does not have to be read six digits aloud.
///
/// Participants only, and for the same reason the invite code itself is: the
/// QR payload *is* the invite code.
pub async fn syncplay_session_qr_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(id): Path<String>,
) -> impl IntoResponse {
    let session = match service::get_session(&state.app_state.watch_sessions, &id).await {
        Ok(session) => session,
        Err(e) => return json_error(StatusCode::NOT_FOUND, e),
    };

    if !session.is_participant(&claims.sub) {
        return json_error(
            StatusCode::FORBIDDEN,
            "Join the session before sharing its code",
        );
    }

    let payload = serde_json::json!({
        "type": "syncplay_invite",
        "session_id": session.id,
        "invite_code": session.invite_code,
        "name": session.name,
    });

    match crate::shared::qr::generate_qr_base64(&payload.to_string()) {
        Ok(qr_base64) => Json(serde_json::json!({
            "qr_base64": qr_base64,
            "invite_code": session.invite_code,
        }))
        .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn syncplay_linked_devices_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };

    let rows = match sqlx::query_as::<_, LinkedDeviceRow>(
        "SELECT device_id,
                device_name,
                ip_address,
                last_seen_at,
                CASE WHEN (julianday('now') - julianday(last_seen_at)) * 24 * 60 < 5
                     THEN 1 ELSE 0 END as is_online
         FROM paired_devices
         WHERE is_revoked = 0
         ORDER BY last_seen_at DESC",
    )
    .fetch_all(&pool)
    .await
    {
        Ok(rows) => rows,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    };

    Json(
        rows.into_iter()
            .map(|row| LinkedDeviceResponse {
                is_current_device: row.device_id == claims.sub,
                ip_address: row.ip_address.filter(|_| row.device_id == claims.sub),
                device_id: row.device_id,
                device_name: row.device_name,
                last_seen_at: row.last_seen_at,
                is_online: row.is_online,
            })
            .collect::<Vec<_>>(),
    )
    .into_response()
}

#[derive(Debug, Default)]
struct ResolvedVideoMetadata {
    path: String,
    name: Option<String>,
    duration_secs: f64,
    thumbnail_path: Option<String>,
}

/// 403 when the reference is not a file in the shared library; a database
/// failure keeps its own status.
async fn resolve_video_metadata(
    state: &ServerState,
    video_reference: &str,
) -> Result<ResolvedVideoMetadata, Box<Response>> {
    let pool = database_pool(state).await?;
    let allowed_roots = configured_library_roots(state).await;
    let data_dir = state.app_state.data_dir.read().await.clone();
    let video_id =
        ensure_video_id(&pool, video_reference, &allowed_roots, data_dir.as_deref()).await?;
    let (path, name, duration_secs, thumbnail_path) =
        sqlx::query_as::<_, (String, String, Option<f64>, Option<String>)>(
            "SELECT path, name, duration_secs, thumbnail_path FROM videos WHERE id = ? LIMIT 1",
        )
        .bind(video_id)
        .fetch_optional(&pool)
        .await
        .map_err(|e| json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()))?
        .ok_or_else(|| json_error(StatusCode::NOT_FOUND, "Video not found"))?;
    Ok(ResolvedVideoMetadata {
        path,
        name: Some(name),
        duration_secs: duration_secs.unwrap_or(0.0),
        thumbnail_path,
    })
}

/// `viewer` is the requesting device id. Fields that are private to the room
/// are redacted for anyone who has not joined it.
fn to_syncplay_session_response(session: WatchSession, viewer: &str) -> SyncPlaySessionResponse {
    let is_participant = session.is_participant(viewer);
    let is_full = session.is_full();
    let max_participants = session.max_participants;
    // Report the clock-advanced position so pollers see a moving playhead.
    let session = session.with_effective_position();
    let thumbnail_path = session.thumbnail_path.clone();
    SyncPlaySessionResponse {
        id: session.id.clone(),
        name: session.name,
        invite_code: if is_participant {
            session.invite_code
        } else {
            String::new()
        },
        // Redacted to `""` rather than omitted for the same reason as
        // `invite_code`: the Android DTO types these as non-null Strings.
        video_id: session.video_path.clone().unwrap_or_default(),
        video_path: session.video_path.unwrap_or_default(),
        video_name: session.video_name.unwrap_or_default(),
        thumbnail_path: thumbnail_path.clone(),
        thumbnail_url: thumbnail_path,
        host_name: session.host_name,
        participants: session
            .participants
            .into_iter()
            .map(to_syncplay_participant_response)
            .collect(),
        state: session.status,
        position: (session.position_secs.max(0.0) * 1000.0).round() as i64,
        position_secs: session.position_secs,
        duration_secs: session.duration_secs,
        host_only_control: session.host_only_control,
        max_participants,
        is_full,
        created_at: session.created_at,
    }
}

fn to_syncplay_participant_response(participant: SessionParticipant) -> SyncPlayParticipantResponse {
    SyncPlayParticipantResponse {
        id: participant.device_id,
        name: participant.device_name,
        is_host: participant.is_host,
        is_ready: true,
    }
}

fn to_syncplay_message_response(message: SessionMessage) -> SyncPlayMessageResponse {
    SyncPlayMessageResponse {
        id: message.id,
        sender_id: message.device_id,
        sender_name: message.device_name,
        text: message.text,
        created_at: message.created_at,
    }
}
