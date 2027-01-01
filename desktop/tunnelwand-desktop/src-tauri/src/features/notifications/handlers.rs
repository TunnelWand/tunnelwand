use axum::{
    extract::State,
    response::{IntoResponse, Json},
};
use serde::Serialize;

use crate::features::auth::handlers::AuthenticatedDevice;
use crate::features::notifications::{domain::Notification, service};
use crate::features::server::router::ServerState;

#[derive(Debug, Serialize)]
pub struct ApiNotification {
    pub id: String,
    pub icon_type: String,
    pub title: String,
    pub body: String,
    pub read: bool,
    pub created_at: String,
}

impl From<Notification> for ApiNotification {
    fn from(n: Notification) -> Self {
        Self {
            id: n.id,
            icon_type: n.icon_type,
            title: n.title,
            body: n.body,
            read: n.read,
            created_at: n.created_at,
        }
    }
}

pub async fn notifications_list_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let store = &state.app_state.notifications;
    let items = service::list_for_device(store, &claims.sub).await;
    Json(items.into_iter().map(ApiNotification::from).collect::<Vec<_>>())
}

pub async fn notifications_mark_read_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let store = &state.app_state.notifications;
    service::mark_all_read_for(store, &claims.sub).await;
    Json(serde_json::json!({ "marked_read": true }))
}

pub async fn notifications_clear_handler(
    State(state): State<ServerState>,
    AuthenticatedDevice(claims): AuthenticatedDevice,
) -> impl IntoResponse {
    let store = &state.app_state.notifications;
    service::hide_all_from(store, &claims.sub).await;
    Json(serde_json::json!({ "cleared": true }))
}
