use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct FavoriteEntry {
    pub id: i64,
    pub video_id: i64,
    pub video_name: String,
    pub video_path: String,
    pub size: i64,
    pub mime_type: Option<String>,
    pub thumbnail_path: Option<String>,
    pub duration_secs: Option<f64>,
    pub created_at: String,
}
