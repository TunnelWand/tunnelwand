use super::service;
use sqlx::SqlitePool;

async fn test_pool() -> SqlitePool {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");
    sqlx::query(
        "CREATE TABLE downloads (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            url TEXT NOT NULL,
            file_name TEXT NOT NULL,
            file_size INTEGER NOT NULL DEFAULT 0,
            downloaded_bytes INTEGER NOT NULL DEFAULT 0,
            status TEXT NOT NULL DEFAULT 'pending',
            speed_bps INTEGER NOT NULL DEFAULT 0,
            output_path TEXT,
            error TEXT,
            created_at TEXT NOT NULL DEFAULT (datetime('now')),
            completed_at TEXT
        )",
    )
    .execute(&pool)
    .await
    .expect("create downloads table");
    pool
}

async fn insert_download(
    pool: &SqlitePool,
    file_name: &str,
    status: &str,
    created_at: &str,
) -> i64 {
    let row: (i64,) = sqlx::query_as(
        "INSERT INTO downloads (
            url, file_name, file_size, downloaded_bytes, status, speed_bps,
            output_path, error, created_at, completed_at
        ) VALUES (?, ?, 100, 25, ?, 10, ?, NULL, ?, NULL)
        RETURNING id",
    )
    .bind(format!("https://example.test/{}", file_name))
    .bind(file_name)
    .bind(status)
    .bind(format!("/tmp/{}", file_name))
    .bind(created_at)
    .fetch_one(pool)
    .await
    .expect("insert download");
    row.0
}

#[tokio::test]
async fn list_returns_empty_when_no_downloads() {
    let pool = test_pool().await;

    let items = service::list_downloads(&pool, None).await.unwrap();

    assert!(items.is_empty());
}

#[tokio::test]
async fn list_returns_downloads_newest_first() {
    let pool = test_pool().await;
    insert_download(&pool, "old.mp4", "completed", "2026-05-17T00:00:00Z").await;
    insert_download(&pool, "new.mp4", "active", "2026-05-17T01:00:00Z").await;

    let items = service::list_downloads(&pool, None).await.unwrap();

    assert_eq!(items.len(), 2);
    assert_eq!(items[0].file_name, "new.mp4");
    assert_eq!(items[1].file_name, "old.mp4");
}

#[tokio::test]
async fn list_filters_by_status() {
    let pool = test_pool().await;
    insert_download(&pool, "done.mp4", "completed", "2026-05-17T00:00:00Z").await;
    insert_download(&pool, "failed.mp4", "failed", "2026-05-17T01:00:00Z").await;

    let items = service::list_downloads(&pool, Some("failed")).await.unwrap();

    assert_eq!(items.len(), 1);
    assert_eq!(items[0].file_name, "failed.mp4");
    assert_eq!(items[0].status, "failed");
}

#[tokio::test]
async fn delete_download_removes_matching_row() {
    let pool = test_pool().await;
    let id = insert_download(&pool, "delete.mp4", "completed", "2026-05-17T00:00:00Z").await;

    service::delete_download(&pool, id).await.unwrap();

    assert!(service::list_downloads(&pool, None).await.unwrap().is_empty());
}

#[tokio::test]
async fn delete_missing_download_succeeds_without_removing_other_rows() {
    let pool = test_pool().await;
    insert_download(&pool, "keep.mp4", "completed", "2026-05-17T00:00:00Z").await;

    service::delete_download(&pool, 999).await.unwrap();

    let items = service::list_downloads(&pool, None).await.unwrap();
    assert_eq!(items.len(), 1);
    assert_eq!(items[0].file_name, "keep.mp4");
}

#[tokio::test]
async fn list_returns_error_when_schema_is_missing() {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");

    let result = service::list_downloads(&pool, None).await;

    assert!(result.is_err());
}
