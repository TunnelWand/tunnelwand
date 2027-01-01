use crate::features::server::domain::{ServerStatus, SystemStats};
use crate::shared::network;
use crate::state::AppState;
use std::sync::Arc;

/// The server's certificate fingerprint, loading or generating the identity if
/// needed.
///
/// Callers reach for this to build the pairing QR, which can happen before the
/// server has been started, so it must not depend on the server running.
/// `load_or_generate` is idempotent — after the first run this is a file read.
pub async fn tls_fingerprint(app_state: &AppState) -> Result<String, String> {
    let data_dir = app_state.data_dir.read().await;
    let data_dir = data_dir
        .as_ref()
        .ok_or_else(|| "Data directory not initialized".to_string())?
        .clone();
    let identity = crate::shared::tls::load_or_generate(&data_dir, &tls_subject_alt_names())?;
    Ok(identity.fingerprint_sha256)
}

/// Addresses to record in the self-signed certificate.
///
/// Pinning clients match the fingerprint rather than the SAN list, so this is
/// for completeness (and for any tool that does validate) — a machine whose IP
/// changes later keeps working without re-pairing.
fn tls_subject_alt_names() -> Vec<String> {
    vec![
        "localhost".to_string(),
        "127.0.0.1".to_string(),
        network::get_local_ip(),
    ]
}

/// Start the HTTPS server in a background task
pub async fn start_server(app_state: Arc<AppState>) -> Result<u16, String> {
    if *app_state.server_running.read().await {
        return Ok(app_state.settings.read().await.server_port);
    }

    let settings = app_state.settings.read().await;
    let port = settings.server_port;
    let folders = settings.video_folders.clone();
    drop(settings);

    let listener = match tokio::net::TcpListener::bind(format!("0.0.0.0:{}", port)).await {
        Ok(listener) => listener,
        Err(e) => {
            if network::is_tunnelwand_server(port).await {
                tracing::info!("TunnelWand server already running on port {}", port);
                return Ok(port);
            }
            return Err(format!("Failed to bind port {}: {}", port, e));
        }
    };
    // Load (or, on first run, generate) the TLS identity before anything is
    // served. Failing here is fatal rather than a fallback to plaintext:
    // Android pins this certificate, so a plaintext server is not something a
    // current client can talk to, and silently downgrading would be worse than
    // not starting.
    let identity = {
        let data_dir = app_state.data_dir.read().await;
        let data_dir = data_dir
            .as_ref()
            .ok_or_else(|| "Data directory not initialized".to_string())?
            .clone();
        crate::shared::tls::load_or_generate(&data_dir, &tls_subject_alt_names())?
    };

    let (shutdown_tx, shutdown_rx) = tokio::sync::oneshot::channel();

    {
        let mut shutdown = app_state.server_shutdown.write().await;
        *shutdown = Some(shutdown_tx);
    }

    app_state.server_generation.send_modify(|g| *g += 1);
    let generation = *app_state.server_generation.borrow();
    // Set before spawning: a server that fails at once clears them again.
    *app_state.server_running.write().await = true;
    *app_state.server_start_time.write().await = Some(std::time::Instant::now());
    let server_state = app_state.clone();
    tokio::spawn(async move {
        if let Err(e) = crate::features::server::router::serve_https_server(
            server_state.clone(),
            folders,
            listener,
            identity,
            shutdown_rx,
        )
        .await
        {
            tracing::error!("Server error: {}", e);
        }
        // A later start or stop already owns these fields.
        if *server_state.server_generation.borrow() != generation {
            return;
        }
        *server_state.server_running.write().await = false;
        *server_state.server_start_time.write().await = None;
        *server_state.server_shutdown.write().await = None;
    });

    tracing::info!("Server started on port {}", port);
    Ok(port)
}

/// Stop the HTTP server
pub async fn stop_server(app_state: &AppState) -> Result<(), String> {
    app_state.server_generation.send_modify(|g| *g += 1);
    app_state.pairing_codes.clear().await;
    if let Some(shutdown) = app_state.server_shutdown.write().await.take() {
        let _ = shutdown.send(());
    }
    *app_state.server_running.write().await = false;
    *app_state.server_start_time.write().await = None;
    Ok(())
}

/// Get current server status
pub async fn get_server_status(app_state: &AppState) -> Result<ServerStatus, String> {
    let settings = app_state.settings.read().await;
    let port = settings.server_port;
    drop(settings);

    let running =
        *app_state.server_running.read().await || network::is_tunnelwand_server(port).await;
    let uptime = if let Some(start) = *app_state.server_start_time.read().await {
        start.elapsed().as_secs()
    } else {
        0
    };

    let ip = crate::shared::network::get_local_ip();

    Ok(ServerStatus {
        running,
        ip,
        port,
        uptime_secs: uptime,
    })
}

/// Get system resource statistics
pub fn get_system_stats() -> Result<SystemStats, String> {
    use sysinfo::System;

    let mut sys = System::new_all();
    sys.refresh_all();

    let cpu_usage = sys.global_cpu_usage();
    let memory_used = sys.used_memory();
    let memory_total = sys.total_memory();

    let disks = sysinfo::Disks::new_with_refreshed_list();
    let (disk_used, disk_total) = disks.list().iter().fold((0u64, 0u64), |(used, total), d| {
        (
            used + (d.total_space() - d.available_space()),
            total + d.total_space(),
        )
    });

    Ok(SystemStats {
        cpu_usage,
        memory_used,
        memory_total,
        disk_used,
        disk_total,
    })
}
