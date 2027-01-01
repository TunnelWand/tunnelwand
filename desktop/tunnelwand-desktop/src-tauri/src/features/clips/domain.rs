use serde::{Deserialize, Serialize};

/// Optional rectangle to crop to before encoding. All values in source pixels.
#[derive(Debug, Serialize, Deserialize, Clone, Copy)]
pub struct CropRect {
    pub x: u32,
    pub y: u32,
    pub width: u32,
    pub height: u32,
}

#[derive(Debug, Serialize, Clone)]
pub struct Clip {
    pub id: i64,
    pub video_id: i64,
    pub video_name: String,
    pub title: String,
    pub start_secs: f64,
    pub end_secs: f64,
    pub duration_secs: f64,
    pub output_path: Option<String>,
    pub status: String,
    pub created_at: String,
}
