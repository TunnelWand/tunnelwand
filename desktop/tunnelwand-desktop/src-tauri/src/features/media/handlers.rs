use axum::{
    extract::{Path, Query, State},
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Json},
};
use serde::Deserialize;

use crate::features::auditlog::service::spawn_audit_log_with_pool;
use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::media::service;
use crate::features::server::router::ServerState;

/// ffprobe processes allowed at once, however many requests arrive.
static PROBE_SLOTS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);
/// Searches walk the whole library; this many may run at once.
static SEARCH_SLOTS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);

#[derive(Deserialize)]
pub struct BrowseQuery {
    path: Option<String>,
}

#[derive(Deserialize)]
pub struct ThumbnailQuery {
    path: String,
}

#[derive(Deserialize)]
pub struct SearchQuery {
    q: String,
}

pub(crate) fn valid_root_folders(root_folders: &[String]) -> Vec<String> {
    root_folders
        .iter()
        .filter(|root| !root.trim().is_empty())
        .filter(|root| {
            std::fs::canonicalize(root)
                .map(|path| path.is_dir())
                .unwrap_or(false)
        })
        .cloned()
        .collect()
}

/// The app's own directory holds the TLS key, database and PIN hash, so it is
/// never shared, even when a library folder contains it.
const APP_DIR_NAME: &str = "com.tunnelwand.desktop";

/// Hidden files and the app's own data are private wherever they sit.
fn is_private_component(component: std::path::Component) -> bool {
    let name = component.as_os_str().to_string_lossy();
    name.starts_with('.') || name == APP_DIR_NAME
}

/// Check if a canonicalized path is inside one of the allowed root folders
/// and is not private.
pub(crate) fn is_path_allowed(canonical: &std::path::Path, root_folders: &[String]) -> bool {
    root_folders.iter().any(|root| {
        std::fs::canonicalize(root).is_ok_and(|canon_root| {
            canonical
                .strip_prefix(&canon_root)
                .is_ok_and(|relative| !relative.components().any(is_private_component))
        })
    })
}

/// Turns a path supplied by a phone into a shared file or folder.
///
/// The path must already sit under a library folder *before* the filesystem is
/// touched: otherwise errors reveal which files exist anywhere on the desktop,
/// and on Windows a `\\host\share` path sends the owner's credentials to `host`.
pub(crate) fn resolve_in_library(
    reference: &str,
    root_folders: &[String],
) -> Result<std::path::PathBuf, LibraryPathError> {
    use std::path::{Component, Path};

    let path = Path::new(reference);
    let under_a_root = path.is_absolute()
        && !path.components().any(|c| c == Component::ParentDir)
        && root_folders.iter().any(|root| {
            path.starts_with(root)
                || std::fs::canonicalize(root).is_ok_and(|canon| path.starts_with(canon))
        });
    if !under_a_root {
        return Err(LibraryPathError::Denied);
    }
    let canonical = std::fs::canonicalize(path).map_err(|_| LibraryPathError::Missing)?;
    if !is_path_allowed(&canonical, root_folders) {
        return Err(LibraryPathError::Denied);
    }
    Ok(canonical)
}

#[derive(Debug, PartialEq)]
pub(crate) enum LibraryPathError {
    /// Outside the shared library. Says nothing about whether it exists.
    Denied,
    /// Inside the library, but not there (deleted, or drive not mounted).
    Missing,
}

/// Phones can read the audit log, so its messages never name parent folders.
fn file_name_of(path: &str) -> String {
    std::path::Path::new(path)
        .file_name()
        .map(|name| name.to_string_lossy().to_string())
        .unwrap_or_default()
}

