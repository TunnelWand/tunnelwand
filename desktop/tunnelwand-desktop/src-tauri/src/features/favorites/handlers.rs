use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::{Deserialize, Serialize};

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::favorites::{domain::FavoriteEntry, service};
use crate::features::server::{
    media_lookup::{
        configured_library_roots, database_pool, ensure_video_id, is_shared, json_error,
        lookup_video_id,
    },
    router::ServerState,
};

#[derive(Debug, Deserialize)]
pub struct FavoriteQuery {
    path: Option<String>,
    video_id: Option<String>,
}

#[derive(Debug, Serialize)]
struct ApiFavoriteEntry {
    id: String,
    video_id: String,
    video_name: String,
    video_path: String,
    size: i64,
    mime_type: Option<String>,
    duration: i64,
    thumbnail_path: Option<String>,
    thumbnail_url: Option<String>,
    added_at: i64,
}

pub async fn favorites_list_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
) -> impl IntoResponse {
    let device_id = auth.0.sub;
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    let roots = configured_library_roots(&state).await;
    match service::list_favorites(&pool, &device_id).await {
        Ok(favorites) => Json(
            favorites
                .into_iter()
                .filter(|favorite| is_shared(&favorite.video_path, &roots))
                .map(to_api_favorite_entry)
                .collect::<Vec<_>>(),
        )
        .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn favorite_status_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<FavoriteQuery>,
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
        Ok(Some(video_id)) => video_id,
        Ok(None) => {
            return Json(serde_json::json!({ "is_favorited": false })).into_response();
        }
        Err(response) => return *response,
    };
    match service::is_favorite(&pool, &device_id, video_id).await {
        Ok(is_favorited) => {
            Json(serde_json::json!({ "is_favorited": is_favorited })).into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn favorite_add_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<FavoriteQuery>,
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
    match service::add_favorite(&pool, &device_id, video_id).await {
        Ok(()) => {
            Json(serde_json::json!({ "success": true, "is_favorited": true })).into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

pub async fn favorite_remove_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    Query(query): Query<FavoriteQuery>,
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
        Ok(Some(video_id)) => video_id,
        Ok(None) => {
            return Json(serde_json::json!({ "success": true, "is_favorited": false }))
                .into_response();
        }
        Err(response) => return *response,
    };
    match service::remove_favorite(&pool, &device_id, video_id).await {
        Ok(()) => {
            Json(serde_json::json!({ "success": true, "is_favorited": false })).into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

fn to_api_favorite_entry(entry: FavoriteEntry) -> ApiFavoriteEntry {
    ApiFavoriteEntry {
        id: entry.id.to_string(),
        video_id: entry.video_id.to_string(),
        video_name: entry.video_name,
        video_path: entry.video_path,
        size: entry.size,
        mime_type: entry.mime_type,
        duration: seconds_to_millis(entry.duration_secs.unwrap_or(0.0)),
        thumbnail_path: entry.thumbnail_path.clone(),
        thumbnail_url: entry.thumbnail_path,
        added_at: parse_timestamp_millis(&entry.created_at),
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
