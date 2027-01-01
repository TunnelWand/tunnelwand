use super::domain::{now_ms, WatchSession};
use super::service;
use tokio::sync::RwLock;

const HOST_ID: &str = "device-host";
const GUEST_ID: &str = "device-guest";

fn session_store() -> RwLock<Vec<WatchSession>> {
    RwLock::new(Vec::new())
}

async fn create_test_session(
    store: &RwLock<Vec<WatchSession>>,
    host_only_control: bool,
) -> WatchSession {
    service::create_session(
        store,
        "Test Session".to_string(),
        Some("/videos/movie.mp4".to_string()),
        Some("movie.mp4".to_string()),
        3600.0,
        None,
        "device-host".to_string(),
        "Host Device".to_string(),
        host_only_control,
        None,
    )
    .await
    .expect("session should be created")
}

#[tokio::test]
async fn paused_session_position_does_not_advance() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    let session = service::update_playback(&store, &session.id, "paused", 42.0)
        .await
        .unwrap();

    // Backdate the clock; a paused session must ignore elapsed time.
    let mut stale = session.clone();
    stale.last_sync_ms = now_ms() - 10_000;

    assert_eq!(stale.effective_position_secs(), 42.0);
}

#[tokio::test]
async fn playing_session_position_advances_with_wall_clock() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    let session = service::update_playback(&store, &session.id, "playing", 42.0)
        .await
        .unwrap();

    // Simulate 10s of real playback since the last explicit update.
    let mut advanced = session.clone();
    advanced.last_sync_ms = now_ms() - 10_000;

    let position = advanced.effective_position_secs();
    assert!(
        (position - 52.0).abs() < 0.5,
        "expected ~52s after 10s of playback, got {position}"
    );
}

/// The regression this whole change exists for: a client that has simply been
/// playing normally must NOT look like it has drifted, or the server yanks it
/// backwards every sync check.
#[tokio::test]
async fn normally_playing_client_is_not_treated_as_drifted() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    let session = service::update_playback(&store, &session.id, "playing", 0.0)
        .await
        .unwrap();

    let mut advanced = session.clone();
    advanced.last_sync_ms = now_ms() - 30_000;

    // Client reports 30s, matching 30s of elapsed playback.
    let client_position = 30.0;
    let drift = (client_position - advanced.effective_position_secs()).abs();

    assert!(
        drift < 0.5,
        "a normally-playing client should show no drift, got {drift}s"
    );
}

#[tokio::test]
async fn genuinely_drifted_client_is_detected() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    let session = service::update_playback(&store, &session.id, "playing", 0.0)
        .await
        .unwrap();

    let mut advanced = session.clone();
    advanced.last_sync_ms = now_ms() - 30_000;

    // Client is stuck 10s behind where playback should be.
    let drift = (20.0_f64 - advanced.effective_position_secs()).abs();

    assert!(drift > 0.5, "a stalled client should register drift");
}

#[tokio::test]
async fn buffering_freezes_position_then_ready_resumes_it() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::update_playback(&store, &session.id, "playing", 10.0)
        .await
        .unwrap();

    let buffered = service::handle_buffering(&store, &session.id).await.unwrap();
    assert_eq!(buffered.status, "buffering");

    // While buffering the clock must not advance.
    let mut stale = buffered.clone();
    stale.last_sync_ms = now_ms() - 5_000;
    assert!((stale.effective_position_secs() - buffered.position_secs).abs() < 0.01);

    let resumed = service::handle_ready(&store, &session.id).await.unwrap();
    assert_eq!(resumed.status, "playing");
}

#[tokio::test]
async fn effective_position_is_capped_at_duration() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    let session = service::update_playback(&store, &session.id, "playing", 3599.0)
        .await
        .unwrap();

    let mut advanced = session.clone();
    advanced.last_sync_ms = now_ms() - 60_000;

    assert_eq!(advanced.effective_position_secs(), 3600.0);
}

#[tokio::test]
async fn host_only_control_flag_identifies_the_host() {
    let store = session_store();
    let session = create_test_session(&store, true).await;

    assert!(session.host_only_control);
    assert!(session.is_host("device-host"));
    assert!(!session.is_host("device-guest"));
}

