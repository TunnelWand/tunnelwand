//! Two-client integration tests for the Watch Together playback-sync
//! WebSocket. These run the real Axum server over a real TCP listener and
//! drive it with two independent WebSocket clients, so they cover the parts
//! unit tests can't: broadcast fan-out between clients, host-only gating, and
//! drift correction reaching only the client that drifted.

use crate::features::auth::domain::create_access_token;
use crate::features::watchtogether::service;
use crate::state::AppState;
use futures::{SinkExt, StreamExt};
use std::sync::Arc;
use std::time::Duration;
use tokio::net::TcpListener;
use tokio_tungstenite::tungstenite::Message;

const HOST_ID: &str = "device-host";
const GUEST_ID: &str = "device-guest";

struct TestServer {
    addr: std::net::SocketAddr,
    app_state: Arc<AppState>,
    _shutdown: tokio::sync::oneshot::Sender<()>,
}

async fn start_server() -> TestServer {
    let app_state = Arc::new(AppState::new());
    let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
    let addr = listener.local_addr().unwrap();
    let (shutdown_tx, shutdown_rx) = tokio::sync::oneshot::channel();

    let serve_state = Arc::clone(&app_state);
    tokio::spawn(async move {
        let _ = crate::features::server::router::serve_http_server(
            serve_state,
            Vec::new(),
            listener,
            shutdown_rx,
        )
        .await;
    });

    // Let the listener come up before clients dial in.
    tokio::time::sleep(Duration::from_millis(100)).await;

    TestServer {
        addr,
        app_state,
        _shutdown: shutdown_tx,
    }
}

async fn token_for(server: &TestServer, device_id: &str, device_name: &str) -> String {
    let key = server.app_state.paseto_key.read().await.clone();
    create_access_token(&key, device_id, device_name, 1).unwrap().0
}

type WsStream = tokio_tungstenite::WebSocketStream<
    tokio_tungstenite::MaybeTlsStream<tokio::net::TcpStream>,
>;

async fn connect_ws(server: &TestServer, session_id: &str, token: &str) -> WsStream {
    let url = format!(
        "ws://{}/api/v1/syncplay/sessions/{}/ws?token={}",
        server.addr, session_id, token
    );
    let (stream, _) = tokio_tungstenite::connect_async(url).await.expect("ws connect");
    stream
}

/// Reads frames until one parses as the wanted message `type`, or times out.
async fn next_message_of_type(ws: &mut WsStream, wanted: &str) -> Option<serde_json::Value> {
    let deadline = tokio::time::Instant::now() + Duration::from_secs(3);
    loop {
        let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
        if remaining.is_zero() {
            return None;
        }
        match tokio::time::timeout(remaining, ws.next()).await {
            Ok(Some(Ok(Message::Text(text)))) => {
                if let Ok(json) = serde_json::from_str::<serde_json::Value>(&text) {
                    if json.get("type").and_then(|t| t.as_str()) == Some(wanted) {
                        return Some(json);
                    }
                }
            }
            Ok(Some(Ok(_))) => continue,
            _ => return None,
        }
    }
}

async fn send(ws: &mut WsStream, message: serde_json::Value) {
    ws.send(Message::Text(message.to_string())).await.unwrap();
}

async fn create_session(server: &TestServer, host_only_control: bool) -> String {
    service::create_session(
        &server.app_state.watch_sessions,
        "Test".to_string(),
        Some("/videos/movie.mp4".to_string()),
        Some("movie.mp4".to_string()),
        3600.0,
        None,
        HOST_ID.to_string(),
        "Host".to_string(),
        host_only_control,
        None,
    )
    .await
    .unwrap()
    .id
}

/// Rewinds a session's `last_sync_ms` so the server's clock believes that much
/// playback time has already elapsed.
async fn backdate_last_sync(server: &TestServer, session_id: &str, by_ms: i64) {
    let mut sessions = server.app_state.watch_sessions.write().await;
    let session = sessions.iter_mut().find(|s| s.id == session_id).unwrap();
    session.last_sync_ms -= by_ms;
}

