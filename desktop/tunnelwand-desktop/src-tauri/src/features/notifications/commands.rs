use crate::features::notifications::domain::Notification;
use crate::features::notifications::service;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_notifications(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<Notification>, String> {
    let store = &state.notifications;
    Ok(service::list_notifications(store).await)
}

#[tauri::command]
pub async fn mark_notifications_read(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let store = &state.notifications;
    service::mark_all_read(store).await;
    Ok(())
}

#[tauri::command]
pub async fn clear_notifications(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let store = &state.notifications;
    service::clear_notifications(store).await;
    Ok(())
}
