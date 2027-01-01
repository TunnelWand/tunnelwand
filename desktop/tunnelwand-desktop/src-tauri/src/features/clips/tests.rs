use super::service;
use sqlx::SqlitePool;
use std::path::Path;
use tempfile::NamedTempFile;

async fn test_pool() -> SqlitePool {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");
    sqlx::query(
        "CREATE TABLE videos (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            path TEXT NOT NULL UNIQUE,
            name TEXT NOT NULL
        )",
    )
    .execute(&pool)
    .await
    .expect("create videos table");
    sqlx::query(
        "CREATE TABLE clips (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            video_id INTEGER NOT NULL REFERENCES videos(id) ON DELETE CASCADE,
            title TEXT NOT NULL,
            start_secs REAL NOT NULL,
            end_secs REAL NOT NULL,
            output_path TEXT,
            status TEXT NOT NULL DEFAULT 'pending',
            created_at TEXT NOT NULL DEFAULT (datetime('now'))
        )",
    )
    .execute(&pool)
    .await
    .expect("create clips table");
    pool
}

async fn insert_video(pool: &SqlitePool, path: &str, name: &str) -> i64 {
    let row: (i64,) = sqlx::query_as("INSERT INTO videos (path, name) VALUES (?, ?) RETURNING id")
        .bind(path)
        .bind(name)
        .fetch_one(pool)
        .await
        .expect("insert video");
    row.0
}

async fn insert_clip(pool: &SqlitePool, video_id: i64, title: &str, created_at: &str) -> i64 {
    let row: (i64,) = sqlx::query_as(
        "INSERT INTO clips (video_id, title, start_secs, end_secs, output_path, status, created_at)
         VALUES (?, ?, 10.0, 20.0, NULL, 'completed', ?)
         RETURNING id",
    )
    .bind(video_id)
    .bind(title)
    .bind(created_at)
    .fetch_one(pool)
    .await
    .expect("insert clip");
    row.0
}

async fn insert_clip_with_output_path(
    pool: &SqlitePool,
    video_id: i64,
    title: &str,
    output_path: &Path,
) -> i64 {
    let row: (i64,) = sqlx::query_as(
        "INSERT INTO clips (video_id, title, start_secs, end_secs, output_path, status)
         VALUES (?, ?, 10.0, 20.0, ?, 'completed')
         RETURNING id",
    )
    .bind(video_id)
    .bind(title)
    .bind(output_path.to_string_lossy().as_ref())
    .fetch_one(pool)
    .await
    .expect("insert clip with output path");
    row.0
}

#[tokio::test]
async fn list_returns_empty_when_no_clips() {
    let pool = test_pool().await;

    let clips = service::list_clips(&pool).await.unwrap();

    assert!(clips.is_empty());
}

#[tokio::test]
async fn list_returns_clips_with_video_name_and_duration() {
    let pool = test_pool().await;
    let video_id = insert_video(&pool, "/media/movie.mp4", "Movie").await;
    insert_clip(&pool, video_id, "older", "2026-05-17T00:00:00Z").await;
    insert_clip(&pool, video_id, "newer", "2026-05-17T01:00:00Z").await;

    let clips = service::list_clips(&pool).await.unwrap();

    assert_eq!(clips.len(), 2);
    assert_eq!(clips[0].title, "newer");
    assert_eq!(clips[0].video_name, "Movie");
    assert_eq!(clips[0].duration_secs, 10.0);
}

#[tokio::test]
async fn create_clip_returns_error_for_missing_video() {
    let pool = test_pool().await;

    let result = service::create_clip(&pool, 999, "missing", 0.0, 5.0, Path::new("/tmp"), None, None).await;

    assert!(result.is_err());
    assert!(result.unwrap_err().contains("Video not found"));
}

#[tokio::test]
async fn create_clip_inserts_processing_row() {
    let pool = test_pool().await;
    let video_id = insert_video(&pool, "/media/movie.mp4", "Movie").await;

    let clip = service::create_clip(&pool, video_id, "intro", 0.0, 5.0, Path::new("/tmp"), None, None)
        .await
        .unwrap();

    assert_eq!(clip.video_id, video_id);
    assert_eq!(clip.video_name, "Movie");
    assert_eq!(clip.title, "intro");
    assert_eq!(clip.duration_secs, 5.0);
    assert_eq!(clip.status, "processing");
    let output = clip.output_path.as_deref().unwrap_or("");
    assert!(output.ends_with(".mp4"));
    assert!(!output.contains("intro"), "the title must not name the file");
}

#[tokio::test]
async fn delete_clip_removes_database_row() {
    let pool = test_pool().await;
    let video_id = insert_video(&pool, "/media/movie.mp4", "Movie").await;
    let clip_id = insert_clip(&pool, video_id, "delete", "2026-05-17T00:00:00Z").await;

    service::delete_clip(&pool, clip_id).await.unwrap();

    assert!(service::list_clips(&pool).await.unwrap().is_empty());
}

#[tokio::test]
async fn delete_clip_removes_existing_output_file() {
    let pool = test_pool().await;
    let video_id = insert_video(&pool, "/media/movie.mp4", "Movie").await;
    let output_file = NamedTempFile::new().expect("create output file");
    let output_path = output_file.path().to_path_buf();
    let clip_id = insert_clip_with_output_path(&pool, video_id, "delete-file", &output_path).await;

    service::delete_clip(&pool, clip_id).await.unwrap();

    assert!(!output_path.exists());
    assert!(service::list_clips(&pool).await.unwrap().is_empty());
}

#[tokio::test]
async fn delete_missing_clip_succeeds_without_removing_other_rows() {
    let pool = test_pool().await;
    let video_id = insert_video(&pool, "/media/movie.mp4", "Movie").await;
    insert_clip(&pool, video_id, "keep", "2026-05-17T00:00:00Z").await;

    service::delete_clip(&pool, 999).await.unwrap();

    let clips = service::list_clips(&pool).await.unwrap();
    assert_eq!(clips.len(), 1);
    assert_eq!(clips[0].title, "keep");
}

#[tokio::test]
async fn list_returns_error_when_schema_is_missing() {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");

    let result = service::list_clips(&pool).await;

    assert!(result.is_err());
}

#[tokio::test]
async fn a_failed_export_raises_a_notification() {
    let pool = test_pool().await;
    // The file does not exist, so the export cannot succeed.
    let video_id = insert_video(&pool, "/nonexistent/movie.mp4", "Movie").await;
    let state = std::sync::Arc::new(crate::state::AppState::new());
    let dir = tempfile::tempdir().unwrap();

    service::create_clip(&pool, video_id, "intro", 0.0, 5.0, dir.path(), None, Some(state.clone()))
        .await
        .unwrap();

    let raised = tokio::time::timeout(std::time::Duration::from_secs(20), async {
        loop {
            if let Some(n) = state.notifications.read().await.first() {
                return n.clone();
            }
            tokio::time::sleep(std::time::Duration::from_millis(20)).await;
        }
    })
    .await
    .expect("no notification");
    assert_eq!(raised.title, "Clip export failed");
    assert_eq!(raised.body, "intro");
}
