use serde::Serialize;

#[derive(Debug, Serialize, Clone)]
pub struct Playlist {
    pub id: i64,
    pub name: String,
    pub description: Option<String>,
    pub video_count: i64,
    pub total_duration_secs: f64,
    pub created_at: String,
    pub updated_at: String,
}

#[derive(Debug, Serialize, Clone)]
pub struct PlaylistItem {
    pub id: i64,
    pub video_id: i64,
    pub position: i32,
    pub video_name: String,
    pub video_path: String,
    pub duration_secs: Option<f64>,
    pub thumbnail_path: Option<String>,
}