/// Waits out the server's drift sustain window. The damping state lives inside
/// the per-connection ws task, so there is nothing to reach in and mutate —
/// this genuinely sleeps.
async fn backdate_sync_state(_ws: &mut WsStream, _server: &TestServer, _session_id: &str) {
    tokio::time::sleep(Duration::from_millis(3_200)).await;
}

async fn join_as_guest(server: &TestServer, session_id: &str) {
    let session = service::get_session(&server.app_state.watch_sessions, session_id)
        .await
        .unwrap();
    service::join_by_code(
        &server.app_state.watch_sessions,
        &session.invite_code,
        GUEST_ID.to_string(),
        "Guest".to_string(),
    )
    .await
    .unwrap();
}

#[tokio::test]
async fn joining_client_immediately_receives_current_session_state() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    let update = next_message_of_type(&mut ws, "SessionUpdate")
        .await
        .expect("should get initial SessionUpdate on connect");

    assert_eq!(update["data"]["id"], session_id.as_str());
}

#[tokio::test]
async fn play_from_one_client_reaches_the_other() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    join_as_guest(&server, &session_id).await;

    let host_token = token_for(&server, HOST_ID, "Host").await;
    let guest_token = token_for(&server, GUEST_ID, "Guest").await;

    let mut host_ws = connect_ws(&server, &session_id, &host_token).await;
    let mut guest_ws = connect_ws(&server, &session_id, &guest_token).await;

    // Drain each client's initial state frame.
    next_message_of_type(&mut host_ws, "SessionUpdate").await;
    next_message_of_type(&mut guest_ws, "SessionUpdate").await;

    send(
        &mut host_ws,
        serde_json::json!({"type": "Play", "data": {"position_secs": 42.0}}),
    )
    .await;

    let update = next_message_of_type(&mut guest_ws, "SessionUpdate")
        .await
        .expect("guest should receive the host's Play");

    assert_eq!(update["data"]["status"], "playing");
    assert!((update["data"]["position_secs"].as_f64().unwrap() - 42.0).abs() < 1.0);
}

#[tokio::test]
async fn pause_and_seek_also_fan_out() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    join_as_guest(&server, &session_id).await;

    let host_token = token_for(&server, HOST_ID, "Host").await;
    let guest_token = token_for(&server, GUEST_ID, "Guest").await;

    let mut host_ws = connect_ws(&server, &session_id, &host_token).await;
    let mut guest_ws = connect_ws(&server, &session_id, &guest_token).await;
    next_message_of_type(&mut host_ws, "SessionUpdate").await;
    next_message_of_type(&mut guest_ws, "SessionUpdate").await;

    send(
        &mut host_ws,
        serde_json::json!({"type": "Seek", "data": {"position_secs": 300.0}}),
    )
    .await;
    let update = next_message_of_type(&mut guest_ws, "SessionUpdate")
        .await
        .expect("guest should receive the seek");
    assert!((update["data"]["position_secs"].as_f64().unwrap() - 300.0).abs() < 1.0);

    send(
        &mut host_ws,
        serde_json::json!({"type": "Pause", "data": {"position_secs": 305.0}}),
    )
    .await;
    let update = next_message_of_type(&mut guest_ws, "SessionUpdate")
        .await
        .expect("guest should receive the pause");
    assert_eq!(update["data"]["status"], "paused");
}

/// The host-only toggle must actually stop a guest from driving playback.
#[tokio::test]
async fn host_only_session_rejects_guest_control() {
    let server = start_server().await;
    let session_id = create_session(&server, true).await;
    join_as_guest(&server, &session_id).await;

    let guest_token = token_for(&server, GUEST_ID, "Guest").await;
    let mut guest_ws = connect_ws(&server, &session_id, &guest_token).await;
    next_message_of_type(&mut guest_ws, "SessionUpdate").await;

    send(
        &mut guest_ws,
        serde_json::json!({"type": "Play", "data": {"position_secs": 10.0}}),
    )
    .await;

    let error = next_message_of_type(&mut guest_ws, "Error")
        .await
        .expect("guest should be rejected in a host-only session");
    assert!(
        error["data"]["message"]
            .as_str()
            .unwrap()
            .contains("host"),
        "expected a host-only rejection, got {error}"
    );

    // And the session must be unchanged.
    let session = service::get_session(&server.app_state.watch_sessions, &session_id)
        .await
        .unwrap();
    assert_eq!(session.status, "live");
    assert_eq!(session.position_secs, 0.0);
}