#[tokio::test]
async fn update_video_repoints_session_and_resets_playback() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::update_playback(&store, &session.id, "playing", 120.0)
        .await
        .unwrap();

    let updated = service::update_video(
        &store,
        &session.id,
        "/videos/other.mp4".to_string(),
        "other.mp4".to_string(),
        1800.0,
        None,
    )
    .await
    .unwrap();

    assert_eq!(updated.video_path.as_deref(), Some("/videos/other.mp4"));
    assert_eq!(updated.video_name.as_deref(), Some("other.mp4"));
    assert_eq!(updated.duration_secs, 1800.0);
    // Switching videos must not leave the old playhead behind.
    assert_eq!(updated.position_secs, 0.0);
    // Not "paused": that reads as someone having paused the new video at 0.
    assert_eq!(updated.status, "live");
    assert_eq!(updated.effective_position_secs(), 0.0);
}

/// Regression: a session that has started playing must still accept joiners.
/// Both this and the chat case below were gated on `status == "live"`, which
/// was harmless only while nothing ever changed the status off "live" —
/// introducing real playback state turned them into "you can't join or chat
/// once anyone presses play". Caught on two live devices, not by the old tests.
#[tokio::test]
async fn a_playing_session_still_accepts_joiners() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::update_playback(&store, &session.id, "playing", 40.0)
        .await
        .unwrap();

    let joined = service::join_by_code(
        &store,
        &session.invite_code,
        GUEST_ID.to_string(),
        "Guest".to_string(),
    )
    .await
    .expect("a playing session must still be joinable");

    assert_eq!(joined.participants.len(), 2);
}

#[tokio::test]
async fn a_paused_session_still_accepts_joiners() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::update_playback(&store, &session.id, "paused", 12.0)
        .await
        .unwrap();

    assert!(
        service::join_by_code(
            &store,
            &session.invite_code,
            GUEST_ID.to_string(),
            "Guest".to_string(),
        )
        .await
        .is_ok(),
        "a paused session must still be joinable"
    );
}

#[tokio::test]
async fn an_ended_session_rejects_joiners() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::end_session(&store, &session.id).await.unwrap();

    assert!(
        service::join_by_code(
            &store,
            &session.invite_code,
            GUEST_ID.to_string(),
            "Guest".to_string(),
        )
        .await
        .is_err(),
        "an ended session must not be joinable"
    );
}

#[tokio::test]
async fn chat_still_works_while_playing() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::update_playback(&store, &session.id, "playing", 40.0)
        .await
        .unwrap();

    assert!(
        service::send_message(
            &store,
            &session.id,
            HOST_ID.to_string(),
            "Host".to_string(),
            "still chatting".to_string(),
        )
        .await
        .is_ok(),
        "chat must stay open while the session is playing"
    );
}

#[tokio::test]
async fn joined_participant_is_not_host() {
    let store = session_store();
    let session = create_test_session(&store, true).await;

    let joined = service::join_by_code(
        &store,
        &session.invite_code,
        "device-guest".to_string(),
        "Guest Device".to_string(),
    )
    .await
    .expect("guest should join");

    assert!(joined.is_host("device-host"));
    assert!(!joined.is_host("device-guest"));
}

/// Session chat is private to the room. `send_message` already enforced this;
/// the read side did not, leaving the transcript open to any paired device.
#[tokio::test]
async fn list_messages_refuses_a_non_participant() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::send_message(
        &store,
        &session.id,
        HOST_ID.to_string(),
        "Host".to_string(),
        "private".to_string(),
    )
    .await
    .unwrap();

    let result = service::list_messages(&store, &session.id, "device-outsider").await;

    assert_eq!(
        result.unwrap_err(),
        "Join the session before reading messages"
    );
}

#[tokio::test]
async fn list_messages_allows_a_participant() {
    let store = session_store();
    let session = create_test_session(&store, false).await;
    service::send_message(
        &store,
        &session.id,
        HOST_ID.to_string(),
        "Host".to_string(),
        "hello".to_string(),
    )
    .await
    .unwrap();

    let messages = service::list_messages(&store, &session.id, HOST_ID)
        .await
        .unwrap();

    assert_eq!(messages.len(), 1);
    assert_eq!(messages[0].text, "hello");
}

