use crate::features::history::domain::HistoryEntry;
use crate::features::history::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

const LOCAL_DEVICE_ID: &str = "";

#[tauri::command]
pub async fn get_full_history(
    state: tauri::State<'_, Arc<AppState>>,
    time_filter: Option<String>,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<HistoryEntry>, String> {
    let pool = get_pool!(state);
    service::get_full_history(
        &pool,
        LOCAL_DEVICE_ID,
        time_filter.as_deref(),
        limit,
        offset,
    )
    .await
}

#[tauri::command]
pub async fn get_continue_watching(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<HistoryEntry>, String> {
    let pool = get_pool!(state);
    service::get_continue_watching(&pool, LOCAL_DEVICE_ID).await
}

#[tauri::command]
pub async fn clear_history(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let pool = get_pool!(state);
    service::clear_history(&pool, LOCAL_DEVICE_ID).await
}

#[tauri::command]
pub async fn delete_history_entry(
    state: tauri::State<'_, Arc<AppState>>,
    entry_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::delete_history_entry(&pool, LOCAL_DEVICE_ID, entry_id).await
}

#[tauri::command]
pub async fn record_watch_progress(
    state: tauri::State<'_, Arc<AppState>>,
    video_id: i64,
    progress_secs: f64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::record_watch_progress(&pool, LOCAL_DEVICE_ID, video_id, progress_secs).await
}
