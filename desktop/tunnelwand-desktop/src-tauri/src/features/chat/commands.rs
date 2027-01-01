use crate::features::chat::domain::{ChatDevice, ChatMessage};
use crate::features::chat::service::{self, ChatDirection};
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_chat_devices(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<ChatDevice>, String> {
    let pool = get_pool!(state);
    service::list_chat_devices(&pool).await
}

#[tauri::command]
pub async fn get_chat_messages(
    state: tauri::State<'_, Arc<AppState>>,
    device_id: String,
    limit: Option<usize>,
) -> Result<Vec<ChatMessage>, String> {
    let pool = get_pool!(state);
    service::get_chat_messages(&pool, &device_id, limit).await
}

#[tauri::command]
pub async fn send_chat_message(
    state: tauri::State<'_, Arc<AppState>>,
    device_id: String,
    device_name: String,
    content: String,
) -> Result<ChatMessage, String> {
    let pool = get_pool!(state);
    service::send_chat_message(
        &pool,
        &device_id,
        &device_name,
        &content,
        ChatDirection::Outbound,
    )
    .await
}
