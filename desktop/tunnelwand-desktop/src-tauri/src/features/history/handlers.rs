use axum::{
    extract::{Path, Query, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::{Deserialize, Serialize};

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::history::{domain::HistoryEntry, service};
use crate::features::server::{
    media_lookup::{
        configured_library_roots, database_pool, ensure_video_id, is_shared, json_error,
        lookup_video_id,
    },
    router::ServerState,
};

#[derive(Debug, Deserialize)]
pub struct HistoryQuery {
    limit: Option<usize>,
    offset: Option<usize>,
    time_filter: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct ProgressQuery {
    path: Option<String>,
    video_id: Option<String>,
}

#[derive(Debug, Deserialize)]
pub struct PlaybackProgressRequest {
    position: i64,
    duration: i64,
    #[serde(default)]
    is_completed: bool,
}

#[derive(Debug, Serialize)]
struct HistoryListResponse {
    entries: Vec<ApiHistoryEntry>,
    total: usize,
}

#[derive(Debug, Serialize)]
struct ApiHistoryEntry {
    id: String,
    video_id: String,
    video_path: String,
    video_name: String,
    position: i64,
    duration: i64,
    last_watched: i64,
    is_completed: bool,
    thumbnail_path: Option<String>,
    thumbnail_url: Option<String>,
}

pub async fn history_list_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<HistoryQuery>,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    match service::get_full_history(
        &pool,
        &device_id,
        query.time_filter.as_deref(),
        query.limit,
        query.offset,
    )
    .await
    {
        Ok(entries) => {
            let entries = shared_entries(&state, entries).await;
            Json(HistoryListResponse {
                total: entries.len(),
                entries,
            })
            .into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn history_recent_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<HistoryQuery>,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    match get_recent_watched_videos(&pool, &device_id, query.limit.unwrap_or(20)).await {
        Ok(entries) => Json(shared_entries(&state, entries).await).into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn history_continue_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    match service::get_continue_watching(&pool, &device_id).await {
        Ok(entries) => Json(shared_entries(&state, entries).await).into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// `GET /api/v1/history/progress?path=` — this device's saved progress for one
/// video, which the player resumes from. `entry` is null for a video it has
/// never played; looking one up does not index the file.
pub async fn history_video_progress_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<ProgressQuery>,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let video_reference = match query.path.or(query.video_id) {
        Some(path) if !path.trim().is_empty() => path,
        _ => return json_error(StatusCode::BAD_REQUEST, "Missing video path"),
    };
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    let video_id = match lookup_video_id(
        &pool,
        &video_reference,
        &configured_library_roots(&state).await,
    )
    .await
    {
        Ok(video_id) => video_id,
        Err(response) => return *response,
    };
    let entry = match video_id {
        Some(video_id) => match service::get_video_history(&pool, &device_id, video_id).await {
            Ok(entry) => entry,
            Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
        },
        None => None,
    };

    Json(serde_json::json!({ "entry": entry.map(to_api_history_entry) })).into_response()
}

pub async fn history_progress_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<ProgressQuery>,
    Json(request): Json<PlaybackProgressRequest>,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let video_reference = match query.path.or(query.video_id) {
        Some(path) if !path.trim().is_empty() => path,
        _ => return json_error(StatusCode::BAD_REQUEST, "Missing video path"),
    };

    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    let allowed_roots = configured_library_roots(&state).await;
    let data_dir = state.app_state.data_dir.read().await.clone();
    let video_id =
        match ensure_video_id(&pool, &video_reference, &allowed_roots, data_dir.as_deref()).await {
            Ok(video_id) => video_id,
            Err(response) => return *response,
        };

    let progress_secs = (request.position.max(0) as f64) / 1000.0;
    let duration_secs = (request.duration.max(0) as f64) / 1000.0;
    if let Err(e) =
        record_watch_progress(&pool, &device_id, video_id, progress_secs, duration_secs).await
    {
        return json_error(StatusCode::INTERNAL_SERVER_ERROR, e);
    }

    Json(serde_json::json!({
        "success": true,
        "is_completed": request.is_completed,
    }))
    .into_response()
}

pub async fn history_delete_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Path(id): Path<i64>,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    match service::delete_history_entry(&pool, &device_id, id).await {
        Ok(()) => StatusCode::NO_CONTENT.into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// History of files the owner has since stopped sharing is not sent out.
async fn shared_entries(state: &ServerState, entries: Vec<HistoryEntry>) -> Vec<ApiHistoryEntry> {
    let roots = configured_library_roots(state).await;
    entries
        .into_iter()
        .filter(|entry| is_shared(&entry.video_path, &roots))
        .map(to_api_history_entry)
        .collect()
}

async fn record_watch_progress(
    pool: &sqlx::SqlitePool,
    device_id: &str,
    video_id: i64,
    progress_secs: f64,
    duration_secs: f64,
) -> Result<(), String> {
    service::record_watch_progress(pool, device_id, video_id, progress_secs).await?;

    // A phone's figure is only ever shown back to that phone. The shared one
    // comes from probing the file here.
    sqlx::query("UPDATE watch_history SET duration_secs = ? WHERE device_id = ? AND video_id = ?")
        .bind((duration_secs > 0.0).then_some(duration_secs))
        .bind(device_id)
        .bind(video_id)
        .execute(pool)
        .await
        .map_err(|e| e.to_string())?;
    probe_missing_duration(pool.clone(), video_id);
    Ok(())
}

async fn get_recent_watched_videos(
    pool: &sqlx::SqlitePool,
    device_id: &str,
    limit: usize,
) -> Result<Vec<HistoryEntry>, String> {
    let rows: Vec<(i64, i64, String, String, f64, Option<f64>, Option<String>, String)> =
        sqlx::query_as(
            "SELECT h.id, h.video_id, v.name, v.path, h.progress_secs, COALESCE(NULLIF(v.duration_secs, 0), h.duration_secs), v.thumbnail_path, h.watched_at
             FROM watch_history h
             JOIN videos v ON v.id = h.video_id
             WHERE h.id IN (
                 SELECT MAX(id)
                 FROM watch_history
                 WHERE device_id = ?
                 GROUP BY video_id
             )
             ORDER BY h.watched_at DESC
             LIMIT ?",
        )
        .bind(device_id)
        .bind(limit as i64)
        .fetch_all(pool)
        .await
        .map_err(|e| e.to_string())?;

    Ok(rows
        .into_iter()
        .map(
            |(
                id,
                video_id,
                video_name,
                video_path,
                progress_secs,
                duration_secs,
                thumbnail_path,
                watched_at,
            )| HistoryEntry {
                id,
                video_id,
                video_name,
                video_path,
                progress_secs,
                duration_secs,
                thumbnail_path,
                watched_at,
            },
        )
        .collect())
}

fn to_api_history_entry(entry: HistoryEntry) -> ApiHistoryEntry {
    let duration = seconds_to_millis(entry.duration_secs.unwrap_or(0.0));
    let position = seconds_to_millis(entry.progress_secs);
    ApiHistoryEntry {
        id: entry.id.to_string(),
        video_id: entry.video_id.to_string(),
        video_path: entry.video_path,
        video_name: entry.video_name,
        position,
        duration,
        last_watched: parse_timestamp_millis(&entry.watched_at),
        is_completed: duration > 0 && position >= ((duration as f64) * 0.95) as i64,
        thumbnail_path: entry.thumbnail_path.clone(),
        thumbnail_url: entry.thumbnail_path,
    }
}

fn seconds_to_millis(seconds: f64) -> i64 {
    (seconds.max(0.0) * 1000.0).round() as i64
}

fn parse_timestamp_millis(value: &str) -> i64 {
    if let Ok(dt) = chrono::DateTime::parse_from_rfc3339(value) {
        return dt.timestamp_millis();
    }
    if let Ok(naive) = chrono::NaiveDateTime::parse_from_str(value, "%Y-%m-%d %H:%M:%S") {
        return naive.and_utc().timestamp_millis();
    }
    if let Ok(naive) = chrono::NaiveDateTime::parse_from_str(value, "%Y-%m-%d %H:%M") {
        return naive.and_utc().timestamp_millis();
    }
    0
}

/// The probe reports milliseconds; the library stores seconds.
fn probed_seconds(milliseconds: i64) -> Option<f64> {
    (milliseconds > 0).then_some(milliseconds as f64 / 1000.0)
}

/// Fills in a video's runtime from the file itself, in the background.
fn probe_missing_duration(pool: sqlx::SqlitePool, video_id: i64) {
    static SLOT: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(1);
    tokio::spawn(async move {
        let Ok(_slot) = SLOT.try_acquire() else {
            return;
        };
        let missing: Option<String> = sqlx::query_scalar(
            "SELECT path FROM videos WHERE id = ? AND COALESCE(duration_secs, 0) = 0",
        )
        .bind(video_id)
        .fetch_optional(&pool)
        .await
        .ok()
        .flatten();
        let Some(path) = missing else { return };
        let probed = tokio::task::spawn_blocking(move || {
            crate::features::media::service::probe_video_metadata(&path).map(|info| info.duration)
        })
        .await;
        if let Some(seconds) = probed.ok().and_then(Result::ok).and_then(probed_seconds) {
            let _ = sqlx::query("UPDATE videos SET duration_secs = ? WHERE id = ?")
                .bind(seconds)
                .bind(video_id)
                .execute(&pool)
                .await;
        }
    });
}

#[cfg(test)]
mod tests {
    use super::probed_seconds;

    #[test]
    fn a_probed_duration_is_stored_in_seconds() {
        assert_eq!(probed_seconds(10_000), Some(10.0));
        assert_eq!(probed_seconds(1_500), Some(1.5));
        assert_eq!(probed_seconds(0), None);
    }
}
