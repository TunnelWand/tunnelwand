use axum::{
    extract::{ConnectInfo, FromRequestParts, State},
    http::{request::Parts, HeaderMap, StatusCode},
    response::{IntoResponse, Json, Response},
};
use serde::{Deserialize, Serialize};
use std::net::SocketAddr;
use std::sync::Arc;

use crate::features::auditlog::service::{spawn_audit_log, spawn_audit_log_with_pool};
use crate::features::auth::domain::{
    create_session_token, generate_refresh_token, sanitize_device_name, validate_access_token, Claims,
};
use crate::features::auth::service;
use crate::features::server::{media_lookup::json_error, router::ServerState};
use crate::state::AppState;

// =============================================================================
// Auth Extractor
// =============================================================================

/// Axum extractor: validates PASETO from Authorization header and checks revocation.
pub struct AuthenticatedDevice(pub Claims);

/// Shared authentication logic used by the ServerState extractor.
async fn authenticate(
    headers: &HeaderMap,
    app_state: &AppState,
) -> Result<AuthenticatedDevice, Box<Response>> {
    let token = extract_bearer(headers).ok_or_else(|| {
        (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!({"error": "Missing authorization"})),
        )
            .into_response()
    })?;

    authenticate_token(token, app_state).await
}

/// Validate a raw PASETO token string (e.g. pulled from a WebSocket `?token=` query
/// param, where an `Authorization` header can't be set) and check revocation.
pub async fn authenticate_token(
    token: &str,
    app_state: &AppState,
) -> Result<AuthenticatedDevice, Box<Response>> {
    let paseto_key = app_state.paseto_key.read().await;
    let claims = validate_access_token(&paseto_key, token).map_err(|_| {
        (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!({"error": "Invalid or expired token"})),
        )
            .into_response()
    })?;
    drop(paseto_key);

    // Check DB revocation
    let db_guard = app_state.database.read().await;
    if let Some(db) = db_guard.as_ref() {
        // A lookup that fails is not a revocation: phones unpair on 401.
        let current = db
            .is_session_current(&claims.sub, claims.sid.as_deref())
            .await
            .map_err(|e| {
                tracing::error!("Session check failed: {e}");
                json_error(StatusCode::SERVICE_UNAVAILABLE, "Service temporarily unavailable")
            })?;
        if !current {
            let pool = db.pool.clone();
            let device_id = claims.sub.clone();
            let device_name = claims.device_name.clone();
            drop(db_guard);
            spawn_audit_log_with_pool(
                pool,
                "auth_failed",
                format!("Revoked device attempted access: {}", device_name),
                "warning",
                None,
                None,
                Some(device_id),
                Some(device_name),
            );
            return Err((
                StatusCode::UNAUTHORIZED,
                Json(serde_json::json!({"error": "Device revoked"})),
            )
                .into_response()
                .into());
        }
        let _ = db.update_last_seen(&claims.sub).await;
    }

    Ok(AuthenticatedDevice(claims))
}

#[axum::async_trait]
impl FromRequestParts<ServerState> for AuthenticatedDevice {
    type Rejection = Response;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &ServerState,
    ) -> Result<Self, Self::Rejection> {
        authenticate(&parts.headers, &state.app_state)
            .await
            .map_err(|response| *response)
    }
}


/// Keeps a renamed device from pushing everything else out of participant
/// lists and notification titles.
const MAX_DEVICE_NAME_CHARS: usize = 40;

pub(crate) fn extract_bearer(headers: &HeaderMap) -> Option<&str> {
    headers
        .get(axum::http::header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok())
        .and_then(|s| s.strip_prefix("Bearer "))
}

// =============================================================================
// Pair Handler
// =============================================================================

#[derive(Deserialize)]
pub struct PairRequest {
    pairing_code: String,
    device_id: Option<String>,
    device_secret: Option<String>,
    device_name: Option<String>,
    manufacturer: Option<String>,
    model: Option<String>,
    android_version: Option<String>,
    sdk_int: Option<i64>,
}

#[derive(Serialize)]
pub struct PairResponse {
    device_id: String,
    token: String,
    refresh_token: String,
    expires_in: i64,
}

