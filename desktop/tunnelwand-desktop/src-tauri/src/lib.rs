// Stylistic lints that are pervasive across this codebase's SQL row-mapping
// tuples, multi-field service/handler functions, and platform enums --
// intentionally allowed crate-wide rather than papered over per call site.
#![allow(clippy::type_complexity)]
#![allow(clippy::too_many_arguments)]
#![allow(clippy::large_enum_variant)]
#![allow(clippy::new_without_default)]
#![allow(clippy::ptr_arg)]

pub mod error;
#[cfg(test)]
mod security_tests;
pub mod features;
pub mod shared;
pub mod state;

use std::sync::Arc;
use tauri::Manager;

pub fn run() {
    tracing_subscriber::fmt()
        .with_max_level(tracing::Level::INFO)
        .init();

    let app_state = Arc::new(state::AppState::new());
    let setup_state = Arc::clone(&app_state);

    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_dialog::init())
        .manage(app_state)
        .manage(features::auth::google::PendingSignIn::default())
        .setup(move |app| {
            // Let HTTP handlers (pairing, device rename/revoke over the LAN
            // API) emit frontend events too, not just Tauri commands -- see
            // AppState::emit_event.
            let _ = setup_state.app_handle.set(app.handle().clone());

            let data_dir = app.path().app_data_dir()?;
            // Spawned rather than `block_on`: blocking here would stall the
            // whole Tauri setup hook (and therefore window creation/show) on
            // disk + keyring I/O. The frontend awaits completion via the
            // `wait_for_db_ready` command instead of the setup hook forcing
            // it to happen up front -- and does NOT also call `init_database`
            // itself anymore, which used to run every CREATE TABLE / ALTER
            // TABLE statement a second time on every launch.
            let init_state = Arc::clone(&setup_state);
            tauri::async_runtime::spawn(async move {
                let tx = init_state.db_ready_tx.clone();
                if let Err(e) =
                    features::server::commands::init_database_at_path(init_state, data_dir).await
                {
                    tracing::error!("Database initialization failed: {e}");
                    // Still signal "ready" so a frontend awaiting
                    // `wait_for_db_ready` does not hang forever -- callers
                    // that need the database already handle `Option::None`
                    // (state.database stays unset) as "not initialized".
                    let _ = tx.send(true);
                }
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            // Server
            features::server::commands::start_server,
            features::server::commands::stop_server,
            features::server::commands::get_server_status,
            // Port checking
            features::server::commands::check_port_available,
            features::server::commands::find_available_port,
            // Settings
            features::settings::commands::get_settings,
            features::settings::commands::save_settings,
            features::settings::commands::add_video_folder,
            features::settings::commands::remove_video_folder,
            features::settings::commands::has_desktop_password,
            features::settings::commands::get_unreadable_settings_path,
            features::settings::commands::get_desktop_profile_name,
            features::settings::commands::set_desktop_password,
            features::settings::commands::verify_desktop_password,
            features::settings::commands::start_mobile_recovery_challenge,
            features::settings::commands::get_mobile_recovery_challenge_status,
            features::settings::commands::reset_desktop_password_with_mobile_approval,
            features::settings::commands::reset_desktop_password_with_recovery_key,
            features::settings::commands::remove_desktop_password,
            features::settings::commands::reset_local_app_profile,
            features::settings::commands::reset_app_data,
            // Auth / Pairing
            features::auth::commands::google_authorize,
            features::auth::commands::cancel_google_authorize,
            features::auth::commands::generate_pairing_qr,
            features::auth::commands::cancel_pairing_codes,
            features::auth::commands::list_paired_devices,
            features::auth::commands::remove_paired_device,
            features::auth::commands::set_device_recovery_approval,
            features::auth::commands::revoke_all_devices,
            features::auth::commands::delete_all_devices,
            features::auth::commands::get_local_ip,
            // Database
            features::server::commands::init_database,
            features::server::commands::wait_for_db_ready,
            // File browsing
            features::media::commands::list_folder_contents,
            features::media::commands::get_video_info,
            features::media::commands::list_drives,
            features::media::commands::mount_drive,
            features::media::commands::list_library_contents,
            features::media::commands::query_library,
            features::media::commands::scan_library,
            features::media::commands::get_thumbnail,
            features::media::commands::get_local_video_url,
            features::media::commands::open_with_player,
            features::media::commands::list_video_players,
            features::media::commands::query_indexed_library,
            features::media::commands::get_most_viewed_videos,
            features::media::commands::get_library_folders,
            features::media::commands::get_subfolders,
            features::media::commands::get_dashboard_stats,
            features::media::commands::get_recent_history,
            // Favorites
            features::favorites::commands::list_favorites,
            features::favorites::commands::add_favorite,
            features::favorites::commands::remove_favorite,
            features::favorites::commands::is_favorite,
            features::favorites::commands::clear_favorites,
            // History
            features::history::commands::get_full_history,
            features::history::commands::get_continue_watching,
            features::history::commands::clear_history,
            features::history::commands::delete_history_entry,
            features::history::commands::record_watch_progress,
            // Playlists
            features::playlists::commands::list_playlists,
            features::playlists::commands::create_playlist,
            features::playlists::commands::delete_playlist,
            features::playlists::commands::rename_playlist,
            features::playlists::commands::get_playlist_items,
            features::playlists::commands::add_to_playlist,
            features::playlists::commands::remove_from_playlist,
            features::playlists::commands::reorder_playlist,
            // Audit Log
            features::auditlog::commands::list_audit_log,
            features::auditlog::commands::clear_audit_log,
            // Notifications
            features::notifications::commands::list_notifications,
            features::notifications::commands::mark_notifications_read,
            features::notifications::commands::clear_notifications,
            // Chat
            features::chat::commands::list_chat_devices,
            features::chat::commands::get_chat_messages,
            features::chat::commands::send_chat_message,
            // File Share
            features::fileshare::commands::list_shared_files,
            features::fileshare::commands::share_file,
            features::fileshare::commands::remove_shared_file,
            // Clips
            features::clips::commands::list_clips,
            features::clips::commands::create_clip,
            features::clips::commands::delete_clip,
            // Downloads
            features::downloads::commands::list_downloads,
            features::downloads::commands::delete_download,
            // Documents
            features::documents::commands::list_documents,
            features::documents::commands::delete_document,
            features::documents::commands::merge_documents,
            // Watch Together
            features::watchtogether::commands::list_watch_sessions,
            features::watchtogether::commands::create_watch_session,
            features::watchtogether::commands::change_watch_video,
            features::watchtogether::commands::join_session_by_code,
            features::watchtogether::commands::leave_session,
            features::watchtogether::commands::end_session,
            features::watchtogether::commands::update_watch_playback,
            // System
            features::server::commands::get_system_stats,
            // External tools
            shared::tools::list_tools,
        ])
        .run(tauri::generate_context!())
        .expect("error while running TunnelWand");
}
