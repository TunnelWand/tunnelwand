use axum::{
    extract::{DefaultBodyLimit, State},
    http::StatusCode,
    response::{IntoResponse, Json},
    routing::{get, post},
    Router,
};
use serde::Deserialize;
use std::net::SocketAddr;
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use tower_http::timeout::TimeoutLayer;

/// Default request body limit for routes that don't upload large payloads.
const DEFAULT_BODY_LIMIT_BYTES: usize = 2 * 1024 * 1024; // 2 MB
/// Body limit for the document-upload route (PDFs/scans can be sizeable).
const UPLOAD_BODY_LIMIT_BYTES: usize = 25 * 1024 * 1024; // one scanned page
/// An upload that has not finished by then is abandoned.
const UPLOAD_TIMEOUT_SECS: u64 = 120;
/// Wall-clock timeout applied to every HTTP request/response cycle.
const REQUEST_TIMEOUT_SECS: u64 = 30;

use crate::features::auditlog::handlers::auditlog_list_handler;
use crate::features::chat::handlers::{
    chat_devices_handler, chat_messages_handler, chat_send_handler,
};
use crate::features::clips::handlers::{
    clips_create_handler, clips_delete_handler, clips_list_handler, clips_stream_handler,
};
use crate::features::documents::handlers::{
    documents_delete_handler, documents_list_handler, documents_merge_handler,
    documents_upload_handler,
};
use crate::features::downloads::handlers::{downloads_delete_handler, downloads_list_handler};
use crate::features::auth::handlers::{
    pair_handler, refresh_handler, rename_device_handler, revoke_handler, AuthenticatedDevice,
};
#[cfg(debug_assertions)]
use crate::features::auth::handlers::pair_code_handler;
use crate::features::favorites::handlers::{
    favorite_add_handler, favorite_remove_handler, favorite_status_handler, favorites_list_handler,
};
use crate::features::history::handlers::{
    history_continue_handler, history_delete_handler, history_list_handler,
    history_progress_handler, history_recent_handler, history_video_progress_handler,
};
use crate::features::media::handlers::{
    browse_handler, search_handler, thumbnail_handler, video_info_handler, video_stream_handler,
    videos_list_handler,
};
use crate::features::notifications::handlers::{
    notifications_clear_handler, notifications_list_handler, notifications_mark_read_handler,
};
use crate::features::server::rate_limiter::RateLimiter;
use crate::shared::tls::TlsIdentity;
use axum_server::tls_rustls::{RustlsAcceptor, RustlsConfig};
use crate::shared::limits::{LimitAcceptor, Slots, MAX_STREAMS, MAX_STREAMS_PER_DEVICE};
use crate::features::watchtogether::handlers::JOIN_RATE_LIMIT_PER_MINUTE;
use crate::features::watchtogether::handlers::{
    syncplay_create_session_handler, syncplay_get_session_handler,
    syncplay_join_session_handler, syncplay_leave_session_handler,
    syncplay_linked_devices_handler, syncplay_list_messages_handler,
    syncplay_list_sessions_handler, syncplay_send_message_handler,
    syncplay_session_qr_handler, syncplay_set_control_handler, syncplay_update_video_handler,
};
use crate::state::AppState;

/// Shared state for the Axum server
#[derive(Clone)]
pub struct ServerState {
    pub app_state: Arc<AppState>,
    pub root_folders: Vec<String>,
    /// Guards `/auth/pair` against pairing-code guessing.
    pub rate_limiter: RateLimiter,
    /// Guards `/syncplay/join` against invite-code guessing. Separate from
    /// `rate_limiter` so a burst of join attempts cannot exhaust the pairing
    /// budget (or vice versa), and keyed by device id rather than IP since
    /// joining already requires a valid token.
    pub syncplay_join_limiter: RateLimiter,
    /// Guards `/auth/refresh` and `/auth/revoke`, which anyone can call.
    pub token_limiter: RateLimiter,
    /// One audit row per rejected address per minute, not one per request.
    pub rejection_log_limiter: RateLimiter,
    /// Videos and clips being sent right now, per device.
    pub stream_slots: Slots<String>,
}

