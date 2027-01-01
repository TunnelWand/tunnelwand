//! What a phone (or an unpaired host) can make the desktop store or load, and
//! whose records it can see.

use super::harness::TestServer;
use crate::features::auditlog::service as audit;
use crate::features::chat::service as chat;
use crate::features::documents::service as documents;

const SECRET: &str = "secret-of-the-phone-01";

async fn audit_rows(server: &TestServer, event: &str) -> i64 {
    sqlx::query_scalar("SELECT COUNT(*) FROM audit_log WHERE event_type = ?")
        .bind(event)
        .fetch_one(&server.pool().await)
        .await
        .unwrap()
}

/// F6, F19, F37, F98: a phone reads only its own trail and cannot erase any.
#[tokio::test]
async fn the_audit_log_is_private_and_cannot_be_cleared_by_phones() {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET).await;
    let pool = server.pool().await;
    audit::log_audit_event(&pool, "x", "other phone's secret", "info", None, None, Some("other"), None)
        .await
        .unwrap();

    let body = server
        .client
        .get(format!("{}/api/v1/auditlog", server.base))
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap()
        .text()
        .await
        .unwrap();
    assert!(!body.contains("other phone's secret"));

    let cleared = server
        .client
        .delete(format!("{}/api/v1/auditlog", server.base))
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap();
    assert_eq!(cleared.status(), 405);
    assert_eq!(audit_rows(&server, "x").await, 1);
}

/// F23, F67, F74: the log and its pages are bounded.
#[tokio::test]
async fn the_audit_log_cannot_grow_without_end() {
    let server = TestServer::start().await;
    let pool = server.pool().await;
    sqlx::query(
        "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 10050)
         INSERT INTO audit_log (event_type, action) SELECT 'old', 'a' FROM n",
    )
    .execute(&pool)
    .await
    .unwrap();
    audit::log_audit_event(&pool, "new", "a", "info", None, None, None, None)
        .await
        .unwrap();
    let total: i64 = sqlx::query_scalar("SELECT COUNT(*) FROM audit_log")
        .fetch_one(&pool)
        .await
        .unwrap();
    assert_eq!(total, audit::MAX_AUDIT_ROWS);
    let page = audit::list_audit_log(&pool, Some(1_000_000), None).await.unwrap();
    assert_eq!(page.len(), audit::MAX_AUDIT_PAGE);
}

/// F23: unauthenticated token endpoints are throttled and do not log noise.
#[tokio::test]
async fn token_endpoints_are_rate_limited() {
    let server = TestServer::start().await;
    let mut last = 0;
    for _ in 0..40 {
        last = server.refresh_status("nonsense").await;
    }
    assert_eq!(last, 429);
    tokio::time::sleep(std::time::Duration::from_millis(200)).await;
    assert!(audit_rows(&server, "token_refresh_failed").await <= 30);

    for _ in 0..20 {
        server.try_pair(serde_json::json!({})).await;
    }
    tokio::time::sleep(std::time::Duration::from_millis(200)).await;
    assert_eq!(audit_rows(&server, "rate_limit_exceeded").await, 1);
}

/// F73: one request never loads an unbounded chat.
#[tokio::test]
async fn chat_pages_are_capped() {
    let server = TestServer::start().await;
    let pool = server.pool().await;
    for i in 0..chat::MAX_CHAT_PAGE + 3 {
        chat::send_chat_message(&pool, "d", "D", &format!("m{i}"), chat::ChatDirection::Inbound)
            .await
            .unwrap();
    }
    let page = chat::get_chat_messages(&pool, "d", Some(usize::MAX)).await.unwrap();
    assert_eq!(page.len(), chat::MAX_CHAT_PAGE);
}

/// A 16-byte PNG header that claims a 30000x30000 picture.
fn huge_png() -> Vec<u8> {
    let mut png = b"\x89PNG\r\n\x1a\n\0\0\0\x0dIHDR".to_vec();
    png.extend(30_000u32.to_be_bytes());
    png.extend(30_000u32.to_be_bytes());
    png.extend([8, 2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, b'I', b'D', b'A', b'T']);
    png
}

