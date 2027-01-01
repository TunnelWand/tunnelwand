use super::service;
use sqlx::SqlitePool;
use std::time::Duration;
use tempfile::tempdir;

async fn test_pool() -> SqlitePool {
    let pool = SqlitePool::connect("sqlite::memory:")
        .await
        .expect("create in-memory pool");
    sqlx::query(
        "CREATE TABLE documents (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            device_id TEXT NOT NULL,
            title TEXT NOT NULL,
            doc_type TEXT NOT NULL DEFAULT 'scan',
            file_path TEXT NOT NULL,
            mime_type TEXT NOT NULL DEFAULT 'image/jpeg',
            page_count INTEGER NOT NULL DEFAULT 1,
            size_bytes INTEGER NOT NULL DEFAULT 0,
            source_document_ids TEXT,
            status TEXT NOT NULL DEFAULT 'ready',
            created_at TEXT NOT NULL DEFAULT (datetime('now'))
        )",
    )
    .execute(&pool)
    .await
    .expect("create documents table");
    pool
}

fn write_test_jpeg(path: &std::path::Path) {
    let img = image::RgbImage::from_pixel(20, 20, image::Rgb([200, 50, 50]));
    image::DynamicImage::ImageRgb8(img)
        .save(path)
        .expect("write test jpeg");
}

#[tokio::test]
async fn list_returns_empty_when_no_documents() {
    let pool = test_pool().await;

    let docs = service::list_documents(&pool, None).await.unwrap();

    assert!(docs.is_empty());
}

#[tokio::test]
async fn save_scanned_page_writes_file_and_row() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let doc = service::save_scanned_page(&pool, dir.path(), "device-1", "page1.jpg", vec![1, 2, 3, 4])
        .await
        .unwrap();

    assert_eq!(doc.doc_type, "scan");
    assert_eq!(doc.status, "ready");
    assert_eq!(doc.size_bytes, 4);
    assert!(std::path::Path::new(&doc.file_path).exists());
    assert!(doc.file_path.contains("documents"));

    let docs = service::list_documents(&pool, None).await.unwrap();
    assert_eq!(docs.len(), 1);
    assert_eq!(docs[0].id, doc.id);
}

#[tokio::test]
async fn delete_document_removes_row_and_file() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let doc = service::save_scanned_page(&pool, dir.path(), "device-1", "page1.jpg", vec![1, 2, 3])
        .await
        .unwrap();
    let file_path = doc.file_path.clone();

    service::delete_document(&pool, dir.path(), doc.id, None).await.unwrap();

    assert!(!std::path::Path::new(&file_path).exists());
    assert!(service::list_documents(&pool, None).await.unwrap().is_empty());
}

#[tokio::test]
async fn delete_missing_document_succeeds_without_removing_other_rows() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let doc = service::save_scanned_page(&pool, dir.path(), "device-1", "keep.jpg", vec![9, 9])
        .await
        .unwrap();

    service::delete_document(&pool, dir.path(), 999, None).await.unwrap();

    let docs = service::list_documents(&pool, None).await.unwrap();
    assert_eq!(docs.len(), 1);
    assert_eq!(docs[0].id, doc.id);
}

#[tokio::test]
async fn delete_document_rejects_file_outside_documents_dir() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");
    let outside_dir = tempdir().expect("outside tempdir");
    let outside_file = outside_dir.path().join("secret.jpg");
    std::fs::write(&outside_file, b"secret").expect("write outside file");

    let row: (i64,) = sqlx::query_as(
        "INSERT INTO documents (device_id, title, doc_type, file_path, mime_type, page_count, size_bytes, status) \
         VALUES ('device-1', 'sneaky', 'scan', ?, 'image/jpeg', 1, 6, 'ready') RETURNING id",
    )
    .bind(outside_file.to_string_lossy().as_ref())
    .fetch_one(&pool)
    .await
    .expect("insert sneaky row");

    let result = service::delete_document(&pool, dir.path(), row.0, None).await;

    assert!(result.is_err());
    assert!(outside_file.exists());
}

