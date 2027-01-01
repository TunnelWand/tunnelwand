use crate::features::favorites::domain::FavoriteEntry;
use crate::features::favorites::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

const LOCAL_DEVICE_ID: &str = "";

#[tauri::command]
pub async fn list_favorites(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<FavoriteEntry>, String> {
    let pool = get_pool!(state);
    service::list_favorites(&pool, LOCAL_DEVICE_ID).await
}

#[tauri::command]
pub async fn add_favorite(
    state: tauri::State<'_, Arc<AppState>>,
    video_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::add_favorite(&pool, LOCAL_DEVICE_ID, video_id).await
}

#[tauri::command]
pub async fn remove_favorite(
    state: tauri::State<'_, Arc<AppState>>,
    video_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::remove_favorite(&pool, LOCAL_DEVICE_ID, video_id).await
}

#[tauri::command]
pub async fn is_favorite(
    state: tauri::State<'_, Arc<AppState>>,
    video_id: i64,
) -> Result<bool, String> {
    let pool = get_pool!(state);
    service::is_favorite(&pool, LOCAL_DEVICE_ID, video_id).await
}

#[tauri::command]
pub async fn clear_favorites(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let pool = get_pool!(state);
    sqlx::query("DELETE FROM device_favorites WHERE device_id = ?")
        .bind(LOCAL_DEVICE_ID)
        .execute(&pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}
