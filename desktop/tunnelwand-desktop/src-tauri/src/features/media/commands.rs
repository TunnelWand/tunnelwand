use crate::features::media::domain::{
    DashboardStats, DriveInfo, FileEntry, LibraryEntry, LibraryFolder, LibrarySubfolder,
    MostViewedMedia, PaginatedIndexedLibrary, PaginatedLibrary, RecentHistoryEntry, ScanResult,
    VideoInfo,
};
use crate::features::media::service;
use crate::state::AppState;
use std::sync::Arc;

const LOCAL_DEVICE_ID: &str = "";

#[tauri::command]
pub async fn list_folder_contents(folder_path: String) -> Result<Vec<FileEntry>, String> {
    service::list_folder_contents(&folder_path)
}

#[tauri::command]
pub async fn get_video_info(video_path: String) -> Result<VideoInfo, String> {
    service::get_video_info(&video_path)
}

#[tauri::command]
pub async fn list_drives(state: tauri::State<'_, Arc<AppState>>) -> Result<Vec<DriveInfo>, String> {
    state.platform.list_drives()
}

#[tauri::command]
pub async fn mount_drive(
    state: tauri::State<'_, Arc<AppState>>,
    device: String,
) -> Result<String, String> {
    state.platform.mount_drive(&device)
}

#[tauri::command]
pub async fn list_library_contents() -> Result<Vec<LibraryEntry>, String> {
    service::list_library_contents()
}

#[tauri::command]
pub async fn query_library(
    page: Option<usize>,
    page_size: Option<usize>,
    sort_by: Option<String>,
    filter: Option<String>,
    search: Option<String>,
) -> Result<PaginatedLibrary, String> {
    service::query_library(service::LibraryQuery {
        page,
        page_size,
        sort_by,
        filter,
        search,
        folder: None,
    })
}

#[tauri::command]
pub async fn scan_library(state: tauri::State<'_, Arc<AppState>>) -> Result<ScanResult, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    let dir = state.data_dir.read().await;
    let dir = dir.as_ref().ok_or("Data directory not set")?;
    service::scan_library(&db.pool, dir).await
}

#[tauri::command]
pub async fn get_thumbnail(
    state: tauri::State<'_, Arc<AppState>>,
    path: String,
) -> Result<String, String> {
    // Validate the path is inside the app's data directory (thumbnails subdir)
    let data_dir = state.data_dir.read().await;
    if let Some(dir) = data_dir.as_ref() {
        let thumb_dir = dir.join("thumbnails");
        let canonical = std::fs::canonicalize(&path).map_err(|e| e.to_string())?;
        let canonical_thumb = std::fs::canonicalize(&thumb_dir).unwrap_or(thumb_dir);
        if !canonical.starts_with(&canonical_thumb) {
            return Err("Access denied".into());
        }
    }

    let meta = std::fs::metadata(&path).map_err(|e| e.to_string())?;
    if meta.len() > 5 * 1024 * 1024 {
        return Err("Thumbnail too large".into());
    }
    let data = std::fs::read(&path).map_err(|e| e.to_string())?;
    let b64 = base64::Engine::encode(&base64::engine::general_purpose::STANDARD, &data);
    Ok(format!("data:image/jpeg;base64,{}", b64))
}

/// Serve a local video file via a one-shot HTTP endpoint and return the URL
#[tauri::command]
pub async fn get_local_video_url(file_path: String) -> Result<String, String> {
    use std::path::Path;
    use tokio::net::TcpListener;

    let path = Path::new(&file_path);
    if !path.exists() {
        return Err("File not found".into());
    }

    let mime = mime_guess::from_path(path)
        .first()
        .map(|m| m.to_string())
        .unwrap_or_else(|| "application/octet-stream".into());

    let file_path_owned = file_path.clone();
    let mime_owned = mime.clone();

    // Bind to a random port on localhost
    let listener = TcpListener::bind("127.0.0.1:0")
        .await
        .map_err(|e| e.to_string())?;
    let port = listener.local_addr().map_err(|e| e.to_string())?.port();
    // Other local users and web pages can reach loopback, so the URL is a secret
    // and no other origin may read the response.
    let route = format!("/video/{}", uuid::Uuid::new_v4().simple());
    let url = format!("http://127.0.0.1:{}{}", port, route);

    // Spawn a background task to serve the file
    tokio::spawn(async move {
        use axum::{http::HeaderMap, routing::get, Router};
        use std::path::PathBuf;

        let app = Router::new().route(
            &route,
            get(move |headers: HeaderMap| {
                let fp = file_path_owned.clone();
                let mt = mime_owned.clone();
                async move {
                    crate::shared::media_stream::stream_file_response(
                        &PathBuf::from(fp),
                        &mt,
                        &headers,
                        false,
                    )
                    .await
                }
            }),
        );

        // Serve until the connection is done (auto-cleanup after 5 minutes)
        let server = axum::serve(listener, app);
        let _ = tokio::time::timeout(std::time::Duration::from_secs(300), server).await;
    });

    Ok(url)
}

