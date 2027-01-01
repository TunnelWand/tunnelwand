use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::{Deserialize, Serialize};

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::chat::{
    domain::{ChatDevice, ChatMessage},
    service::{self, ChatDirection},
};
use crate::features::server::{
    media_lookup::{database_pool, json_error},
    router::ServerState,
};

/// `device_id` is accepted for wire compatibility with existing clients but is
/// deliberately ignored: the thread a caller may read is always its own, taken
/// from the bearer token. Honouring the client value would let any paired
/// device read every other device's conversation.
#[derive(Debug, Deserialize)]
pub struct ChatMessagesQuery {
    #[serde(default)]
    pub device_id: Option<String>,
    pub limit: Option<usize>,
}

/// As with `ChatMessagesQuery`, `device_id`/`device_name` are accepted and
/// ignored — the sender's identity comes from the token, so a device cannot
/// post messages attributed to another device or to the desktop.
#[derive(Debug, Deserialize)]
pub struct SendChatMessageRequest {
    #[serde(default)]
    pub device_id: Option<String>,
    #[serde(default)]
    pub device_name: Option<String>,
    pub content: String,
}

/// Bounds a single chat message so one client cannot write an unbounded row.
const MAX_CHAT_MESSAGE_CHARS: usize = 4000;

#[derive(Debug, Serialize)]
pub struct ApiChatDevice {
    pub device_id: String,
    pub device_name: String,
    pub last_message: Option<String>,
    pub unread_count: i64,
    pub is_online: bool,
}

#[derive(Debug, Serialize)]
pub struct ApiChatMessage {
    pub id: i64,
    pub device_id: String,
    pub device_name: String,
    pub direction: String,
    pub content: String,
    pub file_name: Option<String>,
    pub file_size: Option<i64>,
    pub created_at: String,
}

impl From<ChatDevice> for ApiChatDevice {
    fn from(d: ChatDevice) -> Self {
        Self {
            device_id: d.device_id,
            device_name: d.device_name,
            last_message: d.last_message,
            unread_count: d.unread_count,
            is_online: d.is_online,
        }
    }
}

impl From<ChatMessage> for ApiChatMessage {
    fn from(m: ChatMessage) -> Self {
        Self {
            id: m.id,
            device_id: m.device_id,
            device_name: m.device_name,
            direction: m.direction,
            content: m.content,
            file_name: m.file_name,
            file_size: m.file_size,
            created_at: m.created_at,
        }
    }
}

/// A phone only ever converses with the desktop, so it has no business
/// enumerating the other paired devices. Return just the caller's own thread
/// summary; the full roster stays a desktop-side (Tauri command) view.
pub async fn chat_devices_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match service::list_chat_devices(&pool).await {
        Ok(items) => Json(
            items
                .into_iter()
                .filter(|d| d.device_id == claims.sub)
                .map(ApiChatDevice::from)
                .collect::<Vec<_>>(),
        )
        .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn chat_messages_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    Query(query): Query<ChatMessagesQuery>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match service::get_chat_messages(&pool, &claims.sub, query.limit).await {
        Ok(items) => Json(items.into_iter().map(ApiChatMessage::from).collect::<Vec<_>>())
            .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn chat_send_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    Json(req): Json<SendChatMessageRequest>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    let content = req.content.trim();
    if content.is_empty() {
        return json_error(StatusCode::BAD_REQUEST, "Message content cannot be empty");
    }
    if content.chars().count() > MAX_CHAT_MESSAGE_CHARS {
        return json_error(
            StatusCode::BAD_REQUEST,
            format!("Message must be {MAX_CHAT_MESSAGE_CHARS} characters or fewer"),
        );
    }
    match service::send_chat_message(
        &pool,
        &claims.sub,
        &claims.device_name,
        content,
        ChatDirection::Inbound,
    )
    .await
    {
        Ok(m) => Json(ApiChatMessage::from(m)).into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}
