use axum::{
    extract::{Path as AxumPath, State},
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Json, Response},
};
use serde::{Deserialize, Serialize};

use crate::features::auditlog::service::spawn_audit_log_with_pool;

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::clips::{
    domain::{Clip, CropRect},
    service,
};
use crate::features::server::{
    media_lookup::{configured_library_roots, database_pool, ensure_video_id, json_error},
    router::ServerState,
};

#[derive(Debug, Deserialize)]
pub struct CreateClipRequest {
    /// Either `video_id` OR `video_path` must be provided. If both are present
    /// and `video_id > 0` it wins; otherwise `video_path` is resolved via the
    /// existing media-lookup helper (registers the video if not yet indexed).
    #[serde(default)]
    pub video_id: i64,
    #[serde(default)]
    pub video_path: Option<String>,
    pub title: String,
    pub start_secs: f64,
    pub end_secs: f64,
    pub crop: Option<CropRect>,
}

#[derive(Debug, Serialize)]
pub struct ApiClip {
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

impl From<Clip> for ApiClip {
    fn from(c: Clip) -> Self {
        Self {
            id: c.id,
            video_id: c.video_id,
            video_name: c.video_name,
            title: c.title,
            start_secs: c.start_secs,
            end_secs: c.end_secs,
            duration_secs: c.duration_secs,
            output_path: c.output_path,
            status: c.status,
            created_at: c.created_at,
        }
    }
}

/// Clips one phone may have exporting at a time.
pub const MAX_PENDING_CLIPS_PER_DEVICE: i64 = 5;

/// A phone sees and manages only the clips it made. `NULL` owners are the
/// desktop's own.
async fn owns_clip(pool: &sqlx::SqlitePool, clip_id: i64, device_id: &str) -> Result<bool, Box<Response>> {
    sqlx::query_scalar::<_, i64>("SELECT COUNT(*) FROM clips WHERE id = ? AND device_id = ?")
        .bind(clip_id)
        .bind(device_id)
        .fetch_one(pool)
        .await
        .map(|n| n > 0)
        .map_err(|e| json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()).into())
}

