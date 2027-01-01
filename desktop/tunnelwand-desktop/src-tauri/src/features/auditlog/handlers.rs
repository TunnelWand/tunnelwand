use axum::{
    extract::{Query, State},
    http::StatusCode,
    response::{IntoResponse, Json},
};
use serde::{Deserialize, Serialize};

use crate::features::auditlog::{domain::AuditEntry, service};
use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::server::{
    media_lookup::{database_pool, json_error},
    router::ServerState,
};

#[derive(Debug, Deserialize)]
pub struct AuditLogQuery {
    pub limit: Option<usize>,
    pub offset: Option<usize>,
}

#[derive(Debug, Serialize)]
pub struct ApiAuditEntry {
    pub id: i64,
    pub event_type: String,
    pub action: String,
    pub severity: String,
    pub detail: Option<String>,
    pub ip_address: Option<String>,
    pub device_id: Option<String>,
    pub device_name: Option<String>,
    pub created_at: String,
}

impl From<AuditEntry> for ApiAuditEntry {
    fn from(e: AuditEntry) -> Self {
        Self {
            id: e.id,
            event_type: e.event_type,
            action: e.action,
            severity: e.severity,
            detail: e.detail,
            ip_address: e.ip_address,
            device_id: e.device_id,
            device_name: e.device_name,
            created_at: e.created_at,
        }
    }
}

pub async fn auditlog_list_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
    Query(query): Query<AuditLogQuery>,
) -> impl IntoResponse {
    let pool = match database_pool(&state).await {
        Ok(pool) => pool,
        Err(response) => return *response,
    };
    // A phone sees only its own trail. The full log, and clearing it, belong
    // to the desktop UI.
    match service::list_device_audit_log(&pool, &claims.sub, query.limit, query.offset).await {
        Ok(entries) => Json(
            entries
                .into_iter()
                .map(ApiAuditEntry::from)
                .collect::<Vec<_>>(),
        )
        .into_response(),
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e),
    }
}
