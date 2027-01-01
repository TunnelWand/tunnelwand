use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct DownloadEntry {
    pub id: i64,
    pub url: String,
    pub file_name: String,
    pub file_size: i64,
    pub downloaded_bytes: i64,
    pub status: String,
    pub speed_bps: i64,
    pub output_path: Option<String>,
    pub error: Option<String>,
    pub created_at: String,
    pub completed_at: Option<String>,
}
