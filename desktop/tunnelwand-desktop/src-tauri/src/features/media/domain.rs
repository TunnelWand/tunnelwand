use serde::Serialize;

/// A file system entry (file or directory)
#[derive(Debug, Serialize, Clone)]
pub struct FileEntry {
    pub name: String,
    pub path: String,
    pub is_dir: bool,
    pub size: u64,
    pub mime_type: Option<String>,
    pub modified: Option<String>,
}

/// A subfolder inside a library folder with aggregated stats
#[derive(Debug, Serialize, Clone)]
pub struct LibrarySubfolder {
    pub name: String,
    pub path: String,
    pub file_count: usize,
    pub total_size: i64,
}

/// Drive/partition info (mounted or unmounted)
#[derive(Debug, Serialize, Clone)]
pub struct DriveInfo {
    pub name: String,
    pub device: String,
    pub mount_point: Option<String>,
    pub total_space: u64,
    pub available_space: u64,
    pub is_removable: bool,
    pub is_mounted: bool,
    pub fs_type: String,
}

/// A file entry enriched with which library folder it belongs to
#[derive(Debug, Serialize, Clone)]
pub struct LibraryEntry {
    pub library_folder: String,
    pub name: String,
    pub path: String,
    pub is_dir: bool,
    pub size: u64,
    pub mime_type: Option<String>,
    pub modified: Option<String>,
}

/// Paginated library response
#[derive(Debug, Serialize, Clone)]
pub struct PaginatedLibrary {
    pub items: Vec<LibraryEntry>,
    pub total: usize,
    pub page: usize,
    pub page_size: usize,
    pub total_pages: usize,
}

/// An indexed media file stored in the database
#[derive(Debug, Serialize, Clone)]
pub struct IndexedMedia {
    pub id: i64,
    pub path: String,
    pub name: String,
    pub library_folder: Option<String>,
    pub size: i64,
    pub mime_type: Option<String>,
    pub media_type: Option<String>,
    pub thumbnail_path: Option<String>,
    pub modified_at: Option<String>,
    pub indexed_at: Option<String>,
}

/// A row from the shared `videos` table, returned by `GET /api/v1/videos`
/// for the Android Library tab's indexed-library view (thumbnail + duration,
/// as opposed to the raw filesystem listing `GET /api/v1/browse` returns).
/// Deliberately a separate type from `IndexedMedia` (the desktop Tauri UI's
/// own Library-page contract): this HTTP surface can evolve independently
/// without touching the SvelteKit frontend's `IndexedMedia` TS type.
///
/// `id` is the video's absolute file path, matching the `:id` convention
/// already used by `GET /api/v1/videos/:id` and `GET /api/v1/thumbnail?path=`
/// elsewhere in this API — not the numeric `videos.id` primary key.
#[derive(Debug, Serialize, Clone)]
pub struct VideoLibraryEntry {
    pub id: String,
    pub path: String,
    pub name: String,
    pub size: i64,
    pub mime_type: Option<String>,
    pub media_type: Option<String>,
    pub duration_secs: Option<f64>,
    pub thumbnail_path: Option<String>,
    pub modified_at: Option<String>,
}

/// A most-viewed media file, ranked by distinct-device watch count
#[derive(Debug, Serialize, Clone)]
pub struct MostViewedMedia {
    pub id: i64,
    pub path: String,
    pub name: String,
    pub media_type: Option<String>,
    pub thumbnail_path: Option<String>,
    pub view_count: i64,
}

/// Paginated indexed library response
#[derive(Debug, Serialize, Clone)]
pub struct PaginatedIndexedLibrary {
    pub items: Vec<IndexedMedia>,
    pub total: usize,
    pub page: usize,
    pub page_size: usize,
    pub total_pages: usize,
}

/// Result of a library scan
#[derive(Debug, Serialize, Clone)]
pub struct ScanResult {
    pub scanned: usize,
    pub added: usize,
    pub updated: usize,
    pub removed: usize,
}

/// Dashboard statistics
#[derive(Debug, Serialize, Clone)]
pub struct DashboardStats {
    pub total_videos: usize,
    pub total_audio: usize,
    pub total_images: usize,
    pub total_media: usize,
    pub total_favorites: usize,
    pub total_size_bytes: i64,
}

/// A recent watch history entry with video details
#[derive(Debug, Serialize, Clone)]
pub struct RecentHistoryEntry {
    pub video_name: String,
    pub video_path: String,
    pub progress_secs: f64,
    pub duration_secs: Option<f64>,
    pub watched_at: String,
}

/// A library folder with aggregated stats
#[derive(Debug, Serialize, Clone)]
pub struct LibraryFolder {
    pub path: String,
    pub name: String,
    pub file_count: usize,
    pub total_size: i64,
    pub accessible: bool,
}

/// Video file metadata
#[derive(Debug, Serialize, Clone)]
pub struct VideoInfo {
    pub path: String,
    pub name: String,
    pub size: u64,
    pub mime_type: String,
}

/// A subtitle/text track embedded in a video container, discovered via
/// `ffprobe -show_streams`.
#[derive(Debug, Serialize, Clone)]
pub struct VideoSubtitleTrack {
    pub index: i32,
    pub language: String,
    pub label: String,
    pub is_default: bool,
    pub is_forced: bool,
}

/// A chapter marker extracted from a video's embedded metadata via
/// `ffprobe -show_chapters` (e.g. Matroska `ChapterAtom` elements, or MP4
/// chapter tracks). Times are in milliseconds to match the Android
/// `Chapter`/`ChapterDto` models, which seek the player directly off these
/// fields.
#[derive(Debug, Serialize, Clone)]
pub struct VideoChapter {
    pub title: String,
    pub start_time: i64,
    pub end_time: i64,
    pub thumbnail_url: Option<String>,
}

/// Full video metadata returned by `GET /api/v1/videos/:id` (id = the
/// URL-encoded absolute file path, matching the `/api/v1/video/*file_path`
/// and `/api/v1/thumbnail?path=` conventions) for the Android player's Video
/// Info / Chapters / Subtitles screens. This is intentionally a separate
/// type from `VideoInfo`, which backs the desktop's own lightweight
/// `get_video_info` Tauri command and doesn't need ffprobe metadata.
#[derive(Debug, Serialize, Clone)]
pub struct VideoInfoResponse {
    pub path: String,
    pub name: String,
    pub duration: i64,
    pub resolution: String,
    pub codec: String,
    pub size: u64,
    pub subtitles: Vec<VideoSubtitleTrack>,
    pub chapters: Vec<VideoChapter>,
}