/// F21, F35: uploads must be images of a sane size.
#[tokio::test]
async fn oversized_and_bogus_uploads_are_refused() {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET).await;
    assert!(!documents::page_is_reasonable(&huge_png()));
    for bytes in [huge_png(), b"not an image".to_vec(), vec![0; 30 * 1024 * 1024]] {
        let mut body = b"--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.jpg\"\r\n\r\n".to_vec();
        body.extend(bytes);
        body.extend(b"\r\n--b--\r\n");
        let status = server
            .client
            .post(format!("{}/api/v1/documents/upload", server.base))
            .bearer_auth(&phone.token)
            .header("content-type", "multipart/form-data; boundary=b")
            .body(body)
            .send()
            .await
            .map(|r| r.status().as_u16());
        // The server may also cut off an oversized body mid-send.
        assert!(status.map_or(true, |s| s == 400 || s == 413));
    }
}

/// F14, F30, F31, F41: merges and storage are bounded.
#[tokio::test]
async fn merges_and_storage_are_capped() {
    let server = TestServer::start().await;
    let pool = server.pool().await;
    let data = server.dir.path().join("data");
    let repeated = documents::merge_documents_to_pdf(&pool, &data, vec![1; 1000], "t".into(), Some("d")).await;
    assert!(repeated.unwrap_err().to_string().contains("different pages"));

    let page = documents::save_scanned_page(&pool, &data, "d", &"n".repeat(10_000), vec![1])
        .await
        .unwrap();
    assert_eq!(page.title.len(), documents::MAX_TITLE_CHARS);

    sqlx::query("UPDATE documents SET size_bytes = ?")
        .bind(documents::MAX_BYTES_PER_DEVICE)
        .execute(&pool)
        .await
        .unwrap();
    assert!(!documents::within_quota(&pool, "d", 1).await.unwrap());
    assert!(documents::within_quota(&pool, "someone-else", 1).await.unwrap());
}

/// F65: one phone cannot set the runtime everyone else sees.
#[tokio::test]
async fn a_phones_duration_stays_its_own() {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET).await;
    let file = server.library().join("v.mp4");
    std::fs::write(&file, b"not really a video").unwrap();
    server.state.settings.write().await.video_folders =
        vec![server.library().to_string_lossy().into_owned()];
    let status = server
        .client
        .post(format!("{}/api/v1/history/progress", server.base))
        .query(&[("path", file.to_string_lossy())])
        .bearer_auth(&phone.token)
        .json(&serde_json::json!({
            "position": 1000,
            "duration": 5000,
            "is_completed": false
        }))
        .send()
        .await
        .unwrap()
        .status();
    assert_eq!(status, 200);
    let shared: Option<f64> = sqlx::query_scalar("SELECT duration_secs FROM videos")
        .fetch_one(&server.pool().await)
        .await
        .unwrap();
    assert_eq!(shared.unwrap_or(0.0), 0.0);
}

/// F72: one device cannot hold every stream.
#[tokio::test]
async fn streams_are_limited_per_device() {
    use crate::shared::limits::{Slots, MAX_STREAMS, MAX_STREAMS_PER_DEVICE};
    let slots = Slots::new(MAX_STREAMS_PER_DEVICE, MAX_STREAMS);
    let held: Vec<_> = (0..MAX_STREAMS_PER_DEVICE)
        .map(|_| slots.take("d".to_string()).unwrap())
        .collect();
    assert!(slots.take("d".to_string()).is_none());
    drop(held);
    assert!(slots.take("d".to_string()).is_some());
}

/// F25: the real HTTPS listener refuses a host that hoards connections.
#[tokio::test]
async fn one_host_cannot_hoard_connections() {
    use crate::shared::limits::MAX_CONNECTIONS_PER_IP;
    use tokio::io::AsyncReadExt;
    let dir = tempfile::tempdir().unwrap();
    let state = std::sync::Arc::new(crate::state::AppState::new());
    crate::shared::tls::init_crypto_provider();
    let identity = crate::shared::tls::load_or_generate(dir.path(), &["127.0.0.1".to_string()]).unwrap();
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (_stop, stopped) = tokio::sync::oneshot::channel();
    tokio::spawn(crate::features::server::router::serve_https_server(
        state, vec![], listener, identity, stopped,
    ));
    tokio::time::sleep(std::time::Duration::from_millis(300)).await;

    let mut idle = Vec::new();
    for _ in 0..MAX_CONNECTIONS_PER_IP {
        idle.push(tokio::net::TcpStream::connect(addr).await.unwrap());
    }
    tokio::time::sleep(std::time::Duration::from_millis(300)).await;
    let mut extra = tokio::net::TcpStream::connect(addr).await.unwrap();
    let closed = tokio::time::timeout(std::time::Duration::from_secs(2), extra.read(&mut [0; 1]))
        .await
        .expect("the extra connection was kept open");
    assert!(matches!(closed, Ok(0) | Err(_)));
}
