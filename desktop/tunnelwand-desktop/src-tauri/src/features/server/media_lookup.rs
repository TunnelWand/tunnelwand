use axum::{
    http::StatusCode,
    response::{IntoResponse, Json, Response},
};
use sqlx::SqlitePool;
use std::path::Path;

use crate::features::media::handlers::{resolve_in_library, valid_root_folders};
use crate::features::server::router::ServerState;

pub async fn database_pool(state: &ServerState) -> Result<SqlitePool, Box<Response>> {
    let db_guard = state.app_state.database.read().await;
    db_guard
        .as_ref()
        .map(|db| db.pool.clone())
        .ok_or_else(|| json_error(StatusCode::SERVICE_UNAVAILABLE, "Database not initialized").into())
}

pub async fn configured_library_roots(state: &ServerState) -> Vec<String> {
    let configured_roots = state.app_state.settings.read().await.video_folders.clone();
    valid_root_folders(&configured_roots)
}

/// Whether an indexed path is still part of the shared library. Rows outlive
/// the folder they came from until the next scan.
pub fn is_shared(path: &str, allowed_roots: &[String]) -> bool {
    resolve_in_library(path, allowed_roots).is_ok()
}

/// The id of an already-indexed, still-shared video, by row id or path.
pub async fn lookup_video_id(
    pool: &SqlitePool,
    video_reference: &str,
    allowed_roots: &[String],
) -> Result<Option<i64>, Box<Response>> {
    let internal = |e: sqlx::Error| json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string());
    let row: Option<(i64, String)> = if let Ok(id) = video_reference.parse::<i64>() {
        sqlx::query_as("SELECT id, path FROM videos WHERE id = ? LIMIT 1")
            .bind(id)
            .fetch_optional(pool)
            .await
            .map_err(internal)?
    } else {
        let Ok(canonical) = resolve_in_library(video_reference, allowed_roots) else {
            return Ok(None);
        };
        sqlx::query_as("SELECT id, path FROM videos WHERE path = ?1 OR path = ?2 LIMIT 1")
            .bind(video_reference)
            .bind(canonical.to_string_lossy().to_string())
            .fetch_optional(pool)
            .await
            .map_err(internal)?
    };
    Ok(row
        .filter(|(_, path)| is_shared(path, allowed_roots))
        .map(|(id, _)| id))
}

pub async fn ensure_video_id(
    pool: &SqlitePool,
    video_reference: &str,
    allowed_roots: &[String],
    data_dir: Option<&Path>,
) -> Result<i64, Box<Response>> {
    if let Some(id) = lookup_video_id(pool, video_reference, allowed_roots).await? {
        return Ok(id);
    }

    // One answer for "missing" and "not shared".
    let canonical = resolve_in_library(video_reference, allowed_roots)
        .ok()
        .filter(|path| path.is_file())
        .ok_or_else(|| json_error(StatusCode::FORBIDDEN, "Access denied"))?;

    let path = canonical.to_string_lossy().to_string();
    let name = canonical
        .file_name()
        .map(|name| name.to_string_lossy().to_string())
        .unwrap_or_else(|| path.clone());
    let metadata = std::fs::metadata(&canonical)
        .map_err(|e| json_error(StatusCode::BAD_REQUEST, e.to_string()))?;
    let size = metadata.len() as i64;
    let mime_type = mime_guess::from_path(&canonical)
        .first_or_octet_stream()
        .to_string();
    let media_type = classify_media_type(&mime_type);
    let thumbnail_path = match data_dir {
        Some(dir) => thumbnail_off_runtime(canonical.clone(), dir.join("thumbnails"), media_type).await,
        None => None,
    };
    let library_folder = matching_library_root(&canonical, allowed_roots);
    let modified_at = metadata
        .modified()
        .ok()
        .map(|modified| {
            let dt: chrono::DateTime<chrono::Utc> = modified.into();
            dt.format("%Y-%m-%d %H:%M").to_string()
        })
        .unwrap_or_default();

    sqlx::query(
        "INSERT INTO videos (path, name, library_folder, size, mime_type, media_type, thumbnail_path, modified_at, indexed_at, updated_at)
         VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, datetime('now'), datetime('now'))
         ON CONFLICT(path) DO UPDATE SET
           name = excluded.name,
           library_folder = excluded.library_folder,
           size = excluded.size,
           mime_type = excluded.mime_type,
           media_type = excluded.media_type,
           thumbnail_path = COALESCE(excluded.thumbnail_path, videos.thumbnail_path),
           modified_at = excluded.modified_at,
           updated_at = datetime('now')",
    )
    .bind(&path)
    .bind(&name)
    .bind(library_folder)
    .bind(size)
    .bind(&mime_type)
    .bind(media_type)
    .bind(&thumbnail_path)
    .bind(&modified_at)
    .execute(pool)
    .await
    .map_err(|e| json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()))?;

    lookup_video_id(pool, &path, allowed_roots)
        .await?
        .ok_or_else(|| json_error(StatusCode::INTERNAL_SERVER_ERROR, "Video was not indexed").into())
}

/// Thumbnail tools block for seconds, so they run off the async workers and
/// only a few at a time.
async fn thumbnail_off_runtime(
    source: std::path::PathBuf,
    thumb_dir: std::path::PathBuf,
    media_type: &'static str,
) -> Option<String> {
    static SLOTS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);
    let _permit = SLOTS.acquire().await.ok()?;
    tokio::task::spawn_blocking(move || {
        std::fs::create_dir_all(&thumb_dir).ok()?;
        crate::features::media::service::generate_thumbnail(&source, &thumb_dir, media_type)
    })
    .await
    .ok()
    .flatten()
}

/// An error response. The detail behind a 500 (SQL, file system) is logged and
/// never sent: it means nothing to a phone and can name desktop paths.
pub fn json_error(status: StatusCode, message: impl Into<String>) -> Response {
    let mut message = message.into();
    if status == StatusCode::INTERNAL_SERVER_ERROR {
        tracing::error!("Request failed: {message}");
        message = "Internal error".to_string();
    }
    (status, Json(serde_json::json!({ "error": message }))).into_response()
}

fn matching_library_root(path: &Path, allowed_roots: &[String]) -> Option<String> {
    allowed_roots.iter().find_map(|root| {
        let canonical_root = std::fs::canonicalize(root).ok()?;
        if path.starts_with(&canonical_root) {
            Some(root.clone())
        } else {
            None
        }
    })
}

fn classify_media_type(mime_type: &str) -> &'static str {
    if mime_type.starts_with("video/") {
        "video"
    } else if mime_type.starts_with("audio/") {
        "audio"
    } else if mime_type.starts_with("image/") {
        "image"
    } else {
        "file"
    }
}