#[tokio::test]
async fn merge_documents_to_pdf_produces_completed_multi_page_pdf() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let doc1 = service::save_scanned_page(&pool, dir.path(), "device-1", "p1.jpg", {
        let path = dir.path().join("src1.jpg");
        write_test_jpeg(&path);
        std::fs::read(&path).unwrap()
    })
    .await
    .unwrap();
    let doc2 = service::save_scanned_page(&pool, dir.path(), "device-1", "p2.jpg", {
        let path = dir.path().join("src2.jpg");
        write_test_jpeg(&path);
        std::fs::read(&path).unwrap()
    })
    .await
    .unwrap();

    let merged = service::merge_documents_to_pdf(
        &pool,
        dir.path(),
        vec![doc1.id, doc2.id],
        "Merged".to_string(),
        None,
    )
    .await
    .unwrap();

    assert_eq!(merged.doc_type, "merged_pdf");
    assert_eq!(merged.status, "processing");
    assert_eq!(merged.page_count, 2);

    // Poll for the background job to finish (bounded wait).
    let mut final_status = merged.status.clone();
    for _ in 0..100 {
        let docs = service::list_documents(&pool, None).await.unwrap();
        if let Some(row) = docs.iter().find(|d| d.id == merged.id) {
            final_status = row.status.clone();
            if final_status != "processing" {
                break;
            }
        }
        tokio::time::sleep(Duration::from_millis(50)).await;
    }

    assert_eq!(final_status, "completed");
    assert!(std::path::Path::new(&merged.file_path).exists());
    let metadata = std::fs::metadata(&merged.file_path).unwrap();
    assert!(metadata.len() > 0);
}

#[tokio::test]
async fn merge_documents_to_pdf_errors_for_empty_ids() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let result = service::merge_documents_to_pdf(&pool, dir.path(), vec![], "Empty".to_string(), None).await;

    assert!(result.is_err());
}

#[tokio::test]
async fn merge_documents_to_pdf_errors_for_missing_source() {
    let pool = test_pool().await;
    let dir = tempdir().expect("tempdir");

    let result =
        service::merge_documents_to_pdf(&pool, dir.path(), vec![999], "Missing".to_string(), None).await;

    assert!(result.is_err());
}

// =============================================================================
// Per-device scoping
//
// The HTTP API passes `Some(device_id)` from the caller's bearer token; the
// desktop UI passes `None`. Without this, any paired device could list, merge
// and delete every other device's scans.
// =============================================================================

#[tokio::test]
async fn list_documents_scoped_to_owner_hides_other_devices() {
    let pool = test_pool().await;
    let dir = tempdir().unwrap();

    let mine = service::save_scanned_page(&pool, dir.path(), "phone-a", "a.jpg", vec![1, 2, 3])
        .await
        .unwrap();
    service::save_scanned_page(&pool, dir.path(), "phone-b", "b.jpg", vec![4, 5, 6])
        .await
        .unwrap();

    let scoped = service::list_documents(&pool, Some("phone-a")).await.unwrap();
    assert_eq!(scoped.len(), 1);
    assert_eq!(scoped[0].id, mine.id);

    // The desktop still sees both.
    assert_eq!(service::list_documents(&pool, None).await.unwrap().len(), 2);
}

#[tokio::test]
async fn delete_document_scoped_to_owner_refuses_another_devices_row() {
    let pool = test_pool().await;
    let dir = tempdir().unwrap();
    let documents_dir = dir.path().join("documents");
    std::fs::create_dir_all(&documents_dir).unwrap();

    let theirs = service::save_scanned_page(&pool, dir.path(), "phone-b", "b.jpg", vec![4, 5, 6])
        .await
        .unwrap();

    let result = service::delete_document(&pool, dir.path(), theirs.id, Some("phone-a")).await;

    assert_eq!(result.unwrap_err(), "Document not found");
    assert_eq!(service::list_documents(&pool, None).await.unwrap().len(), 1);
}

#[tokio::test]
async fn merge_documents_scoped_to_owner_refuses_another_devices_source() {
    let pool = test_pool().await;
    let dir = tempdir().unwrap();
    let documents_dir = dir.path().join("documents");
    std::fs::create_dir_all(&documents_dir).unwrap();

    let mine_path = documents_dir.join("mine.jpg");
    write_test_jpeg(&mine_path);
    let theirs_path = documents_dir.join("theirs.jpg");
    write_test_jpeg(&theirs_path);

    let mine = service::save_scanned_page(
        &pool,
        dir.path(),
        "phone-a",
        "a.jpg",
        std::fs::read(&mine_path).unwrap(),
    )
    .await
    .unwrap();
    let theirs = service::save_scanned_page(
        &pool,
        dir.path(),
        "phone-b",
        "b.jpg",
        std::fs::read(&theirs_path).unwrap(),
    )
    .await
    .unwrap();

    let result = service::merge_documents_to_pdf(
        &pool,
        dir.path(),
        vec![mine.id, theirs.id],
        "Mixed".to_string(),
        Some("phone-a"),
    )
    .await;

    assert_eq!(
        result.unwrap_err().to_string(),
        format!("Source document {} not found", theirs.id)
    );
}
