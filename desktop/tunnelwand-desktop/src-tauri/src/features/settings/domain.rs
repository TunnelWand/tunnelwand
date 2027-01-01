use serde::{Deserialize, Serialize};

/// Application settings persisted to disk
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Settings {
    pub server_name: String,
    pub server_port: u16,
    pub video_folders: Vec<String>,
    pub auto_start_server: bool,
    #[serde(
        default = "default_access_token_expiry_hours",
        alias = "jwt_expiry_hours"
    )]
    pub access_token_expiry_hours: u32,
    pub totp_enabled: bool,
    /// Wrong PINs in a row, kept so a restart does not reset the pause.
    #[serde(default)]
    pub pin_failures: u32,
    pub dark_mode: bool,
    /// Argon2id PHC hash of the desktop login password. Legacy SHA-256 hashes are upgraded on login.
    #[serde(default)]
    pub desktop_password_hash: Option<String>,
    /// Argon2id PHC hash of the one-time recovery key. None means no recovery key was issued yet.
    #[serde(default)]
    pub desktop_recovery_key_hash: Option<String>,
    /// Display name shown above the PIN unlock screen. Optional, set when the PIN is created.
    #[serde(default)]
    pub desktop_profile_name: Option<String>,
    /// Set when settings.json exists but cannot be read. Whether a PIN was set
    /// is then unknown, so the app stays locked and the file is not replaced.
    #[serde(skip)]
    pub unreadable: bool,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            server_name: "TunnelWand Server".into(),
            server_port: 3030,
            video_folders: vec![],
            auto_start_server: true,
            access_token_expiry_hours: default_access_token_expiry_hours(),
            totp_enabled: false,
            pin_failures: 0,
            dark_mode: true,
            desktop_password_hash: None,
            desktop_recovery_key_hash: None,
            desktop_profile_name: None,
            unreadable: false,
        }
    }
}

fn default_access_token_expiry_hours() -> u32 {
    24
}

/// Port availability check result
#[derive(Debug, Serialize, Clone)]
pub struct PortCheckResult {
    pub available: bool,
    pub port: u16,
    pub message: String,
}

#[derive(Debug, Clone)]
pub struct DesktopRecoveryChallenge {
    pub id: String,
    pub code: String,
    pub expires_at: i64,
    pub approved_by_device_id: Option<String>,
    pub approved_by_device_name: Option<String>,
    pub consumed: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct DesktopRecoveryChallengeStatus {
    pub challenge_id: String,
    pub code: String,
    pub expires_at: i64,
    pub approved: bool,
    pub expired: bool,
    pub approved_by_device_name: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct PendingDesktopRecoveryChallenge {
    pub challenge_id: String,
    pub code: String,
    pub expires_at: i64,
}
