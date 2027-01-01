use super::domain::*;
use super::rate_limiter::RateLimiter;
use crate::state::AppState;
use std::sync::Arc;

// =============================================================================
// Rate Limiter Tests
// =============================================================================

#[tokio::test]
async fn test_rate_limiter_allows_under_limit() {
    let limiter = RateLimiter::new(3, 60);
    let ip = "192.168.1.1";

    assert!(limiter.check(ip).await);
    assert!(limiter.check(ip).await);
    assert!(limiter.check(ip).await);
}

#[tokio::test]
async fn test_rate_limiter_blocks_over_limit() {
    let limiter = RateLimiter::new(3, 60);
    let ip = "192.168.1.1";

    limiter.check(ip).await;
    limiter.check(ip).await;
    limiter.check(ip).await;

    // 4th should fail
    assert!(!limiter.check(ip).await);
}

#[tokio::test]
async fn test_rate_limiter_per_ip() {
    let limiter = RateLimiter::new(2, 60);

    // Fill up one IP
    limiter.check("10.0.0.1").await;
    limiter.check("10.0.0.1").await;
    assert!(!limiter.check("10.0.0.1").await);

    // Different IP should still pass
    assert!(limiter.check("10.0.0.2").await);
}

#[tokio::test]
async fn test_rate_limiter_remaining() {
    let limiter = RateLimiter::new(5, 60);
    let ip = "192.168.1.1";

    assert_eq!(limiter.remaining(ip).await, 5);

    limiter.check(ip).await;
    assert_eq!(limiter.remaining(ip).await, 4);

    limiter.check(ip).await;
    limiter.check(ip).await;
    assert_eq!(limiter.remaining(ip).await, 2);
}

// =============================================================================
// Domain Tests
// =============================================================================

#[test]
fn test_server_status_creation() {
    let status = ServerStatus {
        running: true,
        ip: "192.168.1.100".to_string(),
        port: 3030,
        uptime_secs: 120,
    };
    assert!(status.running);
    assert_eq!(status.port, 3030);
    assert_eq!(status.uptime_secs, 120);
}

#[test]
fn test_system_stats_creation() {
    let stats = SystemStats {
        cpu_usage: 25.5,
        memory_used: 4_000_000,
        memory_total: 8_000_000,
        disk_used: 100_000_000,
        disk_total: 500_000_000,
    };
    assert_eq!(stats.cpu_usage, 25.5);
    assert_eq!(stats.memory_total, 8_000_000);
}

#[test]
fn test_server_status_serialization() {
    let status = ServerStatus {
        running: true,
        ip: "127.0.0.1".to_string(),
        port: 8080,
        uptime_secs: 60,
    };
    let json = serde_json::to_string(&status).unwrap();
    assert!(json.contains("\"running\":true"));
    assert!(json.contains("\"port\":8080"));
}

// =============================================================================
// TLS
//
// The pinning scheme only works if the certificate the server actually
// presents on the wire is the one whose fingerprint went into the pairing QR.
// These drive the real `serve_https_server` over a loopback socket and check
// exactly that, rather than trusting the two to stay in step.
// =============================================================================

/// Serve on an ephemeral port and return (addr, identity, shutdown sender).
async fn start_tls_server(
    data_dir: &std::path::Path,
) -> (
    std::net::SocketAddr,
    crate::shared::tls::TlsIdentity,
    tokio::sync::oneshot::Sender<()>,
) {
    use std::sync::Arc;

    let app_state = Arc::new(crate::state::AppState::new());
    let identity =
        crate::shared::tls::load_or_generate(data_dir, &["127.0.0.1".to_string()]).unwrap();

    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (shutdown_tx, shutdown_rx) = tokio::sync::oneshot::channel();

    let serve_identity = identity.clone();
    tokio::spawn(async move {
        let _ = crate::features::server::router::serve_https_server(
            app_state,
            Vec::new(),
            listener,
            serve_identity,
            shutdown_rx,
        )
        .await;
    });

    // Give the accept loop a moment to come up.
    tokio::time::sleep(std::time::Duration::from_millis(200)).await;

    (addr, identity, shutdown_tx)
}

