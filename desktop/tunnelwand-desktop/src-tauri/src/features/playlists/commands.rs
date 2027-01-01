use crate::features::playlists::domain::{Playlist, PlaylistItem};
use crate::features::playlists::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_playlists(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<Playlist>, String> {
    let pool = get_pool!(state);
    service::list_playlists(&pool).await
}

#[tauri::command]
pub async fn create_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    name: String,
    description: Option<String>,
) -> Result<i64, String> {
    let pool = get_pool!(state);
    service::create_playlist(&pool, &name, description.as_deref()).await
}

#[tauri::command]
pub async fn delete_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    playlist_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::delete_playlist(&pool, playlist_id).await
}

#[tauri::command]
pub async fn rename_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    playlist_id: i64,
    name: String,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::rename_playlist(&pool, playlist_id, &name).await
}

#[tauri::command]
pub async fn get_playlist_items(
    state: tauri::State<'_, Arc<AppState>>,
    playlist_id: i64,
) -> Result<Vec<PlaylistItem>, String> {
    let pool = get_pool!(state);
    service::get_playlist_items(&pool, playlist_id).await
}

#[tauri::command]
pub async fn add_to_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    playlist_id: i64,
    video_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::add_to_playlist(&pool, playlist_id, video_id).await
}

#[tauri::command]
pub async fn remove_from_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    item_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::remove_from_playlist(&pool, item_id).await
}

#[tauri::command]
pub async fn reorder_playlist(
    state: tauri::State<'_, Arc<AppState>>,
    playlist_id: i64,
    item_ids: Vec<i64>,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::reorder_playlist(&pool, playlist_id, &item_ids).await
}
