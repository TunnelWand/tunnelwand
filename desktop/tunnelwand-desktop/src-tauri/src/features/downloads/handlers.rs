use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::{Deserialize, Serialize};

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::downloads::{domain::DownloadEntry, service};
use crate::features::server::{
    media_lookup::{database_pool, json_error},
    router::ServerState,
};

#[derive(Debug, Deserialize)]
pub struct DownloadsQuery {
    pub status: Option<String>,
}

#[derive(Debug, Serialize)]
pub struct ApiDownload {
    pub id: i64,
    pub url: String,
    pub file_name: String,
    pub file_size: i64,
    pub downloaded_bytes: i64,
    pub status: String,
    pub speed_bps: i64,
    pub output_path: Option<String>,
    pub error: Option<String>,
    pub created_at: String,
    pub completed_at: Option<String>,
}

impl From<DownloadEntry> for ApiDownload {
    fn from(d: DownloadEntry) -> Self {
        Self {
            id: d.id,
            url: d.url,
            file_name: d.file_name,
            file_size: d.file_size,
            downloaded_bytes: d.downloaded_bytes,
            status: d.status,
            speed_bps: d.speed_bps,
            // The desktop path names the OS user.
            output_path: None,
            error: d.error,
            created_at: d.created_at,
            completed_at: d.completed_at,
        }
    }
}

pub async fn downloads_list_handler(
    State(state): State<ServerState>,
    _auth: AuthenticatedDevice,
    Query(query): Query<DownloadsQuery>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match service::list_downloads(&pool, query.status.as_deref()).await {
        Ok(items) => Json(items.into_iter().map(ApiDownload::from).collect::<Vec<_>>())
            .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// Download records belong to the computer, so a phone may only read them.
pub async fn downloads_delete_handler(_auth: AuthenticatedDevice) -> impl IntoResponse {
    json_error(
        StatusCode::FORBIDDEN,
        "Downloads can only be removed on the computer",
    )
}