#[tokio::test]
async fn host_can_still_control_a_host_only_session() {
    let server = start_server().await;
    let session_id = create_session(&server, true).await;
    let host_token = token_for(&server, HOST_ID, "Host").await;

    let mut host_ws = connect_ws(&server, &session_id, &host_token).await;
    next_message_of_type(&mut host_ws, "SessionUpdate").await;

    send(
        &mut host_ws,
        serde_json::json!({"type": "Play", "data": {"position_secs": 15.0}}),
    )
    .await;

    let update = next_message_of_type(&mut host_ws, "SessionUpdate")
        .await
        .expect("host's own command should be accepted");
    assert_eq!(update["data"]["status"], "playing");
}

/// A client reporting a position that matches normal playback must NOT be
/// corrected — the regression that made sync unusable.
#[tokio::test]
async fn sync_check_in_agreement_gets_no_corrective_seek() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    send(
        &mut ws,
        serde_json::json!({"type": "Play", "data": {"position_secs": 100.0}}),
    )
    .await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    // Pretend 30s of real playback has elapsed since that Play. Without the
    // moving server clock the session would still think it sits at 100s, and
    // this client — which has simply been playing normally — would be yanked
    // backwards. Backdating rather than sleeping keeps the test fast.
    backdate_last_sync(&server, &session_id, 30_000).await;

    // Report the position 30s of playback would actually have reached.
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 130.0, "latency_ms": 20}}),
    )
    .await;

    assert!(
        next_message_of_type(&mut ws, "Seek").await.is_none(),
        "a normally-playing client must not be yanked by a corrective seek"
    );
}

/// Drift correction applies to FOLLOWERS (the host is the clock), and only
/// after the drift has PERSISTED. A single out-of-sync sample must never move
/// anyone — that undamped behaviour is what produced the stutter loop:
/// seek → rebuffer → more drift → seek.
#[tokio::test]
async fn a_single_drifted_sample_does_not_trigger_a_seek() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    join_as_guest(&server, &session_id).await;
    let token = token_for(&server, GUEST_ID, "Guest").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    service::update_playback(&server.app_state.watch_sessions, &session_id, "paused", 100.0)
        .await
        .unwrap();

    // Way out of sync, but only once.
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 40.0, "latency_ms": 20}}),
    )
    .await;

    assert!(
        next_message_of_type(&mut ws, "Seek").await.is_none(),
        "one bad sample must not cause a seek — it needs to be sustained"
    );
}

/// Once the drift has persisted past the sustain window, we do act — and the
/// seek target overshoots, because the seek itself takes time and landing
/// exactly on target means arriving already late.
#[tokio::test]
async fn sustained_drift_is_corrected_with_overshoot() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    join_as_guest(&server, &session_id).await;
    let token = token_for(&server, GUEST_ID, "Guest").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    service::update_playback(&server.app_state.watch_sessions, &session_id, "paused", 100.0)
        .await
        .unwrap();

    // First report starts the clock on the drift; it should not correct yet.
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 40.0, "latency_ms": 20}}),
    )
    .await;
    assert!(next_message_of_type(&mut ws, "Seek").await.is_none());

    // Pretend the sustain window has elapsed, then report again.
    backdate_sync_state(&mut ws, &server, &session_id).await;
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 40.0, "latency_ms": 20}}),
    )
    .await;

    let seek = next_message_of_type(&mut ws, "Seek")
        .await
        .expect("sustained drift should be corrected");
    let target = seek["data"]["position_secs"].as_f64().unwrap();
    assert!(
        target > 100.0,
        "seek target should overshoot the session position, got {target}"
    );
}