/// DEV-ONLY: mint a fresh pairing code over HTTP so automated e2e tests can pair
/// without a human reading the desktop Pair screen.
///
/// Doubly guarded so it can never weaken a real install:
///   1. `#[cfg(debug_assertions)]` — it is compiled only into debug builds.
///   2. loopback-only — requests from anything but 127.0.0.1/::1 are rejected,
///      so it is reachable from `curl` on the host (and the emulator's
///      `10.0.2.2` host alias, which presents as loopback) but never from other
///      devices on the LAN.
#[cfg(debug_assertions)]
pub async fn pair_code_handler(
    State(state): State<ServerState>,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
) -> Response {
    if !addr.ip().is_loopback() {
        return (
            StatusCode::FORBIDDEN,
            Json(serde_json::json!({ "error": "pair-code is loopback-only (dev)" })),
        )
            .into_response();
    }

    let port = {
        let settings = state.app_state.settings.read().await;
        settings.server_port
    };

    let fingerprint =
        match crate::features::server::service::tls_fingerprint(&state.app_state).await {
            Ok(value) => value,
            Err(e) => {
                return (
                    StatusCode::INTERNAL_SERVER_ERROR,
                    Json(serde_json::json!({ "error": e })),
                )
                    .into_response()
            }
        };

    match service::generate_pairing_qr(&state.app_state.pairing_codes, port, &fingerprint).await {
        Ok(value) => (StatusCode::OK, Json(value)).into_response(),
        Err(e) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({ "error": e })),
        )
            .into_response(),
    }
}

pub async fn pair_handler(
    State(state): State<ServerState>,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    Json(body): Json<PairRequest>,
) -> Response {
    let client_ip = addr.ip().to_string();

    // Check rate limit
    if !state.rate_limiter.check(&client_ip).await {
        let _remaining = state.rate_limiter.remaining(&client_ip).await;
        tracing::warn!("Rate limit exceeded for IP: {}", client_ip);
        if state.rejection_log_limiter.check(&client_ip).await {
            spawn_audit_log(
                Arc::clone(&state.app_state),
                "rate_limit_exceeded",
                format!("Too many pairing attempts from {}", client_ip),
                "warning",
                None,
                Some(client_ip.clone()),
                None,
                None,
            );
        }
        return (
            StatusCode::TOO_MANY_REQUESTS,
            Json(serde_json::json!({
                "error": "Too many pairing attempts. Please try again later.",
                "retry_after": 60
            })),
        )
            .into_response();
    }

    let ip_address = client_ip;

    let settings = state.app_state.settings.read().await;
    let expiry_hours = settings.access_token_expiry_hours;
    drop(settings);

    // Get database reference
    let db_guard = state.app_state.database.read().await;
    let db = match db_guard.as_ref() {
        Some(db) => db,
        None => {
            tracing::error!("Database not available during pairing");
            return (
                StatusCode::SERVICE_UNAVAILABLE,
                Json(serde_json::json!({"error": "Service temporarily unavailable"})),
            )
                .into_response();
        }
    };

    let paseto_key = state.app_state.paseto_key.read().await;
    match service::pair_device(
        &state.app_state.pairing_codes,
        db,
        &paseto_key,
        &body.pairing_code,
        body.device_id.clone(),
        body.device_secret.clone(),
        body.device_name.clone(),
        body.manufacturer.clone(),
        body.model.clone(),
        body.android_version.clone(),
        body.sdk_int,
        &ip_address,
        expiry_hours,
    )
    .await
    {
        Ok((device_id, token, refresh_token, expires_in)) => {
            let pool = db.pool.clone();
            drop(db_guard);
            // Extract device_name from the token claims for the log
            let device_name = body
                .device_name
                .clone()
                .unwrap_or_else(|| "Android Device".to_string());
            spawn_audit_log_with_pool(
                pool,
                "device_paired",
                format!("Device '{}' paired successfully", device_name),
                "info",
                None,
                Some(ip_address),
                None,
                Some(device_name.clone()),
            );
            crate::features::notifications::service::notify(
                &state.app_state,
                "device",
                "Phone added",
                format!("{device_name} can now use this computer."),
            )
            .await;
            crate::features::auth::commands::emit_devices_changed(&state.app_state).await;
            (
                StatusCode::OK,
                Json(PairResponse {
                    device_id,
                    token,
                    refresh_token,
                    expires_in,
                }),
            )
                .into_response()
        }
        Err(e) if e.contains("Invalid or expired") => {
            let pool = db.pool.clone();
            drop(db_guard);
            spawn_audit_log_with_pool(
                pool,
                "pairing_failed",
                "Pairing attempt with invalid or expired code".to_string(),
                "warning",
                Some(e.clone()),
                Some(ip_address),
                None,
                None,
            );
            (
                StatusCode::UNAUTHORIZED,
                Json(serde_json::json!({"error": e})),
            )
                .into_response()
        }
        Err(e) => {
            tracing::error!("Pairing failed: {}", e);
            (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({
                    "error": "Failed to complete pairing. Please try again."
                })),
            )
                .into_response()
        }
    }
}