pub async fn browse_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<BrowseQuery>,
) -> impl IntoResponse {
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);
    let requested_path = query.path.filter(|p| !p.trim().is_empty());

    if requested_path.is_none() {
        let has_configured_roots = configured_roots.iter().any(|root| !root.trim().is_empty());
        if has_configured_roots && allowed_roots.is_empty() {
            return (
                StatusCode::SERVICE_UNAVAILABLE,
                Json(serde_json::json!({
                    "error": "Desktop library folders are configured, but none are accessible. On Linux, mount the drive that contains your library folders and refresh."
                })),
            )
                .into_response();
        }

        let items: Vec<serde_json::Value> = allowed_roots
            .iter()
            .map(|root| {
                let path = std::path::Path::new(root);
                let name = path
                    .file_name()
                    .map(|name| name.to_string_lossy().to_string())
                    .unwrap_or_else(|| root.clone());
                let modified = std::fs::metadata(path)
                    .ok()
                    .and_then(|m| m.modified().ok())
                    .and_then(|modified| modified.duration_since(std::time::UNIX_EPOCH).ok())
                    .map(|duration| duration.as_millis() as u64)
                    .unwrap_or(0);

                serde_json::json!({
                    "name": name,
                    "path": root,
                    "is_dir": true,
                    "size": 0,
                    "extension": "",
                    "mime_type": "",
                    "modified": modified,
                })
            })
            .collect();
        return (
            StatusCode::OK,
            Json(serde_json::json!({ "path": "", "items": items.clone(), "entries": items })),
        )
            .into_response();
    }

    let path = requested_path.unwrap();

    let canonical = match resolve_in_library(&path, &allowed_roots) {
        Ok(canonical) => canonical,
        Err(LibraryPathError::Missing) => {
            return (
                StatusCode::SERVICE_UNAVAILABLE,
                Json(serde_json::json!({
                    "error": "This library folder is not accessible. If it is on an external drive, mount the drive on the desktop and refresh."
                })),
            )
                .into_response()
        }
        Err(LibraryPathError::Denied) => {
            // Log path traversal / access denial
            let db_guard = state.app_state.database.read().await;
            if let Some(db) = db_guard.as_ref() {
                spawn_audit_log_with_pool(
                    db.pool.clone(),
                    "path_access_denied",
                    format!("Browse access denied for: {}", file_name_of(&path)),
                    "warning",
                    None,
                    None,
                    Some(auth.0.sub.clone()),
                    Some(auth.0.device_name.clone()),
                );
            }
            return (
                StatusCode::FORBIDDEN,
                Json(serde_json::json!({ "error": "Access denied" })),
            )
                .into_response();
        }
    };

    match std::fs::read_dir(&canonical) {
        Ok(entries) => {
            let mut items: Vec<serde_json::Value> = Vec::new();
            for entry in entries.flatten() {
                let meta = entry.metadata().ok();
                let name = entry.file_name().to_string_lossy().to_string();
                if name.starts_with('.') || name == APP_DIR_NAME {
                    continue;
                }
                let is_dir = meta.as_ref().map(|m| m.is_dir()).unwrap_or(false);
                let size = meta.as_ref().map(|m| m.len()).unwrap_or(0);
                let extension = entry
                    .path()
                    .extension()
                    .map(|ext| ext.to_string_lossy().to_string())
                    .unwrap_or_default();
                let mime_type = if is_dir {
                    String::new()
                } else {
                    mime_guess::from_path(entry.path())
                        .first_or_octet_stream()
                        .to_string()
                };
                let modified = meta
                    .as_ref()
                    .and_then(|m| m.modified().ok())
                    .and_then(|modified| modified.duration_since(std::time::UNIX_EPOCH).ok())
                    .map(|duration| duration.as_millis() as u64)
                    .unwrap_or(0);

                items.push(serde_json::json!({
                    "name": name,
                    "path": entry.path().to_string_lossy(),
                    "is_dir": is_dir,
                    "size": size,
                    "extension": extension,
                    "mime_type": mime_type,
                    "modified": modified,
                }));
            }
            (
                StatusCode::OK,
                Json(serde_json::json!({ "path": path, "items": items.clone(), "entries": items })),
            )
                .into_response()
        }
        Err(e) => (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({ "error": e.to_string() })),
        )
            .into_response(),
    }
}