// =============================================================================
// Invite codes and the participant cap
// =============================================================================

async fn create_capped_session(
    store: &RwLock<Vec<WatchSession>>,
    max_participants: Option<usize>,
) -> WatchSession {
    service::create_session(
        store,
        "Capped".to_string(),
        Some("/videos/movie.mp4".to_string()),
        Some("movie.mp4".to_string()),
        3600.0,
        None,
        HOST_ID.to_string(),
        "Host Device".to_string(),
        false,
        max_participants,
    )
    .await
    .expect("session should be created")
}

/// The code is read aloud and typed on a phone, so it is digits only.
#[tokio::test]
async fn invite_codes_are_six_digits() {
    let store = session_store();
    let session = create_test_session(&store, false).await;

    assert_eq!(session.invite_code.len(), 6);
    assert!(
        session.invite_code.chars().all(|c| c.is_ascii_digit()),
        "invite code should be digits only, got {}",
        session.invite_code
    );
}

/// `join_by_code` takes the first match, so a duplicate code would silently
/// route a joiner into the wrong room.
#[tokio::test]
async fn concurrent_sessions_never_share_an_invite_code() {
    let store = session_store();

    let mut codes = std::collections::HashSet::new();
    for host in 0..service::MAX_SESSIONS {
        // One host is capped, so spread the rooms across hosts.
        let session = service::create_session(
            &store,
            "Test Session".to_string(),
            None,
            None,
            0.0,
            None,
            format!("host-{host}"),
            "Host".to_string(),
            false,
            None,
        )
        .await
        .expect("session should be created");
        assert!(
            codes.insert(session.invite_code.clone()),
            "duplicate invite code issued: {}",
            session.invite_code
        );
    }
}

#[tokio::test]
async fn a_full_session_refuses_new_joiners() {
    let store = session_store();
    // Cap of 2, and the host already occupies one seat.
    let session = create_capped_session(&store, Some(2)).await;

    service::join_by_code(
        &store,
        &session.invite_code,
        GUEST_ID.to_string(),
        "Guest".to_string(),
    )
    .await
    .expect("the second seat should be available");

    let result = service::join_by_code(
        &store,
        &session.invite_code,
        "device-third".to_string(),
        "Third".to_string(),
    )
    .await;

    assert_eq!(result.unwrap_err(), "This session is full");
}

/// A device that already joined is not a new head — a reconnect must not be
/// turned away by its own occupied seat.
#[tokio::test]
async fn a_full_session_still_lets_an_existing_participant_rejoin() {
    let store = session_store();
    let session = create_capped_session(&store, Some(1)).await;

    let rejoined = service::join_by_code(
        &store,
        &session.invite_code,
        HOST_ID.to_string(),
        "Host Device".to_string(),
    )
    .await
    .expect("the host should be able to rejoin its own full session");

    assert_eq!(rejoined.participants.len(), 1);
}

#[tokio::test]
async fn an_uncapped_session_is_never_full() {
    let store = session_store();
    let session = create_capped_session(&store, None).await;

    for i in 0..10 {
        service::join_by_code(
            &store,
            &session.invite_code,
            format!("device-{i}"),
            format!("Guest {i}"),
        )
        .await
        .expect("an uncapped session should keep accepting joiners");
    }
}

#[tokio::test]
async fn a_zero_participant_cap_is_rejected() {
    let store = session_store();

    let result = service::create_session(
        &store,
        "Bad".to_string(),
        Some("/videos/movie.mp4".to_string()),
        None,
        0.0,
        None,
        HOST_ID.to_string(),
        "Host".to_string(),
        false,
        Some(0),
    )
    .await;

    assert_eq!(
        result.unwrap_err(),
        "A session must allow at least one participant"
    );
}

async fn create_idle_session(store: &RwLock<Vec<WatchSession>>) -> WatchSession {
    service::create_session(
        store,
        "Empty Room".to_string(),
        None,
        None,
        0.0,
        None,
        HOST_ID.to_string(),
        "Host Device".to_string(),
        false,
        None,
    )
    .await
    .expect("idle session should be created")
}

