use crate::features::downloads::domain::DownloadEntry;
use crate::features::downloads::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_downloads(
    state: tauri::State<'_, Arc<AppState>>,
    status: Option<String>,
) -> Result<Vec<DownloadEntry>, String> {
    let pool = get_pool!(state);
    service::list_downloads(&pool, status.as_deref()).await
}

#[tauri::command]
pub async fn delete_download(
    state: tauri::State<'_, Arc<AppState>>,
    download_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::delete_download(&pool, download_id).await
}