/// `GET /api/v1/videos`
///
/// Lists the shared `videos` table — the same indexed media library the
/// desktop's own Library page reads via the Tauri-only `query_indexed_library`
/// command — so the Android Library tab can show thumbnails, media type and
/// duration instead of the bare names `/api/v1/browse` returns. See
/// `service::list_all_videos` for how rows land in that table.
pub async fn videos_list_handler(
    State(state): State<ServerState>,
    _auth: AuthenticatedDevice,
) -> impl IntoResponse {
    let pool = match crate::features::server::media_lookup::database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);

    match service::list_all_videos(&pool, &allowed_roots).await {
        Ok(videos) => (StatusCode::OK, Json(serde_json::json!({ "videos": videos }))).into_response(),
        Err(e) => crate::features::server::media_lookup::json_error(
            StatusCode::INTERNAL_SERVER_ERROR,
            e,
        ),
    }
}

/// Maximum number of matches returned by `/api/v1/videos/search`. Keeps a
/// query against a huge library bounded instead of walking the whole tree
/// and building an unbounded response.
const SEARCH_MAX_RESULTS: usize = 200;

/// `GET /api/v1/videos/search?q=<term>`
///
/// Recursively searches every configured (and currently accessible) library
/// root folder for files whose name contains `q` (case-insensitive substring
/// match). Mirrors `browse_handler`'s auth + accessible-roots handling, but
/// unlike browse there is no user-supplied path to canonicalize/validate —
/// the walk only ever descends from server-configured root folders, so there
/// is no path-traversal surface here.
pub async fn search_handler(
    State(state): State<ServerState>,
    _auth: AuthenticatedDevice,
    Query(query): Query<SearchQuery>,
) -> impl IntoResponse {
    let term = query.q.trim();
    if term.is_empty() {
        return (StatusCode::OK, Json(serde_json::json!({ "videos": [] }))).into_response();
    }
    let term_lower = term.to_lowercase();

    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);

    let Ok(_permit) = SEARCH_SLOTS.acquire().await else {
        return StatusCode::SERVICE_UNAVAILABLE.into_response();
    };
    let matches = tokio::task::spawn_blocking(move || {
        let mut matches: Vec<serde_json::Value> = Vec::new();
        for root in &allowed_roots {
            if matches.len() >= SEARCH_MAX_RESULTS {
                break;
            }
            if let Ok(canonical_root) = std::fs::canonicalize(root) {
                search_dir_for_matches(&canonical_root, &term_lower, &mut matches);
            }
        }
        matches
    })
    .await
    .unwrap_or_default();

    (
        StatusCode::OK,
        Json(serde_json::json!({ "videos": matches })),
    )
        .into_response()
}

/// Recursively walk `dir`, appending a `VideoDto`-shaped JSON object for each
/// file whose name contains `term_lower` (case-insensitive). Hidden entries
/// (dotfiles) are skipped, matching `browse`/`walk_dir`'s existing convention.
fn search_dir_for_matches(
    dir: &std::path::Path,
    term_lower: &str,
    out: &mut Vec<serde_json::Value>,
) {
    if out.len() >= SEARCH_MAX_RESULTS {
        return;
    }
    let Ok(entries) = std::fs::read_dir(dir) else {
        return;
    };
    for entry in entries.flatten() {
        if out.len() >= SEARCH_MAX_RESULTS {
            return;
        }
        let name = entry.file_name().to_string_lossy().to_string();
        if name.starts_with('.') || name == APP_DIR_NAME {
            continue;
        }
        let path = entry.path();
        let Ok(meta) = entry.metadata() else {
            continue;
        };
        if meta.is_dir() {
            search_dir_for_matches(&path, term_lower, out);
            continue;
        }
        if !name.to_lowercase().contains(term_lower) {
            continue;
        }
        let extension = path
            .extension()
            .map(|ext| ext.to_string_lossy().to_string())
            .unwrap_or_default();
        let mime_type = mime_guess::from_path(&path)
            .first_or_octet_stream()
            .to_string();
        let modified = meta
            .modified()
            .ok()
            .and_then(|m| m.duration_since(std::time::UNIX_EPOCH).ok())
            .map(|d| d.as_millis() as u64)
            .unwrap_or(0);
        let path_str = path.to_string_lossy().to_string();

        out.push(serde_json::json!({
            "id": path_str,
            "path": path_str,
            "name": name,
            "duration": 0,
            "resolution": "",
            "codec": "",
            "size": meta.len(),
            "is_dir": false,
            "extension": extension,
            "mime_type": mime_type,
            "modified": modified,
        }));
    }
}