#[tokio::test]
async fn the_server_speaks_tls_and_plaintext_requests_do_not_work() {
    let dir = tempfile::tempdir().unwrap();
    let (addr, _identity, _shutdown) = start_tls_server(dir.path()).await;

    let client = reqwest::Client::builder()
        .danger_accept_invalid_certs(true)
        .timeout(std::time::Duration::from_secs(5))
        .build()
        .unwrap();

    // The status is 503 here — this AppState has no database, so /health
    // reports degraded. That is the handler behaving correctly; what matters
    // for this test is that the request completed over TLS and reached the
    // real router.
    let https = client
        .get(format!("https://{addr}/health"))
        .send()
        .await
        .expect("https request should succeed");
    let body: serde_json::Value = https.json().await.unwrap();
    assert_eq!(body["app"], "TunnelWand");

    // The same request without TLS must not be answered.
    let plaintext = client.get(format!("http://{addr}/health")).send().await;
    assert!(
        plaintext.is_err(),
        "plaintext request to a TLS listener must fail"
    );
}

/// The fingerprint published in the pairing QR must equal the fingerprint of
/// the leaf certificate the handshake presents — if these ever drift, every
/// pinning client breaks.
#[tokio::test]
async fn the_served_certificate_matches_the_published_fingerprint() {
    let dir = tempfile::tempdir().unwrap();
    let (addr, identity, _shutdown) = start_tls_server(dir.path()).await;

    let presented = fetch_peer_certificate_der(addr).await;

    assert_eq!(
        crate::shared::tls::fingerprint_from_der(&presented),
        identity.fingerprint_sha256,
    );
}

/// Restarting must not rotate the identity out from under paired devices.
#[tokio::test]
async fn the_served_certificate_survives_a_restart() {
    let dir = tempfile::tempdir().unwrap();

    let (addr, first, shutdown) = start_tls_server(dir.path()).await;
    let before = fetch_peer_certificate_der(addr).await;
    drop(shutdown);
    tokio::time::sleep(std::time::Duration::from_millis(300)).await;

    let (addr, second, _shutdown) = start_tls_server(dir.path()).await;
    let after = fetch_peer_certificate_der(addr).await;

    assert_eq!(first.fingerprint_sha256, second.fingerprint_sha256);
    assert_eq!(before, after);
}

/// Open a TLS connection accepting anything, and return the leaf cert's DER.
async fn fetch_peer_certificate_der(addr: std::net::SocketAddr) -> Vec<u8> {
    let client = reqwest::Client::builder()
        .danger_accept_invalid_certs(true)
        .tls_info(true)
        .timeout(std::time::Duration::from_secs(5))
        .build()
        .unwrap();

    let response = client
        .get(format!("https://{addr}/health"))
        .send()
        .await
        .expect("handshake should succeed");

    response
        .extensions()
        .get::<reqwest::tls::TlsInfo>()
        .and_then(|info| info.peer_certificate().map(|der| der.to_vec()))
        .expect("peer certificate should be exposed")
}

// =============================================================================
// Indexed library list (`GET /api/v1/videos`)
// =============================================================================

