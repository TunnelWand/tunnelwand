use super::domain::{now_ms, SessionMessage, SessionParticipant, WatchSession};
use rand::Rng;
use std::path::Path;
use tokio::sync::RwLock;

/// Status of a room that exists but has no video selected. A session is a room
/// with people in it; it must be able to sit between videos without ending.
pub const IDLE_STATUS: &str = "idle";

// Sessions live in memory, so everything a paired device can grow is capped.
pub const MAX_SESSIONS: usize = 50;
pub const MAX_SESSIONS_PER_HOST: usize = 5;
pub const MAX_SESSION_NAME_CHARS: usize = 80;
pub const MAX_SESSION_MESSAGES: usize = 200;
/// A session with no playback change for this long is dropped.
const SESSION_IDLE_EXPIRY_MS: i64 = 12 * 60 * 60 * 1000;

pub async fn list_sessions(store: &RwLock<Vec<WatchSession>>) -> Vec<WatchSession> {
    store.read().await.clone()
}

pub async fn get_session(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
) -> Result<WatchSession, String> {
    store
        .read()
        .await
        .iter()
        .find(|session| session.id == session_id)
        .cloned()
        .ok_or_else(|| "Session not found".to_string())
}

pub async fn create_session(
    store: &RwLock<Vec<WatchSession>>,
    name: String,
    video_path: Option<String>,
    video_name: Option<String>,
    duration_secs: f64,
    thumbnail_path: Option<String>,
    host_device_id: String,
    host_name: String,
    host_only_control: bool,
    max_participants: Option<usize>,
) -> Result<WatchSession, String> {
    if max_participants.is_some_and(|cap| cap == 0) {
        return Err("A session must allow at least one participant".to_string());
    }
    let id = generate_hex_id(16);
    // A room may be created empty and pointed at a video later, so the video
    // is resolved to `None` rather than defaulted to a placeholder path.
    let video_path = video_path.filter(|value| !value.trim().is_empty());
    let video_name = video_path.as_ref().map(|path| {
        video_name
            .filter(|value| !value.trim().is_empty())
            .unwrap_or_else(|| {
                Path::new(path)
                    .file_name()
                    .and_then(|s| s.to_str())
                    .unwrap_or("unknown")
                    .to_string()
            })
    });
    // Everything that describes the video is meaningless without one, so an
    // idle room carries no duration or thumbnail either.
    let has_video = video_path.is_some();
    let status = if has_video { "live" } else { IDLE_STATUS };
    let duration_secs = if has_video { duration_secs.max(0.0) } else { 0.0 };
    let thumbnail_path = if has_video { thumbnail_path } else { None };

    let mut sessions = store.write().await;
    let now = now_ms();
    sessions.retain(|s| s.status != "ended" && now - s.last_sync_ms < SESSION_IDLE_EXPIRY_MS);
    let hosted = sessions
        .iter()
        .filter(|s| s.is_host(&host_device_id))
        .count();
    if hosted >= MAX_SESSIONS_PER_HOST || sessions.len() >= MAX_SESSIONS {
        return Err("Too many open sessions. Leave one first.".to_string());
    }
    let name: String = name.chars().take(MAX_SESSION_NAME_CHARS).collect();
    let invite_code = generate_unique_invite_code(&sessions);

    let session = WatchSession {
        id,
        name,
        invite_code,
        host_name: host_name.clone(),
        video_path,
        video_name,
        thumbnail_path,
        status: status.to_string(),
        position_secs: 0.0,
        duration_secs,
        last_sync_ms: now_ms(),
        host_only_control,
        max_participants,
        participants: vec![SessionParticipant {
            device_id: host_device_id,
            device_name: host_name,
            is_host: true,
        }],
        messages: Vec::new(),
        created_at: chrono::Utc::now().to_rfc3339(),
    };

    let result = session.clone();
    sessions.push(session);
    Ok(result)
}

pub async fn join_by_code(
    store: &RwLock<Vec<WatchSession>>,
    code: &str,
    device_id: String,
    device_name: String,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        // Joinable unless it has actually ended. Do NOT gate on `== "live"`:
        // once playback starts the status becomes playing/paused/buffering,
        // and a started session must still accept joiners.
        .find(|s| s.invite_code == code && s.status != "ended")
        .ok_or_else(|| "Session not found or not live".to_string())?;

    if session
        .participants
        .iter()
        .any(|p| p.device_id == device_id)
    {
        // Rejoining is always allowed — a device that dropped and came back is
        // not a new head, so it must not be blocked by a full room.
        return Ok(session.clone());
    }

    if session.is_full() {
        return Err("This session is full".to_string());
    }

    session.participants.push(SessionParticipant {
        device_id,
        device_name,
        is_host: false,
    });

    Ok(session.clone())
}

pub async fn leave_session(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    device_id: &str,
) -> Result<(), String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;

    session.participants.retain(|p| p.device_id != device_id);
    // A host who leaves hands the room to whoever has been in it longest.
    if !session.participants.iter().any(|p| p.is_host) {
        if let Some(next) = session.participants.first_mut() {
            next.is_host = true;
            session.host_name = next.device_name.clone();
        }
    }

    if session.participants.is_empty() {
        sessions.retain(|s| s.id != session_id);
    }

    Ok(())
}

pub async fn end_session(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
) -> Result<(), String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;

    session.status = "ended".to_string();
    Ok(())
}