pub async fn clips_list_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    let owned: Vec<i64> = match sqlx::query_scalar("SELECT id FROM clips WHERE device_id = ?")
        .bind(&claims.sub)
        .fetch_all(&pool)
        .await
    {
        Ok(ids) => ids,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    };
    match service::list_clips(&pool).await {
        Ok(items) => Json(
            items
                .into_iter()
                .filter(|clip| owned.contains(&clip.id))
                .map(|mut clip| {
                    // The desktop path names the OS user.
                    clip.output_path = None;
                    ApiClip::from(clip)
                })
                .collect::<Vec<_>>(),
        )
        .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn clips_create_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    Json(req): Json<CreateClipRequest>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    let data_dir_guard = state.app_state.data_dir.read().await;
    let data_dir = match data_dir_guard.as_ref() {
        Some(d) => d.clone(),
        None => {
            return json_error(
                StatusCode::INTERNAL_SERVER_ERROR,
                "Data directory not initialized",
            )
        }
    };
    drop(data_dir_guard);
    let output_dir = data_dir.join("clips");
    if let Err(e) = std::fs::create_dir_all(&output_dir) {
        return json_error(
            StatusCode::INTERNAL_SERVER_ERROR,
            format!("Failed to create clips directory: {}", e),
        );
    }

    let pending: Result<i64, _> = sqlx::query_scalar(
        "SELECT COUNT(*) FROM clips WHERE device_id = ? AND status = 'processing'",
    )
    .bind(&claims.sub)
    .fetch_one(&pool)
    .await;
    let pending = match pending {
        Ok(pending) => pending,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    };
    if pending >= MAX_PENDING_CLIPS_PER_DEVICE {
        return json_error(
            StatusCode::TOO_MANY_REQUESTS,
            "Wait for your earlier clips to finish.",
        );
    }

    // Resolve video_id: explicit id wins; otherwise look it up by path. Either
    // way the file must still be shared.
    let reference = if req.video_id > 0 {
        req.video_id.to_string()
    } else {
        match req.video_path {
            Some(p) if !p.trim().is_empty() => p,
            _ => return json_error(StatusCode::BAD_REQUEST, "Either video_id or video_path is required"),
        }
    };
    let roots = configured_library_roots(&state).await;
    let video_id = match ensure_video_id(&pool, &reference, &roots, Some(&data_dir)).await {
        Ok(id) => id,
        Err(response) => return *response,
    };

    match service::create_clip(
        &pool,
        video_id,
        &req.title,
        req.start_secs,
        req.end_secs,
        &output_dir,
        req.crop,
        Some(state.app_state.clone()),
    )
    .await
    {
        Ok(mut clip) => {
            if let Err(e) = sqlx::query("UPDATE clips SET device_id = ? WHERE id = ?")
                .bind(&claims.sub)
                .bind(clip.id)
                .execute(&pool)
                .await
            {
                return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string());
            }
            spawn_audit_log_with_pool(
                pool.clone(),
                "clip_created",
                format!("Clip of '{}' exported for '{}'", clip.video_name, claims.device_name),
                "info",
                None,
                None,
                Some(claims.sub),
                Some(claims.device_name),
            );
            clip.output_path = None;
            Json(ApiClip::from(clip)).into_response()
        }
        Err(e) if e == service::INVALID_RANGE => json_error(StatusCode::BAD_REQUEST, e),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn clips_delete_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    AxumPath(id): AxumPath<i64>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match owns_clip(&pool, id, &claims.sub).await {
        Ok(true) => {}
        Ok(false) => return json_error(StatusCode::NOT_FOUND, "Clip not found"),
        Err(response) => return *response,
    }
    // Rows from before titles left file names could point outside the folder.
    if let Ok(Some((Some(output), _))) = service::get_clip_output(&pool, id).await {
        let clips_dir = state.app_state.data_dir.read().await.as_ref().map(|d| d.join("clips"));
        let outside = std::fs::canonicalize(&output).is_ok_and(|file| {
            clips_dir
                .and_then(|dir| std::fs::canonicalize(dir).ok())
                .is_none_or(|dir| file.parent() != Some(dir.as_path()))
        });
        if outside {
            return json_error(StatusCode::FORBIDDEN, "Access denied");
        }
    }
    match service::delete_clip(&pool, id).await {
        Ok(()) => Json(serde_json::json!({ "deleted": true })).into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn clips_stream_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    AxumPath(id): AxumPath<i64>,
    headers: HeaderMap,
) -> Response {
    let Some(slot) = state.stream_slots.take(claims.sub.clone()) else {
        return StatusCode::TOO_MANY_REQUESTS.into_response();
    };
    let response = clips_stream_response(State(state.clone()), AuthenticatedDevice(claims), AxumPath(id), headers).await.into_response();
    crate::shared::limits::hold_until_sent(response, slot)
}

async fn clips_stream_response(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    AxumPath(id): AxumPath<i64>,
    headers: HeaderMap,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match owns_clip(&pool, id, &claims.sub).await {
        Ok(true) => {}
        Ok(false) => return json_error(StatusCode::NOT_FOUND, "Clip not found"),
        Err(response) => return *response,
    }
    let row = match service::get_clip_output(&pool, id).await {
        Ok(row) => row,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    };
    let Some((output_path, status)) = row else {
        return json_error(StatusCode::NOT_FOUND, "Clip not found");
    };
    if status.to_lowercase() != "completed" {
        return json_error(StatusCode::CONFLICT, "Clip is not ready");
    }
    let Some(output_path) = output_path else {
        return json_error(StatusCode::NOT_FOUND, "Clip output file not found");
    };

    let data_dir_guard = state.app_state.data_dir.read().await;
    let data_dir = match data_dir_guard.as_ref() {
        Some(d) => d.clone(),
        None => {
            return json_error(
                StatusCode::INTERNAL_SERVER_ERROR,
                "Data directory not initialized",
            )
        }
    };
    drop(data_dir_guard);

    let canonical = match std::fs::canonicalize(&output_path) {
        Ok(path) => path,
        Err(_) => return json_error(StatusCode::NOT_FOUND, "Clip output file not found"),
    };
    let clips_dir = data_dir.join("clips");
    let canonical_clips_dir = std::fs::canonicalize(&clips_dir).unwrap_or(clips_dir);
    if !canonical.starts_with(&canonical_clips_dir) {
        return json_error(StatusCode::FORBIDDEN, "Access denied");
    }

    let mime = mime_guess::from_path(&canonical)
        .first_or_octet_stream()
        .to_string();
    crate::shared::media_stream::stream_file_response(&canonical, &mime, &headers, false).await
}
