use super::service;
use crate::shared::database::Database;
use crate::state::AppState;
use sqlx::SqlitePool;
use std::sync::Arc;
use tokio::time::{sleep, Duration};

async fn test_pool() -> SqlitePool {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");
    sqlx::query(
        "CREATE TABLE audit_log (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            event_type TEXT NOT NULL,
            action TEXT NOT NULL,
            severity TEXT NOT NULL DEFAULT 'info',
            detail TEXT,
            ip_address TEXT,
            device_id TEXT,
            device_name TEXT,
            created_at TEXT NOT NULL DEFAULT (datetime('now'))
        )",
    )
    .execute(&pool)
    .await
    .expect("create audit_log table");
    pool
}

#[tokio::test]
async fn list_returns_empty_when_no_entries() {
    let pool = test_pool().await;
    let entries = service::list_audit_log(&pool, None, None).await.unwrap();
    assert!(entries.is_empty());
}

#[tokio::test]
async fn log_then_list_returns_entry() {
    let pool = test_pool().await;
    service::log_audit_event(
        &pool,
        "auth",
        "device_paired",
        "info",
        Some("test detail"),
        Some("127.0.0.1"),
        Some("device-1"),
        Some("Test Device"),
    )
    .await
    .unwrap();

    let entries = service::list_audit_log(&pool, None, None).await.unwrap();
    assert_eq!(entries.len(), 1);
    let e = &entries[0];
    assert_eq!(e.event_type, "auth");
    assert_eq!(e.action, "device_paired");
    assert_eq!(e.severity, "info");
    assert_eq!(e.detail.as_deref(), Some("test detail"));
    assert_eq!(e.device_id.as_deref(), Some("device-1"));
    assert_eq!(e.device_name.as_deref(), Some("Test Device"));
}

#[tokio::test]
async fn list_orders_by_created_at_desc() {
    let pool = test_pool().await;
    for i in 0..3 {
        service::log_audit_event(
            &pool,
            "auth",
            &format!("action-{}", i),
            "info",
            None,
            None,
            None,
            None,
        )
        .await
        .unwrap();
    }
    let entries = service::list_audit_log(&pool, None, None).await.unwrap();
    assert_eq!(entries.len(), 3);
    // Most recent first
    assert_eq!(entries[0].action, "action-2");
    assert_eq!(entries[2].action, "action-0");
}

#[tokio::test]
async fn list_respects_limit_and_offset() {
    let pool = test_pool().await;
    for i in 0..5 {
        service::log_audit_event(
            &pool,
            "auth",
            &format!("action-{}", i),
            "info",
            None,
            None,
            None,
            None,
        )
        .await
        .unwrap();
    }
    let page1 = service::list_audit_log(&pool, Some(2), Some(0)).await.unwrap();
    let page2 = service::list_audit_log(&pool, Some(2), Some(2)).await.unwrap();
    assert_eq!(page1.len(), 2);
    assert_eq!(page2.len(), 2);
    assert_ne!(page1[0].id, page2[0].id);
}

#[tokio::test]
async fn clear_removes_all_entries() {
    let pool = test_pool().await;
    for _ in 0..3 {
        service::log_audit_event(&pool, "test", "action", "info", None, None, None, None)
            .await
            .unwrap();
    }
    assert_eq!(
        service::list_audit_log(&pool, None, None).await.unwrap().len(),
        3
    );
    service::clear_audit_log(&pool).await.unwrap();
    assert!(service::list_audit_log(&pool, None, None).await.unwrap().is_empty());
}

#[tokio::test]
async fn spawn_audit_log_with_pool_writes_entry() {
    let pool = test_pool().await;

    service::spawn_audit_log_with_pool(
        pool.clone(),
        "downloads",
        "deleted".to_string(),
        "info",
        Some("file removed".to_string()),
        Some("127.0.0.1".to_string()),
        Some("phone-1".to_string()),
        Some("Phone".to_string()),
    );

    let entries = wait_for_entries(&pool, 1).await;
    assert_eq!(entries[0].event_type, "downloads");
    assert_eq!(entries[0].action, "deleted");
    assert_eq!(entries[0].detail.as_deref(), Some("file removed"));
    assert_eq!(entries[0].device_id.as_deref(), Some("phone-1"));
}

#[tokio::test]
async fn spawn_audit_log_uses_database_from_app_state() {
    let pool = test_pool().await;
    let app_state = Arc::new(AppState::new());
    *app_state.database.write().await = Some(Database { pool: pool.clone() });

    service::spawn_audit_log(
        app_state,
        "auth",
        "paired".to_string(),
        "info",
        None,
        None,
        Some("device-1".to_string()),
        Some("Device".to_string()),
    );

    let entries = wait_for_entries(&pool, 1).await;
    assert_eq!(entries[0].event_type, "auth");
    assert_eq!(entries[0].action, "paired");
    assert_eq!(entries[0].device_name.as_deref(), Some("Device"));
}

#[tokio::test]
async fn spawn_audit_log_without_database_is_noop() {
    let app_state = Arc::new(AppState::new());

    service::spawn_audit_log(
        app_state,
        "auth",
        "paired".to_string(),
        "info",
        None,
        None,
        None,
        None,
    );

    sleep(Duration::from_millis(20)).await;
}

#[tokio::test]
async fn service_methods_return_error_when_schema_is_missing() {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");

    assert!(service::list_audit_log(&pool, None, None).await.is_err());
    assert!(
        service::log_audit_event(&pool, "test", "action", "info", None, None, None, None)
            .await
            .is_err()
    );
    assert!(service::clear_audit_log(&pool).await.is_err());
}

async fn wait_for_entries(pool: &SqlitePool, expected: usize) -> Vec<super::domain::AuditEntry> {
    for _ in 0..20 {
        let entries = service::list_audit_log(pool, None, None)
            .await
            .expect("list audit log");
        if entries.len() >= expected {
            return entries;
        }
        sleep(Duration::from_millis(10)).await;
    }
    service::list_audit_log(pool, None, None)
        .await
        .expect("list audit log")
}
