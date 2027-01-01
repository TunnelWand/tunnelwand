use crate::features::auditlog::domain::AuditEntry;
use crate::state::AppState;
use sqlx::SqlitePool;
use std::sync::Arc;

/// Most rows one request returns.
pub const MAX_AUDIT_PAGE: usize = 500;
/// The log keeps this many rows; older ones are dropped, so requests from the
/// network cannot grow the database without end.
pub const MAX_AUDIT_ROWS: i64 = 10_000;

type AuditRow = (i64, String, String, String, Option<String>, Option<String>, Option<String>, Option<String>, String);

pub async fn list_audit_log(
    pool: &SqlitePool,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<AuditEntry>, String> {
    query_audit_log(pool, None, limit, offset).await
}

/// The entries about one device only.
pub async fn list_device_audit_log(
    pool: &SqlitePool,
    device_id: &str,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<AuditEntry>, String> {
    query_audit_log(pool, Some(device_id), limit, offset).await
}

async fn query_audit_log(
    pool: &SqlitePool,
    device_id: Option<&str>,
    limit: Option<usize>,
    offset: Option<usize>,
) -> Result<Vec<AuditEntry>, String> {
    let limit = limit.unwrap_or(200).min(MAX_AUDIT_PAGE) as i64;
    let offset = offset.unwrap_or(0) as i64;

    let rows: Vec<AuditRow> = sqlx::query_as(
        "SELECT id, event_type, action, severity, detail, ip_address, device_id, device_name, created_at
         FROM audit_log WHERE ?1 IS NULL OR device_id = ?1
         ORDER BY created_at DESC, id DESC LIMIT ?2 OFFSET ?3"
    )
    .bind(device_id)
    .bind(limit)
    .bind(offset)
    .fetch_all(pool)
    .await
    .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(
                id,
                event_type,
                action,
                severity,
                detail,
                ip_address,
                device_id,
                device_name,
                created_at,
            )| {
                AuditEntry {
                    id,
                    event_type,
                    action,
                    severity,
                    detail,
                    ip_address,
                    device_id,
                    device_name,
                    created_at,
                }
            },
        )
        .collect())
}

pub async fn log_audit_event(
    pool: &SqlitePool,
    event_type: &str,
    action: &str,
    severity: &str,
    detail: Option<&str>,
    ip_address: Option<&str>,
    device_id: Option<&str>,
    device_name: Option<&str>,
) -> Result<(), String> {
    let inserted = sqlx::query(
        "INSERT INTO audit_log (event_type, action, severity, detail, ip_address, device_id, device_name)
         VALUES (?, ?, ?, ?, ?, ?, ?)"
    )
    .bind(event_type)
    .bind(action)
    .bind(severity)
    .bind(detail)
    .bind(ip_address)
    .bind(device_id)
    .bind(device_name)
    .execute(pool)
    .await
    .map_err(|e| e.to_string())?;
    sqlx::query("DELETE FROM audit_log WHERE id <= ?")
        .bind(inserted.last_insert_rowid() - MAX_AUDIT_ROWS)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}

/// Fire-and-forget audit log write. Clones the pool and spawns a task so it never blocks callers.
pub fn spawn_audit_log(
    app_state: Arc<AppState>,
    event_type: &'static str,
    action: String,
    severity: &'static str,
    detail: Option<String>,
    ip_address: Option<String>,
    device_id: Option<String>,
    device_name: Option<String>,
) {
    tokio::spawn(async move {
        let db_guard = app_state.database.read().await;
        if let Some(db) = db_guard.as_ref() {
            let _ = log_audit_event(
                &db.pool,
                event_type,
                &action,
                severity,
                detail.as_deref(),
                ip_address.as_deref(),
                device_id.as_deref(),
                device_name.as_deref(),
            )
            .await;
        }
    });
}

/// Convenience: spawn using a pool directly (for handlers that already hold the pool).
pub fn spawn_audit_log_with_pool(
    pool: SqlitePool,
    event_type: &'static str,
    action: String,
    severity: &'static str,
    detail: Option<String>,
    ip_address: Option<String>,
    device_id: Option<String>,
    device_name: Option<String>,
) {
    tokio::spawn(async move {
        let _ = log_audit_event(
            &pool,
            event_type,
            &action,
            severity,
            detail.as_deref(),
            ip_address.as_deref(),
            device_id.as_deref(),
            device_name.as_deref(),
        )
        .await;
    });
}

pub async fn clear_audit_log(pool: &SqlitePool) -> Result<(), String> {
    sqlx::query("DELETE FROM audit_log")
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    Ok(())
}
