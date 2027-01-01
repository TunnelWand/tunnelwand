use serde::{Deserialize, Serialize};

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct WatchSession {
    pub id: String,
    pub name: String,
    pub invite_code: String,
    pub host_name: String,
    /// `None` while the room is idle — a session is a room with people in it,
    /// and the video is only what is playing in that room right now. A room
    /// outlives whatever it was last pointed at.
    pub video_path: Option<String>,
    pub video_name: Option<String>,
    pub thumbnail_path: Option<String>,
    pub status: String,
    pub position_secs: f64,
    pub duration_secs: f64,
    /// Epoch millis when `position_secs` was last set. While `status` is
    /// `playing` the true position is `position_secs + (now - last_sync_ms)`,
    /// so the server has a moving clock instead of a frozen number.
    pub last_sync_ms: i64,
    /// When true, only the host's play/pause/seek are accepted; everyone else
    /// follows. Chosen by the host at session creation.
    pub host_only_control: bool,
    /// Hard cap on how many devices may be in the room, host included. Set by
    /// the host at creation when they already know the headcount; `None`
    /// means no cap, which is the default so nobody has to think about it.
    pub max_participants: Option<usize>,
    pub participants: Vec<SessionParticipant>,
    pub messages: Vec<SessionMessage>,
    pub created_at: String,
}

impl WatchSession {
    /// The session's position right now, advancing with wall-clock while playing.
    pub fn effective_position_secs(&self) -> f64 {
        if self.status != "playing" {
            return self.position_secs;
        }
        let elapsed_secs = (now_ms() - self.last_sync_ms).max(0) as f64 / 1000.0;
        let position = self.position_secs + elapsed_secs;
        if self.duration_secs > 0.0 {
            position.min(self.duration_secs)
        } else {
            position
        }
    }

    /// A copy whose `position_secs` is the current effective position — what
    /// clients should be told, rather than the last explicitly-set value.
    pub fn with_effective_position(&self) -> WatchSession {
        let mut session = self.clone();
        session.position_secs = self.effective_position_secs();
        session.last_sync_ms = now_ms();
        session
    }

    /// What playback-sync sockets are sent: the state without the transcript,
    /// which clients load over HTTP and which would otherwise be copied into
    /// every queued update.
    pub fn for_broadcast(&self) -> WatchSession {
        let mut session = self.with_effective_position();
        session.messages = Vec::new();
        session
    }

    /// Whether the room currently has something to play. An idle room is a
    /// valid room, so callers must ask rather than assume.
    pub fn has_video(&self) -> bool {
        self.video_path
            .as_ref()
            .is_some_and(|path| !path.trim().is_empty())
    }

    pub fn is_host(&self, device_id: &str) -> bool {
        self.participants
            .iter()
            .any(|p| p.device_id == device_id && p.is_host)
    }

    /// Whether this device has actually joined. Gates everything that is
    /// session-private (chat, invite code) — being paired to the desktop is
    /// not the same as being in the room.
    pub fn is_participant(&self, device_id: &str) -> bool {
        self.participants
            .iter()
            .any(|p| p.device_id == device_id)
    }

    /// Whether the room is at its `max_participants` cap. Uncapped sessions
    /// are never full.
    pub fn is_full(&self) -> bool {
        self.max_participants
            .is_some_and(|cap| self.participants.len() >= cap)
    }
}

pub fn now_ms() -> i64 {
    chrono::Utc::now().timestamp_millis()
}

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct SessionParticipant {
    pub device_id: String,
    pub device_name: String,
    pub is_host: bool,
}

#[derive(Debug, Serialize, Deserialize, Clone)]
pub struct SessionMessage {
    pub id: String,
    pub device_id: String,
    pub device_name: String,
    pub text: String,
    pub created_at: String,
}

/// WebSocket messages for the Watch Together playback-sync protocol.
/// Scoped to a single session — the session id comes from the WS route path,
/// not from the message itself.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(tag = "type", content = "data")]
pub enum SyncMessage {
    /// Play command, broadcast from whichever participant pressed play.
    Play { position_secs: f64 },
    /// Pause command.
    Pause { position_secs: f64 },
    /// Seek command.
    Seek { position_secs: f64 },
    /// Periodic sync check from a participant, used for drift correction.
    SyncCheck {
        position_secs: f64,
        latency_ms: u32,
    },
    /// A participant reports it is buffering; pauses the session for everyone.
    Buffering { device_id: String },
    /// A participant reports it is ready after buffering; resumes playback.
    Ready { device_id: String },
    /// Server -> client: the authoritative session state after a change.
    SessionUpdate(WatchSession),
    /// Client -> server: clock-sync probe. Carries the client's send time so
    /// the round trip can be measured without the two clocks agreeing.
    Ping { client_sent_ms: i64 },
    /// Server -> client: the four timestamps an NTP-style offset needs.
    /// `server_recv_ms`/`server_send_ms` bracket our own processing so queueing
    /// inside the server doesn't pollute the client's estimate.
    Pong {
        client_sent_ms: i64,
        server_recv_ms: i64,
        server_send_ms: i64,
    },
    /// Server -> client: something went wrong handling the last message.
    Error { message: String },
}
