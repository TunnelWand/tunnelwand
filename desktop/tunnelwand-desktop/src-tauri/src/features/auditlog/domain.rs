use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct AuditEntry {
    pub id: i64,
    pub event_type: String,
    pub action: String,
    pub severity: String,
    pub detail: Option<String>,
    pub ip_address: Option<String>,
    pub device_id: Option<String>,
    pub device_name: Option<String>,
    pub created_at: String,
}
