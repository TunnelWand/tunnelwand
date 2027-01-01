use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct ChatMessage {
    pub id: i64,
    pub device_id: String,
    pub device_name: String,
    pub direction: String,
    pub content: String,
    pub file_name: Option<String>,
    pub file_size: Option<i64>,
    pub created_at: String,
}

#[derive(Debug, Serialize, Clone)]
pub struct ChatDevice {
    pub device_id: String,
    pub device_name: String,
    pub last_message: Option<String>,
    pub unread_count: i64,
    pub is_online: bool,
}
