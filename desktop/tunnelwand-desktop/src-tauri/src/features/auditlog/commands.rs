use crate::features::auditlog::domain::AuditEntry;
use crate::features::auditlog::service;
use crate::get_pool;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_audit_log(
    state: tauri::State<'_, Arc<AppState>>,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<AuditEntry>, String> {
    let pool = get_pool!(state);
    service::list_audit_log(&pool, limit, offset).await
}

#[tauri::command]
pub async fn clear_audit_log(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let pool = get_pool!(state);
    service::clear_audit_log(&pool).await
}
