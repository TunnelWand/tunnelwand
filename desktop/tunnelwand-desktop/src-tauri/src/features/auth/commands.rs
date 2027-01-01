use std::sync::Arc;

use tauri_plugin_opener::OpenerExt;

use crate::features::auth::google::{self, PendingSignIn};
use crate::features::auth::service;
use crate::features::device::domain::PairedDevice;
use crate::state::AppState;

/// Signs in with Google in the system browser and returns what the account
/// server needs to finish. `client_id` and `nonce` come from that server.
#[tauri::command]
pub async fn google_authorize(
    app: tauri::AppHandle,
    pending: tauri::State<'_, PendingSignIn>,
    client_id: String,
    nonce: String,
) -> Result<google::Authorization, String> {
    let cancelled = pending.begin();
    let open = |url: &str| {
        app.opener()
            .open_url(url, None::<&str>)
            .map_err(|e| format!("Could not open the browser: {e}"))
    };
    google::authorize(&client_id, &nonce, open, cancelled).await
}

#[tauri::command]
pub fn cancel_google_authorize(pending: tauri::State<'_, PendingSignIn>) {
    pending.cancel();
}

#[tauri::command]
pub async fn generate_pairing_qr(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<serde_json::Value, String> {
    let settings = state.settings.read().await;
    let port = settings.server_port;
    drop(settings);

    let fingerprint =
        crate::features::server::service::tls_fingerprint(state.inner().as_ref()).await?;
    service::generate_pairing_qr(&state.pairing_codes, port, &fingerprint).await
}

#[tauri::command]
pub async fn list_paired_devices(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<PairedDevice>, String> {
    let db_guard = state.database.read().await;
    let db = db_guard.as_ref().ok_or("Database not initialized")?;
    db.list_paired_devices().await.map_err(|e| e.to_string())
}

#[tauri::command]
pub async fn remove_paired_device(
    state: tauri::State<'_, Arc<AppState>>,
    device_id: String,
) -> Result<(), String> {
    {
        let db_guard = state.database.read().await;
        let db = db_guard.as_ref().ok_or("Database not initialized")?;
        db.revoke_device(&device_id)
            .await
            .map_err(|e| e.to_string())?;
    }
    emit_devices_changed(&state).await;
    Ok(())
}

#[tauri::command]
pub async fn set_device_recovery_approval(
    state: tauri::State<'_, Arc<AppState>>,
    device_id: String,
    allowed: bool,
) -> Result<(), String> {
    {
        let db_guard = state.database.read().await;
        let db = db_guard.as_ref().ok_or("Database not initialized")?;
        db.set_can_recover(&device_id, allowed)
            .await
            .map_err(|e| e.to_string())?;
    }
    emit_devices_changed(&state).await;
    Ok(())
}

/// Called when the pairing screen closes: a code nobody is looking at must not
/// keep working.
#[tauri::command]
pub async fn cancel_pairing_codes(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    state.pairing_codes.clear().await;
    Ok(())
}

#[tauri::command]
pub async fn get_local_ip() -> Result<String, String> {
    Ok(crate::shared::network::get_local_ip())
}

#[tauri::command]
pub async fn revoke_all_devices(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    {
        let db_guard = state.database.read().await;
        let db = db_guard.as_ref().ok_or("Database not initialized")?;
        sqlx::query("UPDATE paired_devices SET is_revoked = 1, can_recover = 0")
            .execute(&db.pool)
            .await
            .map_err(|e| e.to_string())?;
        sqlx::query("UPDATE refresh_tokens SET revoked = 1")
            .execute(&db.pool)
            .await
            .map_err(|e| e.to_string())?;
    }
    emit_devices_changed(&state).await;
    Ok(())
}

#[tauri::command]
pub async fn delete_all_devices(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    {
        let db_guard = state.database.read().await;
        let db = db_guard.as_ref().ok_or("Database not initialized")?;
        db.delete_all_devices().await.map_err(|e| e.to_string())?;
    }
    emit_devices_changed(&state).await;
    Ok(())
}

/// Re-fetch the full paired-device list and push it to the frontend as
/// "devices-changed". Used both here (Tauri commands) and from the HTTP
/// pairing/rename handlers via `AppState::emit_event`, since those only ever
/// see `Arc<AppState>`, never a Tauri command context.
pub async fn emit_devices_changed(state: &AppState) {
    let db_guard = state.database.read().await;
    let Some(db) = db_guard.as_ref() else {
        return;
    };
    if let Ok(devices) = db.list_paired_devices().await {
        state.emit_event("devices-changed", serde_json::json!({ "devices": devices }));
    }
}
