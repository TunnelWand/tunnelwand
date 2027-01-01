use crate::features::fileshare::domain::SharedFile;
use crate::features::fileshare::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_shared_files(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<SharedFile>, String> {
    let pool = get_pool!(state);
    service::list_shared_files(&pool).await
}

#[tauri::command]
pub async fn share_file(
    state: tauri::State<'_, Arc<AppState>>,
    file_path: String,
) -> Result<SharedFile, String> {
    let pool = get_pool!(state);
    service::share_file(&pool, &file_path).await
}

#[tauri::command]
pub async fn remove_shared_file(
    state: tauri::State<'_, Arc<AppState>>,
    file_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::remove_shared_file(&pool, file_id).await
}
