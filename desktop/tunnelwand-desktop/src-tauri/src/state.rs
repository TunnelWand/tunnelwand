use rand::Rng;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::sync::{broadcast, watch, RwLock};

use crate::features::auth::domain::PairingCodeStore;
use crate::features::notifications::domain::Notification;
use crate::features::platform::{NativePlatform, PlatformBridge};
use crate::features::settings::commands::PinGuard;
use crate::features::settings::domain::{DesktopRecoveryChallenge, Settings};
use crate::features::watchtogether::domain::WatchSession;
use crate::shared::database::Database;

/// Global application state
pub struct AppState {
    pub database: RwLock<Option<Database>>,
    pub data_dir: RwLock<Option<PathBuf>>,
    pub settings: RwLock<Settings>,
    pub server_running: RwLock<bool>,
    pub server_start_time: RwLock<Option<std::time::Instant>>,
    pub server_shutdown: RwLock<Option<tokio::sync::oneshot::Sender<()>>>,
    /// Bumped on every server start and stop. Upgraded WebSockets outlive the
    /// HTTP server's shutdown, so they watch this and close themselves.
    pub server_generation: watch::Sender<u64>,
    pub paseto_key: RwLock<Vec<u8>>,
    pub pairing_codes: PairingCodeStore,
    pub pin_guard: tokio::sync::Mutex<PinGuard>,
    pub notifications: RwLock<Vec<Notification>>,
    pub watch_sessions: tokio::sync::RwLock<Vec<WatchSession>>,
    /// Per-session broadcast channels for Watch Together playback-sync WebSockets.
    pub sync_channels: RwLock<HashMap<String, broadcast::Sender<String>>>,
    pub desktop_recovery_challenges: RwLock<Vec<DesktopRecoveryChallenge>>,
    /// OS-specific operations (drives, file opening, app detection).
    /// Swap out with `MockPlatform` in tests.
    pub platform: Arc<dyn PlatformBridge>,
    /// Flips to `true` once `init_database_at_path` has finished. The setup
    /// hook spawns database init as a background task rather than blocking
    /// startup on it (see lib.rs), so the frontend awaits this instead of
    /// re-running init itself over IPC. A `watch` channel (rather than a bare
    /// `Notify`) means a waiter that subscribes *after* init already
    /// finished still observes `true` immediately instead of hanging.
    pub db_ready_tx: watch::Sender<bool>,
    pub db_ready_rx: watch::Receiver<bool>,
    /// Set once from the Tauri setup hook (see lib.rs). Lets HTTP handlers
    /// (which only ever see `Arc<AppState>`, never a Tauri command context)
    /// emit frontend events the same way Tauri commands do, so e.g. a phone
    /// pairing over HTTP can still push a "devices-changed" event.
    pub app_handle: std::sync::OnceLock<tauri::AppHandle>,
}

impl AppState {
    pub fn new() -> Self {
        Self::with_platform(Arc::new(NativePlatform))
    }

    pub fn with_platform(platform: Arc<dyn PlatformBridge>) -> Self {
        let settings = Settings::load();
        let paseto_key: Vec<u8> = rand::rngs::OsRng
            .sample_iter(&rand::distributions::Standard)
            .take(32)
            .collect();
        let (db_ready_tx, db_ready_rx) = watch::channel(false);
        Self {
            database: RwLock::new(None),
            data_dir: RwLock::new(None),
            settings: RwLock::new(settings),
            server_running: RwLock::new(false),
            server_start_time: RwLock::new(None),
            server_shutdown: RwLock::new(None),
            server_generation: watch::channel(0).0,
            paseto_key: RwLock::new(paseto_key),
            pairing_codes: PairingCodeStore::new(),
            pin_guard: Default::default(),
            notifications: RwLock::new(Vec::new()),
            watch_sessions: tokio::sync::RwLock::new(Vec::new()),
            sync_channels: RwLock::new(HashMap::new()),
            desktop_recovery_challenges: RwLock::new(Vec::new()),
            platform,
            db_ready_tx,
            db_ready_rx,
            app_handle: std::sync::OnceLock::new(),
        }
    }

    /// Best-effort event emit to the frontend. A no-op before `app_handle` is
    /// set (there's a brief window during setup where nothing could be
    /// listening yet anyway) or if there are no active listeners.
    pub fn emit_event<S: serde::Serialize + Clone>(&self, event: &str, payload: S) {
        use tauri::Emitter;
        if let Some(handle) = self.app_handle.get() {
            let _ = handle.emit(event, payload);
        }
    }
}
