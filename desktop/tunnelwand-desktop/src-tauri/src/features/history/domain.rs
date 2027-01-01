use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct HistoryEntry {
    pub id: i64,
    pub video_id: i64,
    pub video_name: String,
    pub video_path: String,
    pub progress_secs: f64,
    pub duration_secs: Option<f64>,
    pub thumbnail_path: Option<String>,
    pub watched_at: String,
}