pub async fn video_stream_handler(
    auth: AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(file_path): Path<String>,
    headers: HeaderMap,
) -> axum::response::Response {
    let Some(slot) = state.stream_slots.take(auth.0.sub.clone()) else {
        return StatusCode::TOO_MANY_REQUESTS.into_response();
    };
    let response = video_stream_response(auth, State(state.clone()), Path(file_path), headers).await.into_response();
    crate::shared::limits::hold_until_sent(response, slot)
}

async fn video_stream_response(
    auth: AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(file_path): Path<String>,
    headers: HeaderMap,
) -> impl IntoResponse {
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);
    let canonical = match resolve_in_library(&file_path, &allowed_roots) {
        Ok(canonical) => canonical,
        Err(LibraryPathError::Missing) => {
            return (StatusCode::NOT_FOUND, "File not found").into_response()
        }
        Err(LibraryPathError::Denied) => {
            let db_guard = state.app_state.database.read().await;
            if let Some(db) = db_guard.as_ref() {
                let file_name = std::path::Path::new(&file_path)
                    .file_name()
                    .map(|n| n.to_string_lossy().to_string())
                    .unwrap_or_else(|| file_path.clone());
                spawn_audit_log_with_pool(
                    db.pool.clone(),
                    "path_access_denied",
                    format!("Stream access denied for file: {}", file_name),
                    "error",
                    None,
                    None,
                    Some(auth.0.sub.clone()),
                    Some(auth.0.device_name.clone()),
                );
            }
            return (StatusCode::FORBIDDEN, "Access denied").into_response();
        }
    };

    let mime = mime_guess::from_path(&canonical)
        .first_or_octet_stream()
        .to_string();

    // Log the stream event (fire and forget)
    let starts_playback = headers
        .get(axum::http::header::RANGE)
        .and_then(|v| v.to_str().ok())
        .is_none_or(|range| range.starts_with("bytes=0-"));
    let db_guard = state.app_state.database.read().await;
    if let Some(db) = db_guard.as_ref().filter(|_| starts_playback) {
        let file_name = canonical
            .file_name()
            .map(|n| n.to_string_lossy().to_string())
            .unwrap_or_else(|| file_path.clone());
        let size_kb = std::fs::metadata(&canonical)
            .map(|m| m.len() / 1024)
            .unwrap_or(0);
        spawn_audit_log_with_pool(
            db.pool.clone(),
            "file_streamed",
            format!("'{}' streamed to '{}'", file_name, auth.0.device_name),
            "info",
            Some(format!("{} KB · {}", size_kb, mime)),
            None,
            Some(auth.0.sub.clone()),
            Some(auth.0.device_name.clone()),
        );
    }

    crate::shared::media_stream::stream_file_response(&canonical, &mime, &headers, false).await
}

