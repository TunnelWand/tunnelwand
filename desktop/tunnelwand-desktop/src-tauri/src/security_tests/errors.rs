//! Failure paths over the real router: the right status, and no internals.

use super::harness::{Phone, TestServer};

const SECRET: &str = "secret-secret-secret";

async fn paired() -> (TestServer, Phone) {
    let server = TestServer::start().await;
    let phone = server.pair("phone", SECRET).await;
    (server, phone)
}

async fn run(server: &TestServer, sql: &str) {
    sqlx::query(sql).execute(&server.pool().await).await.unwrap();
}

async fn post(
    server: &TestServer,
    phone: &Phone,
    path: &str,
    body: serde_json::Value,
) -> (u16, serde_json::Value) {
    let response = server
        .client
        .post(format!("{}{path}", server.base))
        .bearer_auth(&phone.token)
        .json(&body)
        .send()
        .await
        .unwrap();
    let status = response.status().as_u16();
    (status, response.json().await.unwrap_or_default())
}

async fn get(server: &TestServer, phone: &Phone, path: &str) -> serde_json::Value {
    server
        .client
        .get(format!("{}{path}", server.base))
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap()
        .json()
        .await
        .unwrap()
}

fn library_file(server: &TestServer) -> String {
    let path = server.library().join("film.mp4");
    std::fs::write(&path, b"not really a film").unwrap();
    path.to_string_lossy().into_owned()
}

#[tokio::test]
async fn a_database_failure_does_not_say_what_failed() {
    let (server, phone) = paired().await;
    run(&server, "DROP TABLE chat_messages").await;

    let body = get(&server, &phone, "/api/v1/chat/messages").await;

    assert_eq!(body["error"], "Internal error");
}

#[tokio::test]
async fn a_failed_session_check_is_not_reported_as_revoked() {
    let (server, phone) = paired().await;
    run(&server, "ALTER TABLE paired_devices RENAME COLUMN session_id TO gone").await;

    // 401 would make the phone drop its pairing.
    assert_eq!(server.status_of_get("/api/v1/favorites", &phone.token).await, 503);
}

#[tokio::test]
async fn a_failed_revocation_check_on_refresh_is_not_reported_as_revoked() {
    let (server, phone) = paired().await;
    run(&server, "ALTER TABLE paired_devices RENAME COLUMN is_revoked TO gone").await;

    assert_eq!(server.refresh_status(&phone.refresh_token).await, 500);
}

#[tokio::test]
async fn a_failed_refresh_keeps_the_old_token_usable() {
    let (server, phone) = paired().await;
    run(
        &server,
        "CREATE TRIGGER full BEFORE INSERT ON refresh_tokens BEGIN SELECT RAISE(ABORT, 'full'); END",
    )
    .await;
    assert_eq!(server.refresh_status(&phone.refresh_token).await, 500);

    run(&server, "DROP TRIGGER full").await;

    assert_eq!(server.refresh_status(&phone.refresh_token).await, 200);
}

#[tokio::test]
async fn revoke_does_not_claim_success_when_the_token_cannot_be_read() {
    let (server, phone) = paired().await;
    run(&server, "DROP TABLE refresh_tokens").await;

    let body = serde_json::json!({ "refresh_token": phone.refresh_token });
    let (status, _) = post(&server, &phone, "/api/v1/auth/revoke", body).await;

    assert_eq!(status, 500);
}

#[tokio::test]
async fn a_database_failure_is_not_access_denied() {
    let (server, phone) = paired().await;
    let film = library_file(&server);
    let thumbnails = server.dir.path().join("data").join("thumbnails");
    std::fs::create_dir_all(&thumbnails).unwrap();
    let thumbnail = thumbnails.join("film.jpg");
    std::fs::write(&thumbnail, b"jpg").unwrap();
    run(&server, "ALTER TABLE videos RENAME TO gone").await;

    let (created, _) = post(
        &server,
        &phone,
        "/api/v1/syncplay/sessions",
        serde_json::json!({ "video_path": film }),
    )
    .await;
    assert_eq!(created, 500);

    let path = format!("/api/v1/thumbnail?path={}", thumbnail.display());
    assert_eq!(server.status_of_get(&path, &phone.token).await, 500);
}

#[tokio::test]
async fn a_message_to_a_missing_party_is_not_found() {
    let (server, phone) = paired().await;

    let (status, _) = post(
        &server,
        &phone,
        "/api/v1/syncplay/sessions/nope/messages",
        serde_json::json!({ "text": "hi" }),
    )
    .await;

    assert_eq!(status, 404);
}

#[tokio::test]
async fn an_impossible_clip_range_is_a_bad_request() {
    let (server, phone) = paired().await;
    let film = library_file(&server);

    let (status, _) = post(
        &server,
        &phone,
        "/api/v1/clips",
        serde_json::json!({ "video_path": film, "title": "t", "start_secs": 5.0, "end_secs": 1.0 }),
    )
    .await;

    assert_eq!(status, 400);
}

#[tokio::test]
async fn merge_refusals_have_their_own_status_and_reason() {
    let (server, phone) = paired().await;
    let merge = |ids: serde_json::Value| {
        post(
            &server,
            &phone,
            "/api/v1/documents/merge",
            serde_json::json!({ "document_ids": ids, "title": "t" }),
        )
    };

    let (status, body) = merge(serde_json::json!([])).await;
    assert_eq!(status, 400);
    assert!(body["error"].as_str().unwrap().contains("At least one"));

    assert_eq!(merge(serde_json::json!([999])).await.0, 404);
}

#[tokio::test]
async fn phones_are_not_told_desktop_paths() {
    let (server, phone) = paired().await;
    run(
        &server,
        "INSERT INTO documents (device_id, title, doc_type, file_path, mime_type, page_count, size_bytes, status) \
         VALUES ('phone', 't', 'scan', '/home/owner/scan.jpg', 'image/jpeg', 1, 1, 'ready')",
    )
    .await;
    run(
        &server,
        "INSERT INTO downloads (url, file_name, output_path) VALUES ('u', 'f', '/home/owner/f')",
    )
    .await;

    let documents = get(&server, &phone, "/api/v1/documents/list").await;
    let downloads = get(&server, &phone, "/api/v1/downloads").await;

    assert_eq!(documents[0]["file_path"], "");
    assert!(downloads[0]["output_path"].is_null());
}

#[tokio::test]
async fn a_phone_cannot_delete_the_computers_download_records() {
    let (server, phone) = paired().await;
    run(&server, "INSERT INTO downloads (id, url, file_name) VALUES (7, 'u', 'f')").await;

    let response = server
        .client
        .delete(format!("{}/api/v1/downloads/7", server.base))
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap();

    assert_eq!(response.status(), 403);
    let downloads = get(&server, &phone, "/api/v1/downloads").await;
    assert_eq!(downloads.as_array().unwrap().len(), 1);
}

#[tokio::test]
async fn pairing_raises_a_notification_that_a_phone_cannot_clear_for_others() {
    let (server, phone) = paired().await;

    let response = server
        .client
        .delete(format!("{}/api/v1/notifications", server.base))
        .bearer_auth(&phone.token)
        .send()
        .await
        .unwrap();

    assert_eq!(response.status(), 200);
    let mine = get(&server, &phone, "/api/v1/notifications").await;
    assert_eq!(mine.as_array().unwrap().len(), 0);
    let desktop = server.state.notifications.read().await;
    assert_eq!(desktop.len(), 1);
    assert_eq!(desktop[0].title, "Phone added");
}