/// Sessions must not leak state into each other — the reason each session has
/// its own broadcast channel rather than one global one.
#[tokio::test]
async fn updates_do_not_leak_across_sessions() {
    let server = start_server().await;
    let session_a = create_session(&server, false).await;
    let session_b = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;

    let mut ws_a = connect_ws(&server, &session_a, &token).await;
    let mut ws_b = connect_ws(&server, &session_b, &token).await;
    next_message_of_type(&mut ws_a, "SessionUpdate").await;
    next_message_of_type(&mut ws_b, "SessionUpdate").await;

    send(
        &mut ws_a,
        serde_json::json!({"type": "Play", "data": {"position_secs": 50.0}}),
    )
    .await;

    // Session B's client must hear nothing about session A.
    assert!(
        next_message_of_type(&mut ws_b, "SessionUpdate").await.is_none(),
        "a session's updates must not reach another session's clients"
    );
}

#[tokio::test]
async fn connection_without_a_token_is_rejected() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;

    let url = format!(
        "ws://{}/api/v1/syncplay/sessions/{}/ws",
        server.addr, session_id
    );
    assert!(
        tokio_tungstenite::connect_async(url).await.is_err(),
        "an unauthenticated upgrade must be refused"
    );
}

#[tokio::test]
async fn connection_with_an_invalid_token_is_rejected() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;

    let url = format!(
        "ws://{}/api/v1/syncplay/sessions/{}/ws?token=not-a-real-token",
        server.addr, session_id
    );
    assert!(
        tokio_tungstenite::connect_async(url).await.is_err(),
        "a bogus token must be refused"
    );
}

/// Regression for the stutter loop: the server used to advance the session
/// position purely by wall-clock, so a host that buffered fell "behind" its
/// own session and got a corrective seek every SyncCheck — and each seek
/// caused the rebuffer that produced the next drift.
#[tokio::test]
async fn host_sync_check_sets_the_clock_instead_of_being_corrected() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let host_token = token_for(&server, HOST_ID, "Host").await;

    let mut ws = connect_ws(&server, &session_id, &host_token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    send(
        &mut ws,
        serde_json::json!({"type": "Play", "data": {"position_secs": 100.0}}),
    )
    .await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    // Pretend 30s of wall-clock passed but the host only reached 20s — it
    // stalled for 10s. Under the old rule that is a 10s "drift".
    backdate_last_sync(&server, &session_id, 30_000).await;
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 20.0, "latency_ms": 20}}),
    )
    .await;

    assert!(
        next_message_of_type(&mut ws, "Seek").await.is_none(),
        "the host defines the clock and must never be seek-corrected"
    );

    let session = service::get_session(&server.app_state.watch_sessions, &session_id)
        .await
        .unwrap();
    assert!(
        (session.position_secs - 20.0).abs() < 0.1,
        "host's reported position should become the session's truth, got {}",
        session.position_secs
    );
}

/// A follower that is only slightly off must be left alone — seeking is
/// disruptive, and correcting sub-second jitter is what caused the stutter.
#[tokio::test]
async fn follower_within_tolerance_is_not_corrected() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    join_as_guest(&server, &session_id).await;

    let guest_token = token_for(&server, GUEST_ID, "Guest").await;
    let mut ws = connect_ws(&server, &session_id, &guest_token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    service::update_playback(&server.app_state.watch_sessions, &session_id, "paused", 100.0)
        .await
        .unwrap();

    // 1.2s off — real decode jitter, well under the 2s tolerance.
    send(
        &mut ws,
        serde_json::json!({"type": "SyncCheck", "data": {"position_secs": 101.2, "latency_ms": 20}}),
    )
    .await;

    assert!(
        next_message_of_type(&mut ws, "Seek").await.is_none(),
        "ordinary jitter must not trigger a disruptive corrective seek"
    );
}


