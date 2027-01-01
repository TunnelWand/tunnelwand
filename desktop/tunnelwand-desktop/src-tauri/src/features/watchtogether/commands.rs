use crate::features::watchtogether::domain::{SyncMessage, WatchSession};
use crate::features::watchtogether::service;
use crate::state::AppState;
use std::sync::Arc;

#[tauri::command]
pub async fn list_watch_sessions(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Vec<WatchSession>, String> {
    Ok(service::list_sessions(&state.watch_sessions).await)
}

#[tauri::command]
pub async fn create_watch_session(
    state: tauri::State<'_, Arc<AppState>>,
    name: Option<String>,
    video_path: Option<String>,
    host_only_control: Option<bool>,
    max_participants: Option<usize>,
) -> Result<WatchSession, String> {
    // Prefer the name the user configured in Settings — falling back to the
    // machine hostname only when it is unset. This used to always use the
    // hostname, so the desktop showed up under its OS name in sessions even
    // after the user had explicitly named it.
    let host_name = {
        let configured = state.settings.read().await.server_name.trim().to_string();
        if configured.is_empty() {
            hostname::get()
                .map(|h| h.to_string_lossy().to_string())
                .unwrap_or_else(|_| "Desktop".to_string())
        } else {
            configured
        }
    };
    // A room can be opened empty and pointed at a video later, so neither the
    // name nor the video is required. An unnamed room borrows the video's
    // name, or the host's.
    let video_path = video_path.filter(|value| !value.trim().is_empty());
    let name = name
        .filter(|value| !value.trim().is_empty())
        .or_else(|| video_path.as_deref().and_then(file_name_of))
        .unwrap_or_else(|| format!("{host_name}'s room"));

    // Creating from a library item is now the main path into a session, so the
    // room needs a real duration from the start, not a zero-length seek bar.
    let duration_secs = match video_path.clone() {
        Some(path) => probe_duration_secs(path).await,
        None => 0.0,
    };

    let session = service::create_session(
        &state.watch_sessions,
        name,
        video_path,
        None,
        duration_secs,
        None,
        "desktop".to_string(),
        host_name,
        host_only_control.unwrap_or(false),
        max_participants,
    )
    .await?;

    state.emit_event(
        "watch-session-changed",
        serde_json::json!({ "session": session }),
    );
    Ok(session)
}

/// Point an existing session at a different video and push it to every
/// connected client. The desktop hosts the sessions it creates, but a desktop
/// that merely joined someone else's room is not the host — and changing the
/// video resets playback for everyone, so the check is real.
#[tauri::command]
pub async fn change_watch_video(
    state: tauri::State<'_, Arc<AppState>>,
    session_id: String,
    video_path: String,
    video_name: Option<String>,
    duration_secs: Option<f64>,
) -> Result<WatchSession, String> {
    let video_path = video_path.trim().to_string();
    if video_path.is_empty() {
        return Err("Missing video reference".to_string());
    }

    let session = service::get_session(&state.watch_sessions, &session_id).await?;
    if !session.is_host("desktop") {
        return Err("Only the host can change the session video".to_string());
    }

    let video_name = video_name
        .filter(|value| !value.trim().is_empty())
        .or_else(|| file_name_of(&video_path))
        .unwrap_or_else(|| "unknown".to_string());

    // Without a duration the seek bar has no length, and clients have nothing
    // to clamp the shared playhead against. ffprobe degrades to 0 on its own
    // if it is missing, so this never blocks the swap.
    let duration_secs = match duration_secs {
        Some(secs) if secs > 0.0 => secs,
        _ => probe_duration_secs(video_path.clone()).await,
    };

    let session = service::update_video(
        &state.watch_sessions,
        &session_id,
        video_path,
        video_name,
        duration_secs,
        None,
    )
    .await?;

    broadcast_session_update(&state, &session_id, &session).await;
    state.emit_event(
        "watch-session-changed",
        serde_json::json!({ "session": session }),
    );

    Ok(session)
}

#[tauri::command]
pub async fn join_session_by_code(
    state: tauri::State<'_, Arc<AppState>>,
    code: String,
    device_id: String,
    device_name: String,
) -> Result<WatchSession, String> {
    let session = service::join_by_code(&state.watch_sessions, &code, device_id, device_name).await?;
    state.emit_event(
        "watch-session-changed",
        serde_json::json!({ "session": session }),
    );
    Ok(session)
}

#[tauri::command]
pub async fn leave_session(
    state: tauri::State<'_, Arc<AppState>>,
    session_id: String,
    device_id: String,
) -> Result<(), String> {
    service::leave_session(&state.watch_sessions, &session_id, &device_id).await?;
    if let Ok(session) = service::get_session(&state.watch_sessions, &session_id).await {
        broadcast_session_update(&state, &session_id, &session).await;
    }
    state.emit_event(
        "watch-session-changed",
        serde_json::json!({ "session": Option::<WatchSession>::None }),
    );
    Ok(())
}

/// Update playback for a session from the desktop UI and push the new state to
/// every connected client over the session's playback-sync WebSocket.
#[tauri::command]
pub async fn update_watch_playback(
    state: tauri::State<'_, Arc<AppState>>,
    session_id: String,
    status: String,
    position_secs: f64,
) -> Result<WatchSession, String> {
    let session =
        service::update_playback(&state.watch_sessions, &session_id, &status, position_secs)
            .await?;

    broadcast_session_update(&state, &session_id, &session).await;

    Ok(session)
}

#[tauri::command]
pub async fn end_session(
    state: tauri::State<'_, Arc<AppState>>,
    session_id: String,
) -> Result<(), String> {
    service::end_session(&state.watch_sessions, &session_id).await?;
    state.emit_event(
        "watch-session-changed",
        serde_json::json!({ "session": Option::<WatchSession>::None }),
    );
    Ok(())
}

/// Best-effort runtime of a file, in seconds. Zero when it cannot be probed.
async fn probe_duration_secs(video_path: String) -> f64 {
    // ffprobe blocks, so it runs off the async workers.
    tokio::task::spawn_blocking(move || {
        crate::features::media::service::probe_video_metadata(&video_path)
    })
    .await
    .ok()
    .and_then(Result::ok)
    .map_or(0.0, |info| info.duration.max(0) as f64)
}

fn file_name_of(path: &str) -> Option<String> {
    std::path::Path::new(path)
        .file_name()
        .and_then(|value| value.to_str())
        .map(|value| value.to_string())
}

/// Push a session's state to every client on its playback-sync WebSocket.
async fn broadcast_session_update(state: &AppState, session_id: &str, session: &WatchSession) {
    if let Some(sender) = state.sync_channels.read().await.get(session_id) {
        if let Ok(json) = serde_json::to_string(&SyncMessage::SessionUpdate(session.clone())) {
            let _ = sender.send(json);
        }
    }
}