// =============================================================================
// Refresh Handler
// =============================================================================

#[derive(Deserialize)]
pub struct RefreshRequest {
    refresh_token: String,
}

#[derive(Serialize)]
pub struct RefreshResponse {
    token: String,
    refresh_token: String,
    expires_in: i64,
}

/// Exchange a valid refresh token for a new access token + rotated refresh token.
pub async fn refresh_handler(
    State(state): State<ServerState>,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    Json(body): Json<RefreshRequest>,
) -> Response {
    if !state.token_limiter.check(&addr.ip().to_string()).await {
        return StatusCode::TOO_MANY_REQUESTS.into_response();
    }
    let db_guard = state.app_state.database.read().await;
    let db = match db_guard.as_ref() {
        Some(db) => db,
        None => {
            return (
                StatusCode::SERVICE_UNAVAILABLE,
                Json(serde_json::json!({"error": "Service temporarily unavailable"})),
            )
                .into_response();
        }
    };

    // Validate the incoming refresh token
    let (device_id, device_name) = match db.get_valid_refresh_token(&body.refresh_token).await {
        Ok(Some(pair)) => pair,
        Ok(None) => {
            let pool = db.pool.clone();
            drop(db_guard);
            spawn_audit_log_with_pool(
                pool,
                "token_refresh_failed",
                "Token refresh failed: invalid or expired refresh token".to_string(),
                "warning",
                None,
                None,
                None,
                None,
            );
            return (
                StatusCode::UNAUTHORIZED,
                Json(serde_json::json!({"error": "Invalid or expired refresh token"})),
            )
                .into_response();
        }
        Err(e) => {
            tracing::error!("Refresh token lookup failed: {}", e);
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({"error": "Internal error"})),
            )
                .into_response();
        }
    };

    // Check the device is not revoked
    let revoked = match db.is_device_revoked(&device_id).await {
        Ok(revoked) => revoked,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    };
    if revoked {
        let pool = db.pool.clone();
        let did = device_id.clone();
        let dname = device_name.clone();
        drop(db_guard);
        spawn_audit_log_with_pool(
            pool,
            "token_refresh_failed",
            format!("Token refresh blocked: device '{}' is revoked", dname),
            "warning",
            None,
            None,
            Some(did),
            Some(dname),
        );
        return (
            StatusCode::UNAUTHORIZED,
            Json(serde_json::json!({"error": "Device revoked"})),
        )
            .into_response();
    }

    // Issue new access token + new refresh token
    let settings = state.app_state.settings.read().await;
    let expiry_hours = settings.access_token_expiry_hours;
    drop(settings);

    let session_id = match db.pairing_session_id(&device_id).await {
        Ok(id) => id,
        Err(e) => {
            tracing::error!("Session lookup failed during refresh: {}", e);
            return (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({"error": "Internal error"})),
            )
                .into_response();
        }
    };
    let paseto_key = state.app_state.paseto_key.read().await;
    let (token, expires_in) =
        match create_session_token(&paseto_key, &device_id, &device_name, session_id.as_deref(), expiry_hours) {
            Ok(pair) => pair,
            Err(e) => {
                tracing::error!("PASETO creation failed during refresh: {}", e);
                return (
                    StatusCode::INTERNAL_SERVER_ERROR,
                    Json(serde_json::json!({"error": "Internal error"})),
                )
                    .into_response();
            }
        };
    drop(paseto_key);

    let new_refresh_token = generate_refresh_token();
    if let Err(e) = db
        .insert_refresh_token(&new_refresh_token, &device_id, &device_name)
        .await
    {
        tracing::error!("Failed to store new refresh token: {}", e);
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({"error": "Internal error"})),
        )
            .into_response();
    }

    // Rotation: the old token is revoked only once its replacement is stored, so
    // a failure above leaves the phone with a token it can retry.
    if let Err(e) = db.revoke_refresh_token(&body.refresh_token).await {
        tracing::error!("Failed to revoke old refresh token: {}", e);
        return (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({"error": "Internal error"})),
        )
            .into_response();
    }

    let _ = db.update_last_seen(&device_id).await;

    let pool = db.pool.clone();
    let did = device_id.clone();
    let dname = device_name.clone();
    drop(db_guard);

    spawn_audit_log_with_pool(
        pool,
        "token_refreshed",
        format!("Access token refreshed for '{}'", dname),
        "info",
        None,
        None,
        Some(did),
        Some(dname),
    );

    (
        StatusCode::OK,
        Json(RefreshResponse {
            token,
            refresh_token: new_refresh_token,
            expires_in,
        }),
    )
        .into_response()
}

