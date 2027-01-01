use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct SharedFile {
    pub id: i64,
    pub file_name: String,
    pub file_path: String,
    pub file_size: i64,
    pub mime_type: Option<String>,
    pub shared_by: Option<String>,
    pub created_at: String,
}