/// Start the HTTPS/WebSocket server on `port`, serving with `identity`.
pub async fn start_https_server(
    app_state: Arc<AppState>,
    port: u16,
    folders: Vec<String>,
    identity: TlsIdentity,
    shutdown: tokio::sync::oneshot::Receiver<()>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let listener = TcpListener::bind(format!("0.0.0.0:{}", port)).await?;
    serve_https_server(app_state, folders, listener, identity, shutdown).await
}

/// Serve over TLS on an already-bound listener. This is the only entry point
/// production uses — see `serve_http_server` for why there is a plaintext one.
pub async fn serve_https_server(
    app_state: Arc<AppState>,
    folders: Vec<String>,
    listener: TcpListener,
    identity: TlsIdentity,
    shutdown: tokio::sync::oneshot::Receiver<()>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    crate::shared::tls::init_crypto_provider();

    let app = build_app(app_state, folders).await;
    let addr = listener.local_addr()?;

    let tls_config = RustlsConfig::from_pem(
        identity.cert_pem.into_bytes(),
        identity.key_pem.into_bytes(),
    )
    .await?;

    // axum-server drives the accept loop itself, so it needs the listener back
    // in blocking mode as a std listener.
    let std_listener = listener.into_std()?;
    std_listener.set_nonblocking(false)?;

    let handle = axum_server::Handle::new();
    let shutdown_handle = handle.clone();
    tokio::spawn(async move {
        let _ = shutdown.await;
        shutdown_handle.graceful_shutdown(Some(std::time::Duration::from_secs(3)));
    });

    tracing::info!(
        "HTTPS server listening on {} (cert fingerprint {})",
        addr,
        identity.fingerprint_sha256
    );

    let acceptor = RustlsAcceptor::new(tls_config).acceptor(LimitAcceptor::default());
    let mut server = axum_server::from_tcp(std_listener).acceptor(acceptor);
    server
        .http_builder()
        .http1()
        .timer(hyper_util::rt::TokioTimer::new())
        .header_read_timeout(Duration::from_secs(30));
    server.http_builder().http2().max_concurrent_streams(32);
    server
        .handle(handle)
        .serve(app.into_make_service_with_connect_info::<SocketAddr>())
        .await?;
    Ok(())
}

/// Serve the same router over **plaintext** HTTP.
///
/// This exists for the in-process integration tests, which drive the real
/// router over a loopback socket and are not testing TLS. Production must use
/// [`serve_https_server`]: everything this server carries — bearer tokens,
/// media, chat — is sensitive on a shared LAN, and Android pins the
/// certificate, so a plaintext listener would simply be unreachable by a
/// current client.
pub async fn serve_http_server(
    app_state: Arc<AppState>,
    folders: Vec<String>,
    listener: TcpListener,
    shutdown: tokio::sync::oneshot::Receiver<()>,
) -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let app = build_app(app_state, folders).await;
    let addr = listener.local_addr()?;
    tracing::info!("HTTP server listening on {}", addr);

    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .with_graceful_shutdown(async {
        let _ = shutdown.await;
    })
    .await?;
    Ok(())
}

