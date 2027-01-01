use serde::Serialize;

/// A paired device entity
#[derive(Debug, Serialize, Clone)]
pub struct PairedDevice {
    pub id: i64,
    pub device_id: String,
    pub device_name: String,
    pub ip_address: Option<String>,
    pub manufacturer: Option<String>,
    pub model: Option<String>,
    pub android_version: Option<String>,
    pub sdk_int: Option<i64>,
    pub paired_at: String,
    pub last_seen_at: String,
    pub is_revoked: bool,
    /// May approve a forgotten-PIN reset. Set only from the desktop.
    pub can_recover: bool,
}