// =============================================================================
// Revoke Handler
// =============================================================================

#[derive(Deserialize)]
pub struct RevokeRequest {
    refresh_token: String,
}

#[derive(Deserialize)]
pub struct RenameDeviceRequest {
    device_name: String,
}

/// Rename THIS device (the one the bearer token belongs to).
///
/// The device name is baked into the PASETO claims at pair time, so a client
/// that renames itself locally would keep showing up under its old name to
/// everyone else until it re-paired. After calling this, the client refreshes
/// its token to pick the new name up.
pub async fn rename_device_handler(
    AuthenticatedDevice(claims): AuthenticatedDevice,
    State(state): State<ServerState>,
    Json(body): Json<RenameDeviceRequest>,
) -> Response {
    if body.device_name.trim().is_empty() {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({"error": "Device name cannot be empty"})),
        )
            .into_response();
    }
    let device_name = sanitize_device_name(Some(body.device_name.clone()));
    if device_name.chars().count() > MAX_DEVICE_NAME_CHARS {
        return (
            StatusCode::BAD_REQUEST,
            Json(serde_json::json!({
                "error": format!("Device name must be {MAX_DEVICE_NAME_CHARS} characters or fewer")
            })),
        )
            .into_response();
    }

    let db_guard = state.app_state.database.read().await;
    let Some(db) = db_guard.as_ref() else {
        return (
            StatusCode::SERVICE_UNAVAILABLE,
            Json(serde_json::json!({"error": "Service temporarily unavailable"})),
        )
            .into_response();
    };

    let rename_result = async {
        let name = db.unique_device_name(&device_name, &claims.sub).await?;
        let changed = db
            .list_paired_devices()
            .await?
            .iter()
            .any(|d| d.device_id == claims.sub && d.device_name != name);
        if changed {
            db.update_device_name(&claims.sub, &name).await?;
        }
        Ok::<_, sqlx::Error>((name, changed))
    }
    .await;
    drop(db_guard);

    match rename_result {
        Ok((device_name, changed)) => {
            if changed {
                crate::features::auth::commands::emit_devices_changed(&state.app_state).await;
            }
            (
                StatusCode::OK,
                Json(serde_json::json!({ "success": true, "device_name": device_name })),
            )
                .into_response()
        }
        Err(e) => json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    }
}

/// Revoke a refresh token (logout from a specific device session).
pub async fn revoke_handler(
    State(state): State<ServerState>,
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    Json(body): Json<RevokeRequest>,
) -> Response {
    if !state.token_limiter.check(&addr.ip().to_string()).await {
        return StatusCode::TOO_MANY_REQUESTS.into_response();
    }
    let db_guard = state.app_state.database.read().await;
    let db = match db_guard.as_ref() {
        Some(db) => db,
        None => {
            return (
                StatusCode::SERVICE_UNAVAILABLE,
                Json(serde_json::json!({"error": "Service temporarily unavailable"})),
            )
                .into_response();
        }
    };

    // Look up the token first so we can log device info
    // "revoked" must not be reported when the token could not even be read.
    let device_info = match db.get_valid_refresh_token(&body.refresh_token).await {
        Ok(info) => info,
        Err(e) => return json_error(StatusCode::INTERNAL_SERVER_ERROR, e.to_string()),
    };

    let Some((device_id, device_name)) = device_info else {
        return (
            StatusCode::OK,
            Json(serde_json::json!({"status": "revoked"})),
        )
            .into_response();
    };

    match db.end_session(&device_id).await {
        Ok(_) => {
            let pool = db.pool.clone();
            drop(db_guard);
            spawn_audit_log_with_pool(
                pool,
                "token_revoked",
                format!(
                    "Session revoked for '{}'", device_name),
                "info",
                None,
                None,
                Some(device_id),
                Some(device_name),
            );
            (
                StatusCode::OK,
                Json(serde_json::json!({"status": "revoked"})),
            )
                .into_response()
        }
        Err(e) => {
            tracing::error!("Failed to revoke the session: {}", e);
            (
                StatusCode::INTERNAL_SERVER_ERROR,
                Json(serde_json::json!({"error": "Internal error"})),
            )
                .into_response()
        }
    }
}