/// Drives the real router: the handler existed for a release without being
/// registered, which a handler-level test cannot notice.
#[tokio::test]
async fn videos_list_requires_auth_and_returns_only_files_inside_library_roots() {
    let data_dir = tempfile::tempdir().unwrap();
    let library = tempfile::tempdir().unwrap();
    let outside = tempfile::tempdir().unwrap();
    let inside_path = library.path().join("movie.mp4");
    let outside_path = outside.path().join("private.mp4");
    std::fs::write(&inside_path, b"movie").unwrap();
    std::fs::write(&outside_path, b"private").unwrap();
    let inside = inside_path.to_string_lossy().to_string();

    let state = Arc::new(AppState::new());
    let db = crate::shared::database::Database::new(&data_dir.path().join("test.db"))
        .await
        .unwrap();
    sqlx::query("INSERT INTO paired_devices (device_id, device_name) VALUES ('phone', 'Phone')")
        .execute(&db.pool)
        .await
        .unwrap();
    for path in [&inside, &outside_path.to_string_lossy().to_string()] {
        sqlx::query(
            "INSERT INTO videos (path, name, size, mime_type, media_type, duration_secs, thumbnail_path, modified_at)
             VALUES (?, 'movie.mp4', 5, 'video/mp4', 'video', 12.5, NULL, '2026-01-02 03:04')",
        )
        .bind(path)
        .execute(&db.pool)
        .await
        .unwrap();
    }
    *state.database.write().await = Some(db);
    state.settings.write().await.video_folders =
        vec![library.path().to_string_lossy().to_string()];

    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (_shutdown, shutdown_rx) = tokio::sync::oneshot::channel();
    tokio::spawn(super::router::serve_http_server(
        Arc::clone(&state),
        Vec::new(),
        listener,
        shutdown_rx,
    ));

    let url = format!("http://{addr}/api/v1/videos");
    let client = reqwest::Client::new();
    let unauthenticated = client.get(&url).send().await.unwrap();
    assert_eq!(unauthenticated.status(), reqwest::StatusCode::UNAUTHORIZED);

    let key = state.paseto_key.read().await.clone();
    let token = crate::features::auth::domain::create_access_token(&key, "phone", "Phone", 1)
        .unwrap()
        .0;
    let response = client.get(&url).bearer_auth(token).send().await.unwrap();
    assert_eq!(response.status(), reqwest::StatusCode::OK);

    // The exact shape Android's `VideoListResponse` / `VideoDto` decode.
    let body: serde_json::Value = response.json().await.unwrap();
    assert_eq!(
        body,
        serde_json::json!({
            "videos": [{
                "id": inside,
                "path": inside,
                "name": "movie.mp4",
                "size": 5,
                "mime_type": "video/mp4",
                "media_type": "video",
                "duration_secs": 12.5,
                "thumbnail_path": null,
                "modified_at": "2026-01-02 03:04"
            }]
        })
    );
}

// =============================================================================
// Saved progress for one video (`GET /api/v1/history/progress`)
// =============================================================================

#[tokio::test]
async fn video_progress_is_scoped_to_the_calling_device() {
    let data_dir = tempfile::tempdir().unwrap();
    let state = Arc::new(AppState::new());
    let db = crate::shared::database::Database::new(&data_dir.path().join("test.db"))
        .await
        .unwrap();
    let movie = data_dir.path().join("a movie.mp4");
    std::fs::write(&movie, b"movie").unwrap();
    let movie = std::fs::canonicalize(&movie).unwrap().to_string_lossy().into_owned();
    state.settings.write().await.video_folders =
        vec![data_dir.path().to_string_lossy().into_owned()];
    let insert_video = format!(
        "INSERT INTO videos (id, path, name, size, duration_secs) VALUES (7, '{movie}', 'a movie.mp4', 5, 100.0)"
    );
    for sql in [
        "INSERT INTO paired_devices (device_id, device_name) VALUES ('phone', 'Phone')",
        "INSERT INTO paired_devices (device_id, device_name) VALUES ('tablet', 'Tablet')",
        insert_video.as_str(),
        "INSERT INTO watch_history (device_id, video_id, progress_secs) VALUES ('phone', 7, 42.5)",
    ] {
        sqlx::query(sql).execute(&db.pool).await.unwrap();
    }
    *state.database.write().await = Some(db);

    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (_shutdown, shutdown_rx) = tokio::sync::oneshot::channel();
    tokio::spawn(super::router::serve_http_server(
        Arc::clone(&state),
        Vec::new(),
        listener,
        shutdown_rx,
    ));

    let key = state.paseto_key.read().await.clone();
    let token = |device: &str| {
        crate::features::auth::domain::create_access_token(&key, device, device, 1)
            .unwrap()
            .0
    };
    let client = reqwest::Client::new();
    let get = |device: &str, path: &str| {
        client
            .get(format!("http://{addr}/api/v1/history/progress"))
            .query(&[("path", path)])
            .bearer_auth(token(device))
            .send()
    };

    let unauthenticated = client
        .get(format!("http://{addr}/api/v1/history/progress?path=x"))
        .send()
        .await
        .unwrap();
    assert_eq!(unauthenticated.status(), reqwest::StatusCode::UNAUTHORIZED);

    let mine: serde_json::Value = get("phone", &movie)
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(mine["entry"]["position"], 42_500);
    assert_eq!(mine["entry"]["duration"], 100_000);
    assert_eq!(mine["entry"]["is_completed"], false);

    for (device, path) in [("tablet", movie.as_str()), ("phone", "/m/other.mp4")] {
        let body: serde_json::Value = get(device, path).await.unwrap().json().await.unwrap();
        assert_eq!(body, serde_json::json!({ "entry": null }));
    }
}
