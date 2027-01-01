use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct Notification {
    pub id: String,
    pub icon_type: String,
    pub title: String,
    pub body: String,
    pub read: bool,
    pub created_at: String,
    /// `read` and clearing on the computer apply to everyone. A phone's apply
    /// to that phone only.
    #[serde(skip)]
    pub read_by: std::collections::HashSet<String>,
    #[serde(skip)]
    pub hidden_from: std::collections::HashSet<String>,
}
