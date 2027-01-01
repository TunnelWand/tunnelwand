use crate::features::documents::domain::ScannedDocument;
use crate::features::documents::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_documents(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<ScannedDocument>, String> {
    let pool = get_pool!(state);
    service::list_documents(&pool, None).await
}

#[tauri::command]
pub async fn delete_document(
    state: tauri::State<'_, Arc<AppState>>,
    document_id: i64,
) -> Result<(), String> {
    let data_dir = state.data_dir.read().await;
    let data_dir = data_dir.as_ref().ok_or("Data directory not initialized")?;

    let pool = get_pool!(state);
    service::delete_document(&pool, data_dir, document_id, None).await
}

#[tauri::command]
pub async fn merge_documents(
    state: tauri::State<'_, Arc<AppState>>,
    document_ids: Vec<i64>,
    title: String,
) -> Result<ScannedDocument, String> {
    let data_dir = state.data_dir.read().await;
    let data_dir = data_dir.as_ref().ok_or("Data directory not initialized")?;

    let pool = get_pool!(state);
    service::merge_documents_to_pdf(&pool, data_dir, document_ids, title, None)
        .await
        .map_err(|e| e.to_string())
}