/// `GET /api/v1/videos/:id` — video metadata (duration, resolution, codec,
/// subtitle tracks, chapter markers) for the Android player's Video Info /
/// Subtitles / Chapters screens.
///
/// `id` is the URL-encoded absolute file path (matching the
/// `/api/v1/video/*file_path` streaming route and `/api/v1/thumbnail?path=`
/// convention elsewhere in this file), not a database row id — axum
/// percent-decodes the `:id` segment back into the real path for us.
pub async fn video_info_handler(
    auth: AuthenticatedDevice,
    State(state): State<ServerState>,
    Path(file_path): Path<String>,
) -> impl IntoResponse {
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);
    let canonical = match resolve_in_library(&file_path, &allowed_roots) {
        Ok(canonical) => canonical,
        Err(LibraryPathError::Missing) => {
            return (
                StatusCode::NOT_FOUND,
                Json(serde_json::json!({ "error": "File not found" })),
            )
                .into_response()
        }
        Err(LibraryPathError::Denied) => {
            let db_guard = state.app_state.database.read().await;
            if let Some(db) = db_guard.as_ref() {
                spawn_audit_log_with_pool(
                    db.pool.clone(),
                    "path_access_denied",
                    format!(
                        "Video info access denied for file: {}",
                        file_name_of(&file_path)
                    ),
                    "warning",
                    None,
                    None,
                    Some(auth.0.sub.clone()),
                    Some(auth.0.device_name.clone()),
                );
            }
            return (
                StatusCode::FORBIDDEN,
                Json(serde_json::json!({ "error": "Access denied" })),
            )
                .into_response();
        }
    };

    // ffprobe is a blocking subprocess call — run it on a blocking thread so
    // it can't stall the async runtime.
    let canonical_str = canonical.to_string_lossy().to_string();
    let Ok(_permit) = PROBE_SLOTS.acquire().await else {
        return StatusCode::SERVICE_UNAVAILABLE.into_response();
    };
    let probe_result =
        tokio::task::spawn_blocking(move || service::probe_video_metadata(&canonical_str)).await;

    match probe_result {
        Ok(Ok(info)) => (StatusCode::OK, Json(info)).into_response(),
        Ok(Err(e)) => (
            StatusCode::NOT_FOUND,
            Json(serde_json::json!({ "error": e })),
        )
            .into_response(),
        Err(_) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": "Failed to read video metadata" })),
        )
            .into_response(),
    }
}

pub async fn thumbnail_handler(
    State(state): State<ServerState>,
    _auth: AuthenticatedDevice,
    Query(query): Query<ThumbnailQuery>,
    headers: HeaderMap,
) -> impl IntoResponse {
    let Some(data_dir) = state.app_state.data_dir.read().await.clone() else {
        return (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(serde_json::json!({ "error": "Data directory not initialized" })),
        )
            .into_response();
    };
    let denied = || {
        (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "error": "Access denied" })),
        )
            .into_response()
    };

    // Refuse by name before touching the filesystem, so the answer never says
    // whether a file elsewhere exists.
    let thumbnail_dir = data_dir.join("thumbnails");
    let canonical_thumbnail_dir =
        std::fs::canonicalize(&thumbnail_dir).unwrap_or_else(|_| thumbnail_dir.clone());
    let requested = std::path::Path::new(&query.path);
    if !requested.starts_with(&thumbnail_dir) && !requested.starts_with(&canonical_thumbnail_dir) {
        return denied();
    }
    let canonical_thumbnail = match std::fs::canonicalize(requested) {
        Ok(path) => path,
        Err(_) => return (StatusCode::NOT_FOUND, "Thumbnail not found").into_response(),
    };
    if !canonical_thumbnail.starts_with(&canonical_thumbnail_dir) {
        return denied();
    }

    let pool = match crate::features::server::media_lookup::database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    let sources = sqlx::query_scalar::<_, String>(
        "SELECT path FROM videos WHERE thumbnail_path = ?1 OR thumbnail_path = ?2",
    )
    .bind(&query.path)
    .bind(canonical_thumbnail.to_string_lossy().to_string())
    .fetch_all(&pool)
    .await;
    let sources = match sources {
        Ok(sources) => sources,
        Err(e) => {
            return crate::features::server::media_lookup::json_error(
                StatusCode::INTERNAL_SERVER_ERROR,
                e.to_string(),
            )
        }
    };
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    let allowed_roots = valid_root_folders(&configured_roots);
    if !sources
        .iter()
        .any(|source| resolve_in_library(source, &allowed_roots).is_ok())
    {
        return denied();
    }

    let mime = mime_guess::from_path(&canonical_thumbnail)
        .first_or_octet_stream()
        .to_string();
    crate::shared::media_stream::stream_file_response(&canonical_thumbnail, &mime, &headers, false)
        .await
}
