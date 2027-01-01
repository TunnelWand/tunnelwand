use axum::{
    extract::{Multipart, Path as AxumPath, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::Serialize;

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::documents::{
    domain::{MergeRequest, ScannedDocument},
    service::{self, MergeError},
};
use crate::features::server::{
    media_lookup::{database_pool, json_error},
    router::ServerState,
};

#[derive(Debug, Serialize)]
pub struct ApiDocument {
    pub id: i64,
    pub title: String,
    pub doc_type: String,
    pub file_path: String,
    pub mime_type: String,
    pub page_count: i64,
    pub size_bytes: i64,
    pub source_document_ids: Option<String>,
    pub status: String,
    pub created_at: String,
}

impl From<ScannedDocument> for ApiDocument {
    fn from(d: ScannedDocument) -> Self {
        Self {
            id: d.id,
            title: d.title,
            doc_type: d.doc_type,
            // The desktop path names the OS user. Kept as "" rather than
            // dropped: Android declares the field non-null.
            file_path: String::new(),
            mime_type: d.mime_type,
            page_count: d.page_count,
            size_bytes: d.size_bytes,
            source_document_ids: d.source_document_ids,
            status: d.status,
            created_at: d.created_at,
        }
    }
}

/// Uploads held in memory at once.
static UPLOAD_SLOTS: tokio::sync::Semaphore = tokio::sync::Semaphore::const_new(2);

/// `POST /api/v1/documents/upload` — multipart upload of a single scanned
/// page (JPEG) per call.
pub async fn documents_upload_handler(
    State(state): State<ServerState>,
    auth: AuthenticatedDevice,
    mut multipart: Multipart,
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

    let Ok(_slot) = UPLOAD_SLOTS.acquire().await else {
        return StatusCode::SERVICE_UNAVAILABLE.into_response();
    };
    let mut filename = String::new();
    let mut bytes: Option<Vec<u8>> = None;

    // One page per request.
    match multipart.next_field().await {
        Ok(Some(field)) => {
            if let Some(name) = field.file_name() {
                filename = name.to_string();
            }
            match field.bytes().await {
                Ok(data) => bytes = Some(data.to_vec()),
                Err(e) => return json_error(StatusCode::BAD_REQUEST, e.to_string()),
            }
        }
        Ok(None) => {}
        Err(e) => return json_error(StatusCode::BAD_REQUEST, e.to_string()),
    }

    let Some(bytes) = bytes else {
        return json_error(StatusCode::BAD_REQUEST, "No file provided");
    };
    if bytes.is_empty() {
        return json_error(StatusCode::BAD_REQUEST, "Uploaded file is empty");
    }

    if !service::page_is_reasonable(&bytes) {
        return json_error(StatusCode::BAD_REQUEST, "Not a readable image, or too large");
    }
    match service::within_quota(&pool, &auth.0.sub, bytes.len() as i64).await {
        Ok(true) => {}
        Ok(false) => {
            return json_error(StatusCode::INSUFFICIENT_STORAGE, "Document storage limit reached")
        }
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }

    match service::save_scanned_page(&pool, &data_dir, &auth.0.sub, &filename, bytes).await {
        Ok(doc) => Json(ApiDocument::from(doc)).into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// `GET /api/v1/documents/list`
pub async fn documents_list_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(p) => p,
        Err(r) => return *r,
    };
    match service::list_documents(&pool, Some(&claims.sub)).await {
        Ok(items) => {
            Json(items.into_iter().map(ApiDocument::from).collect::<Vec<_>>()).into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// `DELETE /api/v1/documents/{id}`
pub async fn documents_delete_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    AxumPath(id): AxumPath<i64>,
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

    match service::delete_document(&pool, &data_dir, id, Some(&claims.sub)).await {
        Ok(()) => Json(serde_json::json!({ "deleted": true })).into_response(),
        Err(e) if e == "Document not found" => json_error(StatusCode::NOT_FOUND, e),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}

/// `POST /api/v1/documents/merge` — body `{document_ids: [...], title}`.
pub async fn documents_merge_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    Json(req): Json<MergeRequest>,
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

    match service::merge_documents_to_pdf(
        &pool,
        &data_dir,
        req.document_ids,
        req.title,
        Some(&claims.sub),
    )
    .await
    {
        Ok(doc) => Json(ApiDocument::from(doc)).into_response(),
        Err(e) => {
            let status = match e {
                MergeError::Invalid(_) => StatusCode::BAD_REQUEST,
                MergeError::SourceNotFound(_) => StatusCode::NOT_FOUND,
                MergeError::LimitReached => StatusCode::INSUFFICIENT_STORAGE,
                MergeError::Internal(_) => StatusCode::INTERNAL_SERVER_ERROR,
            };
            json_error(status, e.to_string())
        }
    }
}