/// Cross-platform media players (available on Linux, macOS, and Windows).
const CROSS_PLATFORM_PLAYERS: &[(&str, &str)] = &[("vlc", "VLC Media Player"), ("mpv", "mpv")];

/// The system handler runs programs and shortcuts, so only types that open in
/// a viewer are handed to it.
pub(crate) fn opens_as_media(path: &str) -> bool {
    const DOCUMENTS: [&str; 11] = [
        "pdf", "txt", "md", "csv", "srt", "epub", "docx", "xlsx", "pptx", "odt", "ods",
    ];
    let extension = std::path::Path::new(path)
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let mime = mime_guess::from_path(path).first();
    DOCUMENTS.contains(&extension.as_str())
        || mime.is_some_and(|m| {
            // SVG can carry script.
            matches!(m.type_().as_str(), "video" | "audio" | "image") && m.subtype() != "svg"
        })
}

/// Open a file with a specific application or the system default.
/// The player must be in the platform whitelist to prevent arbitrary command execution.
#[tauri::command]
pub async fn open_with_player(
    state: tauri::State<'_, Arc<AppState>>,
    file_path: String,
    player: Option<String>,
) -> Result<(), String> {
    if !std::path::Path::new(&file_path).exists() {
        return Err("File not found".into());
    }

    let platform = &state.platform;
    let default_token = platform.system_default_token();
    let app = player.unwrap_or_else(|| default_token.to_string());

    // Build whitelist: system default + cross-platform + platform-specific
    let mut allowed: Vec<&str> = vec![default_token];
    allowed.extend(CROSS_PLATFORM_PLAYERS.iter().map(|(b, _)| *b));
    allowed.extend(
        platform
            .platform_player_candidates()
            .iter()
            .map(|(b, _)| *b),
    );

    if !allowed.contains(&app.as_str()) {
        return Err(format!("Player '{}' is not allowed", app));
    }

    if app == default_token {
        if !opens_as_media(&file_path) {
            return Err("Only media and documents can be opened from TunnelWand".into());
        }
        platform.open_file_default(&file_path)
    } else {
        platform.open_file_with_app(&app, &file_path)
    }
}

/// Detect installed video players on the system.
#[tauri::command]
pub async fn list_video_players(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<(String, String)>, String> {
    let platform = &state.platform;

    // System default is always available
    let mut found = vec![(
        platform.system_default_token().to_string(),
        "System Default".to_string(),
    )];

    for (bin, label) in CROSS_PLATFORM_PLAYERS
        .iter()
        .chain(platform.platform_player_candidates().iter())
    {
        if platform.is_app_installed(bin) {
            found.push((bin.to_string(), label.to_string()));
        }
    }

    Ok(found)
}

#[tauri::command]
pub async fn get_library_folders(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<LibraryFolder>, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::get_library_folders(&db.pool).await
}

#[tauri::command]
pub async fn get_subfolders(
    state: tauri::State<'_, Arc<AppState>>,
    parent_path: String,
) -> Result<Vec<LibrarySubfolder>, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::get_subfolders(&db.pool, &parent_path).await
}

#[tauri::command]
pub async fn get_dashboard_stats(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<DashboardStats, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::get_dashboard_stats(&db.pool, LOCAL_DEVICE_ID).await
}

#[tauri::command]
pub async fn get_recent_history(
    state: tauri::State<'_, Arc<AppState>>,
    limit: Option<usize>,
) -> Result<Vec<RecentHistoryEntry>, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::get_recent_history(&db.pool, LOCAL_DEVICE_ID, limit.unwrap_or(5)).await
}

#[tauri::command]
pub async fn query_indexed_library(
    state: tauri::State<'_, Arc<AppState>>,
    page: Option<usize>,
    page_size: Option<usize>,
    sort_by: Option<String>,
    filter: Option<String>,
    search: Option<String>,
    folder: Option<String>,
) -> Result<PaginatedIndexedLibrary, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::query_indexed_library(
        &db.pool,
        service::LibraryQuery {
            page,
            page_size,
            sort_by,
            filter,
            search,
            folder,
        },
    )
    .await
}

#[tauri::command]
pub async fn get_most_viewed_videos(
    state: tauri::State<'_, Arc<AppState>>,
    limit: Option<usize>,
) -> Result<Vec<MostViewedMedia>, String> {
    let db = state.database.read().await;
    let db = db.as_ref().ok_or("Database not initialized")?;
    service::get_most_viewed(&db.pool, limit.unwrap_or(10)).await
}