/// Build the fully-wired application router. Shared by both serve entry points
/// so the plaintext test path exercises exactly the production routing.
async fn build_app(app_state: Arc<AppState>, folders: Vec<String>) -> Router {
    let rate_limiter = RateLimiter::new(10, 60);
    let syncplay_join_limiter = RateLimiter::new(JOIN_RATE_LIMIT_PER_MINUTE, 60);


    let state = ServerState {
        app_state,
        root_folders: folders,
        rate_limiter,
        syncplay_join_limiter,
        token_limiter: RateLimiter::new(30, 60),
        rejection_log_limiter: RateLimiter::new(1, 60),
        stream_slots: Slots::new(MAX_STREAMS_PER_DEVICE, MAX_STREAMS),
    };

    // Public routes (no auth required)
    let public = Router::new()
        .route("/health", get(health_handler))
        .route("/api/v1/auth/pair", post(pair_handler))
        .route("/api/v1/auth/refresh", post(refresh_handler))
        .route("/api/v1/auth/revoke", post(revoke_handler));

    // DEV-ONLY, loopback-only: mint a pairing code over HTTP for automated e2e.
    // Compiled into debug builds only (see pair_code_handler).
    #[cfg(debug_assertions)]
    let public = public.route("/api/v1/auth/pair-code", get(pair_code_handler));

    // Protected routes (require valid PASETO)
    let protected = Router::new()
        .route("/api/v1/browse", get(browse_handler))
        .route("/api/v1/videos", get(videos_list_handler))
        .route("/api/v1/videos/search", get(search_handler))
        .route("/api/v1/videos/:id", get(video_info_handler))
        .route("/api/v1/history", get(history_list_handler))
        .route("/api/v1/history/recent", get(history_recent_handler))
        .route("/api/v1/history/continue", get(history_continue_handler))
        .route(
            "/api/v1/history/progress",
            get(history_video_progress_handler).post(history_progress_handler),
        )
        .route(
            "/api/v1/history/:id",
            axum::routing::delete(history_delete_handler),
        )
        .route(
            "/api/v1/favorites",
            get(favorites_list_handler)
                .post(favorite_add_handler)
                .delete(favorite_remove_handler),
        )
        .route("/api/v1/favorites/status", get(favorite_status_handler))
        .route("/api/v1/thumbnail", get(thumbnail_handler))
        .route(
            "/api/v1/syncplay/sessions",
            get(syncplay_list_sessions_handler).post(syncplay_create_session_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id",
            get(syncplay_get_session_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id/leave",
            post(syncplay_leave_session_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id/messages",
            get(syncplay_list_messages_handler).post(syncplay_send_message_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id/control",
            post(syncplay_set_control_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id/video",
            post(syncplay_update_video_handler),
        )
        .route(
            "/api/v1/syncplay/sessions/:id/qr",
            get(syncplay_session_qr_handler),
        )
        .route("/api/v1/syncplay/join", post(syncplay_join_session_handler))
        .route("/api/v1/syncplay/devices", get(syncplay_linked_devices_handler))
        .route("/api/v1/documents/list", get(documents_list_handler))
        .route(
            "/api/v1/documents/:id",
            axum::routing::delete(documents_delete_handler),
        )
        .route("/api/v1/documents/merge", post(documents_merge_handler))
        .route("/api/v1/auth/device-name", post(rename_device_handler))
        .route("/api/v1/system/stats", get(system_stats_handler))
        .route("/api/v1/recovery/challenges", get(recovery_challenges_handler))
        .route("/api/v1/recovery/approve", post(recovery_approve_handler))
        .route("/api/v1/auditlog", get(auditlog_list_handler))
        .route(
            "/api/v1/notifications",
            get(notifications_list_handler).delete(notifications_clear_handler),
        )
        .route(
            "/api/v1/notifications/read",
            post(notifications_mark_read_handler),
        )
        .route("/api/v1/downloads", get(downloads_list_handler))
        .route(
            "/api/v1/downloads/:id",
            axum::routing::delete(downloads_delete_handler),
        )
        .route(
            "/api/v1/clips",
            get(clips_list_handler).post(clips_create_handler),
        )
        .route(
            "/api/v1/clips/:id",
            axum::routing::delete(clips_delete_handler),
        )
        .route("/api/v1/chat/devices", get(chat_devices_handler))
        .route("/api/v1/chat/messages", get(chat_messages_handler))
        .route("/api/v1/chat/send", post(chat_send_handler));

    // Streaming/long-lived routes: excluded from the request timeout because a
    // video download or a WebSocket connection can legitimately run far
    // longer than a normal API call. Body limit is still the small default —
    // these are all GET/upgrade requests with no meaningful request body.
    let streaming = Router::new()
        .route("/api/v1/video/*file_path", get(video_stream_handler))
        .route("/api/v1/clips/:id/stream", get(clips_stream_handler))
        .route(
            "/api/v1/syncplay/sessions/:id/ws",
            get(crate::features::watchtogether::ws::syncplay_ws_handler),
        )
        .route("/api/v1/chat/ws", get(chat_ws_handler));

    // Large-body route: document upload gets a generous limit; everything
    // else stays capped at the small default.
    let upload = Router::new()
        .route("/api/v1/documents/upload", post(documents_upload_handler))
        .layer(DefaultBodyLimit::max(UPLOAD_BODY_LIMIT_BYTES))
        .layer(TimeoutLayer::new(Duration::from_secs(UPLOAD_TIMEOUT_SECS)));

    // `public` + `protected` get the default body limit and request timeout.
    // `streaming` and `upload` are merged in afterwards so neither the
    // timeout nor the small body cap apply to them.
    let bounded = Router::new()
        .merge(public)
        .merge(protected)
        .layer(DefaultBodyLimit::max(DEFAULT_BODY_LIMIT_BYTES))
        .layer(TimeoutLayer::new(Duration::from_secs(REQUEST_TIMEOUT_SECS)));

    Router::new()
        .merge(bounded)
        .merge(streaming)
        .merge(upload)
        .with_state(state)
}

// =============================================================================
// Server-level Handlers
// =============================================================================

/// Liveness only. Anyone on the network can call this, so it says nothing
/// about the machine and does no work.
async fn health_handler() -> impl IntoResponse {
    Json(serde_json::json!({ "status": "healthy", "app": "TunnelWand" }))
}

async fn system_stats_handler(
    _auth: AuthenticatedDevice,
    State(_state): State<ServerState>,
) -> impl IntoResponse {
    use sysinfo::System;

    let mut sys = System::new_all();
    sys.refresh_all();

    Json(serde_json::json!({
        "cpu_usage": sys.global_cpu_usage(),
        "memory_used": sys.used_memory(),
        "memory_total": sys.total_memory(),
    }))
}

async fn may_recover(state: &ServerState, device_id: &str) -> bool {
    match state.app_state.database.read().await.as_ref() {
        Some(db) => db.can_recover(device_id).await.unwrap_or(false),
        None => false,
    }
}

async fn recovery_challenges_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
) -> impl IntoResponse {
    if !may_recover(&state, &claims.sub).await {
        return Json(serde_json::json!({ "challenges": [] }));
    }
    let now = chrono::Utc::now().timestamp();
    let challenges = state.app_state.desktop_recovery_challenges.read().await;
    let pending = challenges
        .iter()
        .filter(|challenge| {
            !challenge.consumed
                && challenge.expires_at > now
                && challenge.approved_by_device_id.is_none()
        })
        .map(|challenge| {
            crate::features::settings::domain::PendingDesktopRecoveryChallenge {
                challenge_id: challenge.id.clone(),
                code: challenge.code.clone(),
                expires_at: challenge.expires_at,
            }
        })
        .collect::<Vec<_>>();

    Json(serde_json::json!({ "challenges": pending }))
}

#[derive(Deserialize)]
struct RecoveryApprovalRequest {
    challenge_id: String,
}

async fn recovery_approve_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Json(body): Json<RecoveryApprovalRequest>,
) -> impl IntoResponse {
    if !may_recover(&state, &claims.sub).await {
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({
                "error": "On the desktop, allow this device to approve PIN resets."
            })),
        );
    }
    let now = chrono::Utc::now().timestamp();
    let mut challenges = state.app_state.desktop_recovery_challenges.write().await;
    let Some(challenge) = challenges
        .iter_mut()
        .find(|item| item.id == body.challenge_id)
    else {
        return (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": "Recovery request was not found." })),
        );
    };

    if challenge.consumed || now >= challenge.expires_at {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": "Recovery request expired." })),
        );
    }

    challenge.approved_by_device_id = Some(claims.sub.clone());
    challenge.approved_by_device_name = Some(claims.device_name.clone());

    (
        StatusCode::OK,
        Json(serde_json::json!({
            "success": true,
            "message": "Recovery request approved."
        })),
    )
}

/// Max size of a single WebSocket message/frame this server will accept.
/// Chat/syncplay messages are small JSON payloads; this just bounds a
/// misbehaving or malicious client from forcing unbounded buffer growth.
const WS_MAX_MESSAGE_SIZE_BYTES: usize = 64 * 1024;

async fn chat_ws_handler(
    _auth: AuthenticatedDevice,
    State(_state): State<ServerState>,
    ws: axum::extract::WebSocketUpgrade,
) -> impl IntoResponse {
    let ws = ws
        .max_message_size(WS_MAX_MESSAGE_SIZE_BYTES)
        .max_frame_size(WS_MAX_MESSAGE_SIZE_BYTES);
    ws.on_upgrade(|mut socket| async move {
        use axum::extract::ws::Message;
        while let Some(Ok(msg)) = futures::StreamExt::next(&mut socket).await {
            if let Message::Text(text) = msg {
                let _ = futures::SinkExt::send(&mut socket, Message::Text(text)).await;
            }
        }
    })
}