/// Clock sync: the server must echo the client's send time and bracket its own
/// processing, so the client can compute an NTP-style offset without the two
/// machines' clocks agreeing beforehand.
#[tokio::test]
async fn ping_returns_the_four_timestamps_needed_for_clock_sync() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    let client_sent = 1_700_000_000_000i64;
    send(
        &mut ws,
        serde_json::json!({"type": "Ping", "data": {"client_sent_ms": client_sent}}),
    )
    .await;

    let pong = next_message_of_type(&mut ws, "Pong")
        .await
        .expect("Ping must be answered with Pong");

    assert_eq!(
        pong["data"]["client_sent_ms"].as_i64().unwrap(),
        client_sent,
        "the client's own timestamp must come back untouched, or it cannot pair the reply"
    );

    let recv = pong["data"]["server_recv_ms"].as_i64().unwrap();
    let send_at = pong["data"]["server_send_ms"].as_i64().unwrap();
    assert!(recv > 0 && send_at > 0, "server timestamps must be populated");
    assert!(
        send_at >= recv,
        "send must not precede receive — the pair brackets our processing time"
    );
}

/// A Ping is pure clock sync: it must not disturb playback state.
#[tokio::test]
async fn ping_does_not_touch_session_state() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;

    let mut ws = connect_ws(&server, &session_id, &token).await;
    next_message_of_type(&mut ws, "SessionUpdate").await;

    service::update_playback(&server.app_state.watch_sessions, &session_id, "paused", 42.0)
        .await
        .unwrap();

    send(
        &mut ws,
        serde_json::json!({"type": "Ping", "data": {"client_sent_ms": 1}}),
    )
    .await;
    next_message_of_type(&mut ws, "Pong").await;

    let session = service::get_session(&server.app_state.watch_sessions, &session_id)
        .await
        .unwrap();
    assert_eq!(session.status, "paused");
    assert!((session.position_secs - 42.0).abs() < 0.01);
}

/// The sync socket carries `SessionUpdate` — the whole `WatchSession`,
/// including the invite code and chat transcript — and accepts Play/Pause/Seek.
/// Being paired to the desktop is not enough; the device must have joined.
#[tokio::test]
async fn connection_from_a_non_participant_is_rejected() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    // A valid token for a paired device that never joined this session.
    let outsider_token = token_for(&server, "device-outsider", "Outsider").await;

    let url = format!(
        "ws://{}/api/v1/syncplay/sessions/{}/ws?token={}",
        server.addr, session_id, outsider_token
    );
    assert!(
        tokio_tungstenite::connect_async(url).await.is_err(),
        "a paired-but-unjoined device must not be able to subscribe"
    );
}

/// The counterpart to the test above: once the device joins, the same token
/// gets in. Guards against the membership check being too strict.
#[tokio::test]
async fn connection_succeeds_once_the_device_has_joined() {
    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let invite_code = service::get_session(&server.app_state.watch_sessions, &session_id)
        .await
        .unwrap()
        .invite_code;
    service::join_by_code(
        &server.app_state.watch_sessions,
        &invite_code,
        GUEST_ID.to_string(),
        "Guest".to_string(),
    )
    .await
    .unwrap();

    let guest_token = token_for(&server, GUEST_ID, "Guest").await;
    let mut ws = connect_ws(&server, &session_id, &guest_token).await;

    assert!(
        next_message_of_type(&mut ws, "SessionUpdate").await.is_some(),
        "a joined guest should receive the initial session state"
    );
}

#[tokio::test]
async fn the_socket_takes_the_token_from_the_authorization_header() {
    use tokio_tungstenite::tungstenite::client::IntoClientRequest;

    let server = start_server().await;
    let session_id = create_session(&server, false).await;
    let token = token_for(&server, HOST_ID, "Host").await;
    let url = format!("ws://{}/api/v1/syncplay/sessions/{}/ws", server.addr, session_id);
    let with_header = |value: String| {
        let mut request = url.clone().into_client_request().unwrap();
        request
            .headers_mut()
            .insert("authorization", value.parse().unwrap());
        tokio_tungstenite::connect_async(request)
    };

    assert!(with_header(format!("Bearer {token}")).await.is_ok());
    assert!(with_header("Bearer not-a-token".into()).await.is_err());
    assert!(tokio_tungstenite::connect_async(url.clone()).await.is_err());
}