#[tokio::test]
async fn a_session_can_be_created_without_a_video() {
    let store = session_store();

    let session = create_idle_session(&store).await;

    assert_eq!(session.status, service::IDLE_STATUS);
    assert!(!session.has_video());
    assert_eq!(session.video_path, None);
    assert_eq!(session.video_name, None);
    assert_eq!(session.duration_secs, 0.0);
}

#[tokio::test]
async fn an_empty_video_path_creates_an_idle_room_rather_than_a_blank_video() {
    let store = session_store();

    let session = service::create_session(
        &store,
        "Whitespace".to_string(),
        Some("   ".to_string()),
        Some("ignored.mp4".to_string()),
        3600.0,
        Some("/thumbs/x.jpg".to_string()),
        HOST_ID.to_string(),
        "Host".to_string(),
        false,
        None,
    )
    .await
    .unwrap();

    assert!(!session.has_video());
    assert_eq!(session.video_name, None);
    // Duration and thumbnail describe a video that is not there.
    assert_eq!(session.duration_secs, 0.0);
    assert_eq!(session.thumbnail_path, None);
}

#[tokio::test]
async fn an_idle_room_still_accepts_joiners() {
    let store = session_store();
    let session = create_idle_session(&store).await;

    let joined = service::join_by_code(
        &store,
        &session.invite_code,
        GUEST_ID.to_string(),
        "Guest".to_string(),
    )
    .await
    .expect("an idle room is a room, and must be joinable");

    assert_eq!(joined.participants.len(), 2);
}

#[tokio::test]
async fn an_idle_room_cannot_start_playing() {
    let store = session_store();
    let session = create_idle_session(&store).await;

    let result = service::update_playback(&store, &session.id, "playing", 0.0).await;

    assert_eq!(result.unwrap_err(), "Pick a video before starting playback");
}

#[tokio::test]
async fn picking_a_video_moves_an_idle_room_out_of_idle() {
    let store = session_store();
    let session = create_idle_session(&store).await;

    let updated = service::update_video(
        &store,
        &session.id,
        "/videos/first.mp4".to_string(),
        "first.mp4".to_string(),
        1200.0,
        None,
    )
    .await
    .unwrap();

    assert!(updated.has_video());
    assert_eq!(updated.status, "live");
    assert_eq!(updated.duration_secs, 1200.0);
    // Same room, same code — the invite a guest already has must keep working.
    assert_eq!(updated.id, session.id);
    assert_eq!(updated.invite_code, session.invite_code);

    service::update_playback(&store, &session.id, "playing", 0.0)
        .await
        .expect("playback is allowed once a video is picked");
}

#[tokio::test]
async fn an_idle_room_reports_no_moving_playhead() {
    let store = session_store();
    let mut session = create_idle_session(&store).await;

    // Even if something forced the clock backwards, idle has no playhead.
    session.last_sync_ms = now_ms() - 5_000;

    assert_eq!(session.effective_position_secs(), 0.0);
}

#[tokio::test]
async fn a_leaving_host_hands_the_room_to_the_next_participant() {
    let store = session_store();
    let session = create_test_session(&store, true).await;
    for (id, name) in [(GUEST_ID, "Guest"), ("third", "Third")] {
        service::join_by_code(&store, &session.invite_code, id.to_string(), name.to_string())
            .await
            .unwrap();
    }
    let host = session.participants[0].device_id.clone();

    service::leave_session(&store, &session.id, &host).await.unwrap();

    let after = service::get_session(&store, &session.id).await.unwrap();
    assert!(after.is_host(GUEST_ID));
    assert!(!after.is_host("third"));
    assert_eq!(after.host_name, "Guest");

    service::leave_session(&store, &session.id, GUEST_ID).await.unwrap();
    assert!(service::get_session(&store, &session.id).await.unwrap().is_host("third"));

    service::leave_session(&store, &session.id, "third").await.unwrap();
    assert!(service::get_session(&store, &session.id).await.is_err());
}
