//! Watch Together: access on open sockets, and limits on what a phone can grow.

use super::harness::{Phone, TestServer};
use crate::features::watchtogether::service;
use futures::{SinkExt, StreamExt};
use std::time::Duration;
use tokio_tungstenite::tungstenite::Message;

type Ws = tokio_tungstenite::WebSocketStream<
    tokio_tungstenite::MaybeTlsStream<tokio::net::TcpStream>,
>;

async fn room(server: &TestServer, host: &str, host_only: bool) -> (String, String) {
    let session = service::create_session(
        &server.state.watch_sessions,
        "Room".to_string(),
        Some("/videos/movie.mp4".to_string()),
        None,
        3600.0,
        None,
        host.to_string(),
        "Host".to_string(),
        host_only,
        None,
    )
    .await
    .unwrap();
    (session.id, session.invite_code)
}

async fn join(server: &TestServer, code: &str, phone: &Phone) {
    service::join_by_code(
        &server.state.watch_sessions,
        code,
        phone.device_id.clone(),
        "Guest".to_string(),
    )
    .await
    .unwrap();
}

async fn open(server: &TestServer, session: &str, phone: &Phone) -> Ws {
    let url = format!(
        "ws://{}/api/v1/syncplay/sessions/{session}/ws?token={}",
        server.addr, phone.token
    );
    let (mut ws, _) = tokio_tungstenite::connect_async(url).await.unwrap();
    ws.next().await.unwrap().unwrap(); // the initial SessionUpdate
    ws
}

async fn closes(ws: &mut Ws) -> bool {
    tokio::time::timeout(Duration::from_secs(5), async {
        loop {
            match ws.next().await {
                None | Some(Err(_)) | Some(Ok(Message::Close(_))) => break,
                Some(Ok(_)) => {}
            }
        }
    })
    .await
    .is_ok()
}

/// F7, F8, F42, F55, F56: revocation reaches sockets that are already open.
#[tokio::test]
async fn revoking_a_device_closes_its_open_socket() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let (session, code) = room(&server, "desktop", false).await;
    join(&server, &code, &guest).await;
    let mut ws = open(&server, &session, &guest).await;

    server
        .state
        .database
        .read()
        .await
        .as_ref()
        .unwrap()
        .revoke_device(&guest.device_id)
        .await
        .unwrap();
    assert!(closes(&mut ws).await);
}

/// F51: so does leaving the room.
#[tokio::test]
async fn leaving_a_session_closes_the_socket() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let (session, code) = room(&server, "desktop", false).await;
    join(&server, &code, &guest).await;
    let mut ws = open(&server, &session, &guest).await;

    service::leave_session(&server.state.watch_sessions, &session, &guest.device_id)
        .await
        .unwrap();
    assert!(closes(&mut ws).await);
}

/// F105: stopping the server ends upgraded connections too.
#[tokio::test]
async fn stopping_the_server_closes_sockets() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let (session, code) = room(&server, "desktop", false).await;
    join(&server, &code, &guest).await;
    let mut ws = open(&server, &session, &guest).await;

    crate::features::server::service::stop_server(&server.state)
        .await
        .unwrap();
    assert!(closes(&mut ws).await);
}

/// F32: one oversized frame is refused instead of buffered.
#[tokio::test]
async fn oversized_frames_end_the_socket() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let (session, code) = room(&server, "desktop", false).await;
    join(&server, &code, &guest).await;
    let mut ws = open(&server, &session, &guest).await;

    let _ = ws.send(Message::Text("x".repeat(64 * 1024))).await;
    assert!(closes(&mut ws).await);
}

/// F90: in a host-only room a guest cannot pause or resume through Buffering/Ready.
#[tokio::test]
async fn guests_cannot_drive_a_host_only_room() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let (session, code) = room(&server, "desktop", true).await;
    join(&server, &code, &guest).await;
    service::update_playback(&server.state.watch_sessions, &session, "playing", 5.0)
        .await
        .unwrap();
    let mut ws = open(&server, &session, &guest).await;

    ws.send(Message::Text(
        serde_json::json!({ "type": "Buffering", "data": { "device_id": "guest" } }).to_string(),
    ))
    .await
    .unwrap();
    let reply = ws.next().await.unwrap().unwrap().into_text().unwrap();
    assert!(reply.contains("Only the host"), "{reply}");
    let status = service::get_session(&server.state.watch_sessions, &session)
        .await
        .unwrap()
        .status;
    assert_eq!(status, "playing");
}

/// F60: an ended room stays ended.
#[tokio::test]
async fn an_ended_session_cannot_be_reopened() {
    let server = TestServer::start().await;
    let (session, _) = room(&server, "desktop", false).await;
    let store = &server.state.watch_sessions;
    service::end_session(store, &session).await.unwrap();

    assert!(service::update_playback(store, &session, "playing", 1.0).await.is_err());
    assert!(
        service::update_video(store, &session, "/v.mp4".into(), "v".into(), 1.0, None)
            .await
            .is_err()
    );
    assert_eq!(service::get_session(store, &session).await.unwrap().status, "ended");
}

/// F12, F15, F22: rooms, names, transcripts and video references are bounded.
#[tokio::test]
async fn session_growth_is_capped() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let create = |name: String, video: String| {
        server
            .client
            .post(format!("{}/api/v1/syncplay/sessions", server.base))
            .bearer_auth(&guest.token)
            .json(&serde_json::json!({ "name": name, "video_path": video }))
            .send()
    };

    let too_long = create("r".into(), "x".repeat(100_000)).await.unwrap();
    assert_eq!(too_long.status(), 400);

    let first: serde_json::Value = create("n".repeat(10_000), String::new())
        .await
        .unwrap()
        .json()
        .await
        .unwrap();
    assert_eq!(first["name"].as_str().unwrap().len(), service::MAX_SESSION_NAME_CHARS);

    for _ in 1..service::MAX_SESSIONS_PER_HOST {
        assert_eq!(create("r".into(), String::new()).await.unwrap().status(), 200);
    }
    assert_eq!(create("r".into(), String::new()).await.unwrap().status(), 400);

    let id = first["id"].as_str().unwrap();
    for i in 0..service::MAX_SESSION_MESSAGES + 5 {
        service::send_message(
            &server.state.watch_sessions,
            id,
            guest.device_id.clone(),
            "Guest".into(),
            format!("m{i}"),
        )
        .await
        .unwrap();
    }
    let session = service::get_session(&server.state.watch_sessions, id).await.unwrap();
    assert_eq!(session.messages.len(), service::MAX_SESSION_MESSAGES);
    assert!(session.for_broadcast().messages.is_empty());
}

/// F81: invite codes cannot be tried at speed.
#[tokio::test]
async fn invite_code_guessing_is_throttled() {
    let server = TestServer::start().await;
    let guest = server.pair("guest", "secret-of-the-guest-01").await;
    let mut last = 0;
    for _ in 0..11 {
        last = server
            .client
            .post(format!("{}/api/v1/syncplay/join", server.base))
            .bearer_auth(&guest.token)
            .json(&serde_json::json!({ "invite_code": "000000" }))
            .send()
            .await
            .unwrap()
            .status()
            .as_u16();
    }
    assert_eq!(last, 429);
}