/// Update playback state (play/pause/seek) for a session.
pub async fn update_playback(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    status: &str,
    position_secs: f64,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;
    if session.status == "ended" {
        return Err("This session has ended".to_string());
    }

    // An idle room has nothing to play, and letting its status become
    // `playing` would start `effective_position_secs` advancing a playhead
    // that no client can follow.
    if !session.has_video() {
        return Err("Pick a video before starting playback".to_string());
    }

    session.status = status.to_string();
    session.position_secs = position_secs.max(0.0);
    session.last_sync_ms = now_ms();
    Ok(session.clone())
}

/// Point a session at a different video and reset playback to its start.
/// The status goes back to `live`, not `paused`: nobody has played this video
/// yet, so clients start from their saved progress instead of adopting 0.
/// Host-only sessions enforce that check at the handler layer.
pub async fn update_video(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    video_path: String,
    video_name: String,
    duration_secs: f64,
    thumbnail_path: Option<String>,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;
    if session.status == "ended" {
        return Err("This session has ended".to_string());
    }

    session.video_path = Some(video_path);
    session.video_name = Some(video_name);
    session.duration_secs = duration_secs.max(0.0);
    session.thumbnail_path = thumbnail_path;
    session.position_secs = 0.0;
    session.status = "live".to_string();
    session.last_sync_ms = now_ms();
    Ok(session.clone())
}

/// Toggle host-only control on a live session. Host-only is enforced at the
/// handler layer.
pub async fn set_host_only_control(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    host_only_control: bool,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;
    if session.status == "ended" {
        return Err("This session has ended".to_string());
    }

    session.host_only_control = host_only_control;
    Ok(session.clone())
}

/// Handle a participant reporting that they are buffering.
/// Pauses the session for all participants until everyone is ready.
pub async fn handle_buffering(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;
    if session.status == "ended" {
        return Err("This session has ended".to_string());
    }

    if session.status == "playing" || session.status == "live" {
        // Freeze the clock at where playback actually reached.
        session.position_secs = session.effective_position_secs();
        session.status = "buffering".to_string();
        session.last_sync_ms = now_ms();
    }
    Ok(session.clone())
}

/// Handle a participant reporting they are ready after buffering.
/// Resumes playback if the session was paused for buffering.
pub async fn handle_ready(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
) -> Result<WatchSession, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        .find(|s| s.id == session_id)
        .ok_or_else(|| "Session not found".to_string())?;
    if session.status == "ended" {
        return Err("This session has ended".to_string());
    }

    if session.status == "buffering" {
        // Restart the clock from where we froze it.
        session.status = "playing".to_string();
        session.last_sync_ms = now_ms();
    }
    Ok(session.clone())
}

/// Session chat is private to the room. `device_id` must already be a
/// participant — mirrors the check `send_message` makes on the write side,
/// which otherwise left the transcript readable by any paired device.
pub async fn list_messages(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    device_id: &str,
) -> Result<Vec<SessionMessage>, String> {
    let session = store
        .read()
        .await
        .iter()
        .find(|s| s.id == session_id)
        .cloned()
        .ok_or_else(|| "Session not found".to_string())?;
    if !session.is_participant(device_id) {
        return Err("Join the session before reading messages".to_string());
    }
    Ok(session.messages)
}

pub async fn send_message(
    store: &RwLock<Vec<WatchSession>>,
    session_id: &str,
    device_id: String,
    device_name: String,
    text: String,
) -> Result<SessionMessage, String> {
    let mut sessions = store.write().await;
    let session = sessions
        .iter_mut()
        // Same rule as join: chat stays open while the session is playing or
        // paused, and only closes once it has ended.
        .find(|s| s.id == session_id && s.status != "ended")
        .ok_or_else(|| "Session not found or not live".to_string())?;

    if !session
        .participants
        .iter()
        .any(|participant| participant.device_id == device_id)
    {
        return Err("Join the session before sending messages".to_string());
    }

    let message = SessionMessage {
        id: generate_hex_id(16),
        device_id,
        device_name,
        text,
        created_at: chrono::Utc::now().to_rfc3339(),
    };
    session.messages.push(message.clone());
    let excess = session.messages.len().saturating_sub(MAX_SESSION_MESSAGES);
    session.messages.drain(..excess);
    Ok(message)
}

fn generate_hex_id(len: usize) -> String {
    let mut rng = rand::thread_rng();
    (0..len)
        .map(|_| format!("{:x}", rng.gen::<u8>() % 16))
        .collect()
}

/// Number of digits in a session invite code.
///
/// Digits only, and short, because it is read aloud and typed on a phone —
/// the previous 9-character alphanumeric code was not. The resulting keyspace
/// (10^6) is small enough to matter, so guessing is bounded on the other side:
/// joins are rate-limited per device (see `JOIN_RATE_LIMIT_PER_MINUTE` in
/// `handlers.rs`), codes live only as long as the session, and a full room
/// stops accepting joiners at all.
const INVITE_CODE_DIGITS: usize = 6;

fn generate_invite_code() -> String {
    let mut rng = rand::thread_rng();
    (0..INVITE_CODE_DIGITS)
        .map(|_| char::from(b'0' + rng.gen_range(0..10u8)))
        .collect()
}

/// A code that no live session is already using. Without this, a collision
/// would silently route a joiner into the wrong room, since `join_by_code`
/// takes the first match.
fn generate_unique_invite_code(sessions: &[WatchSession]) -> String {
    loop {
        let candidate = generate_invite_code();
        let taken = sessions
            .iter()
            .any(|s| s.status != "ended" && s.invite_code == candidate);
        if !taken {
            return candidate;
        }
    }
}
