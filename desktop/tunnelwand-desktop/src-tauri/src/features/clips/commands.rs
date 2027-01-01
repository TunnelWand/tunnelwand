use crate::features::clips::domain::Clip;
use crate::features::clips::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_clips(state: tauri::State<'_, Arc<AppState>>) -> Result<Vec<Clip>, String> {
    let pool = get_pool!(state);
    service::list_clips(&pool).await
}

#[tauri::command]
pub async fn create_clip(
    state: tauri::State<'_, Arc<AppState>>,
    video_id: i64,
    title: String,
    start_secs: f64,
    end_secs: f64,
) -> Result<Clip, String> {
    let data_dir = state.data_dir.read().await;
    let data_dir = data_dir.as_ref().ok_or("Data directory not initialized")?;
    let output_dir = data_dir.join("clips");
    std::fs::create_dir_all(&output_dir)
        .map_err(|e| format!("Failed to create clips directory: {}", e))?;

    let pool = get_pool!(state);
    service::create_clip(
        &pool,
        video_id,
        &title,
        start_secs,
        end_secs,
        &output_dir,
        None,
        Some(state.inner().clone()),
    )
    .await
}

#[tauri::command]
pub async fn delete_clip(
    state: tauri::State<'_, Arc<AppState>>,
    clip_id: i64,
) -> Result<(), String> {
    let pool = get_pool!(state);
    service::delete_clip(&pool, clip_id).await
}
