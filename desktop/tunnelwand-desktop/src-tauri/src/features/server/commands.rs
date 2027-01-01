use std::path::{Path, PathBuf};
use std::sync::Arc;

use crate::features::server::domain::{ServerStatus, SystemStats};
use crate::features::server::key_store::KeyStore;
use crate::features::server::service;
use crate::features::settings::domain::PortCheckResult;
use crate::shared::database::Database;
use crate::state::AppState;

/// Generate a fresh 32-byte PASETO key and store it, overwriting whatever was
/// there. Used for first-run generation and for explicit rotation (see
/// `reset_local_app_profile`).
pub fn rotate_paseto_key(data_dir: &Path) -> Result<Vec<u8>, String> {
    use rand::RngCore;
    let mut key = vec![0u8; 32];
    rand::rngs::OsRng.fill_bytes(&mut key);
    KeyStore::new(data_dir).save(&key)?;
    Ok(key)
}

#[tauri::command]
pub async fn start_server(state: tauri::State<'_, Arc<AppState>>) -> Result<u16, String> {
    let port = service::start_server(state.inner().clone()).await?;
    // Payload is ignored on the frontend (it just re-fetches full status via
    // get_server_status), so an empty payload is fine here.
    state.emit_event("server-status-changed", ());
    Ok(port)
}

#[tauri::command]
pub async fn stop_server(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    service::stop_server(&state).await?;
    state.emit_event("server-status-changed", ());
    Ok(())
}

#[tauri::command]
pub async fn get_server_status(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<ServerStatus, String> {
    service::get_server_status(&state).await
}

#[tauri::command]
pub async fn get_system_stats() -> Result<SystemStats, String> {
    service::get_system_stats()
}

#[tauri::command]
pub async fn check_port_available(port: u16) -> Result<PortCheckResult, String> {
    Ok(crate::shared::network::check_port_available(port).await)
}

#[tauri::command]
pub async fn find_available_port(start_port: u16, end_port: u16) -> Result<Option<u16>, String> {
    Ok(crate::shared::network::find_available_port(start_port, end_port).await)
}

#[tauri::command]
pub async fn init_database(
    state: tauri::State<'_, Arc<AppState>>,
    data_dir: String,
) -> Result<(), String> {
    let path = PathBuf::from(&data_dir);
    init_database_at_path(state.inner().clone(), path).await
}

pub async fn init_database_at_path(state: Arc<AppState>, path: PathBuf) -> Result<(), String> {
    let db_path = path.join("tunnelwand.db");
    let db = Database::new(&db_path).await.map_err(|e| e.to_string())?;

    // The PASETO v4.local symmetric key lives in the OS keyring (or an owner-only
    // file without one, see `key_store`), not in SQLite -- a compromise
    // that only reads the database file can no longer read the signing key.
    //
    // Resolution order:
    //   1. Already in the keyring -> use it.
    //   2. Not in the keyring, but present in `app_config` from before this
    //      change (key `paseto_local_key`, or the older `jwt_secret` name)
    //      -> migrate it into the keyring so existing paired devices' access
    //      tokens keep validating, and clear the SQLite row so the key has
    //      exactly one home going forward.
    //   3. Neither -> generate a fresh key and store it in the keyring only.
    let store = KeyStore::new(&path);
    let stored = store.load()?;

    let key = if let Some(key) = stored {
        tracing::info!("PASETO key loaded");
        key
    } else {
        let existing: Option<(String,)> =
            sqlx::query_as("SELECT value FROM app_config WHERE key = 'paseto_local_key'")
                .fetch_optional(&db.pool)
                .await
                .map_err(|e| e.to_string())?;
        let existing = match existing {
            Some(value) => Some(value),
            None => sqlx::query_as("SELECT value FROM app_config WHERE key = 'jwt_secret'")
                .fetch_optional(&db.pool)
                .await
                .map_err(|e| e.to_string())?,
        };

        if let Some((key_hex,)) = existing {
            let key = hex::decode(&key_hex).map_err(|e| e.to_string())?;
            if key.len() != 32 {
                return Err("Stored PASETO key has invalid length".to_string());
            }
            store.save(&key)?;
            // Clear the plaintext copy now that the key store holds it -- keep
            // exactly one source of truth rather than two that can drift.
            sqlx::query("DELETE FROM app_config WHERE key IN ('paseto_local_key', 'jwt_secret')")
                .execute(&db.pool)
                .await
                .map_err(|e| e.to_string())?;
            tracing::info!("PASETO key migrated out of the database");
            key
        } else {
            let key = rotate_paseto_key(&path)?;
            tracing::info!("PASETO key generated for first run");
            key
        }
    };

    let mut paseto_key = state.paseto_key.write().await;
    *paseto_key = key;
    drop(paseto_key);

    let mut database = state.database.write().await;
    *database = Some(db);
    let mut dir = state.data_dir.write().await;
    *dir = Some(path);
    tracing::info!("Database initialized at {:?}", db_path);

    // Wake anyone blocked in `wait_for_db_ready` (the frontend's mount
    // sequence). `send` is a no-op error if there are no receivers left,
    // which is fine -- nothing to wake in that case.
    let _ = state.db_ready_tx.send(true);
    Ok(())
}

/// Resolve once database initialization (spawned from the Tauri setup hook,
/// see lib.rs) has completed. Replaces the frontend's old redundant
/// `init_database` IPC call -- the database is now initialized exactly once,
/// in Rust, and the frontend just waits for it instead of re-running it.
#[tauri::command]
pub async fn wait_for_db_ready(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    let mut rx = state.db_ready_rx.clone();
    rx.wait_for(|ready| *ready)
        .await
        .map_err(|e| e.to_string())?;
    // The flag also flips when initialization failed.
    require_database(&state).await
}

async fn require_database(state: &AppState) -> Result<(), String> {
    if state.database.read().await.is_none() {
        return Err("The database could not be opened.".to_string());
    }
    Ok(())
}

#[cfg(test)]
mod db_ready_tests {
    use super::*;

    #[tokio::test]
    async fn a_database_that_never_opened_is_an_error() {
        let state = AppState::new();
        assert!(require_database(&state).await.is_err());
    }
}
