use super::PlatformBridge;
use crate::features::media::domain::DriveInfo;
use crate::shared::tools;

pub struct WindowsPlatform;

impl PlatformBridge for WindowsPlatform {
    fn list_drives(&self) -> Result<Vec<DriveInfo>, String> {
        // On Windows, sysinfo returns logical drives (C:\, D:\, etc.)
        let disks = sysinfo::Disks::new_with_refreshed_list();
        let mut drives: Vec<DriveInfo> = disks
            .list()
            .iter()
            .map(|d| {
                let mount = d.mount_point().to_string_lossy().to_string();
                let name = d.name().to_string_lossy().to_string();
                let label = if name.is_empty() {
                    // Fall back to drive letter (e.g. "C:")
                    mount.trim_end_matches('\\').to_string()
                } else {
                    format!("{} ({})", name, mount.trim_end_matches('\\'))
                };
                DriveInfo {
                    name: label,
                    device: mount.clone(),
                    mount_point: Some(mount),
                    total_space: d.total_space(),
                    available_space: d.available_space(),
                    is_removable: d.is_removable(),
                    is_mounted: true,
                    fs_type: d.file_system().to_string_lossy().to_string(),
                }
            })
            .collect();

        drives.sort_by(|a, b| a.device.cmp(&b.device));
        Ok(drives)
    }

    /// Windows mounts drives automatically; manual mounting is not supported here.
    fn mount_drive(&self, _device: &str) -> Result<String, String> {
        Err("Drives are mounted automatically on Windows".into())
    }

    fn open_file_default(&self, path: &str) -> Result<(), String> {
        // ShellExecute through the opener. Never `cmd /c start`: cmd reads `&`
        // and friends in a file name as commands.
        tauri_plugin_opener::open_path(path, None::<&str>)
            .map_err(|e| format!("Failed to open file: {}", e))
    }

    fn open_file_with_app(&self, app: &str, path: &str) -> Result<(), String> {
        tools::spawn_program_detached(app, &[path])
            .map_err(|e| format!("Failed to open with {}: {}", app, e))
    }

    fn system_default_token(&self) -> &'static str {
        "system-default"
    }

    fn platform_player_candidates(&self) -> &[(&'static str, &'static str)] {
        &[
            ("wmplayer", "Windows Media Player"),
            ("mpc-hc64", "MPC-HC"),
            (
                r"C:\Program Files\VideoLAN\VLC\vlc.exe",
                "VLC",
            ),
            (
                r"C:\Program Files (x86)\VideoLAN\VLC\vlc.exe",
                "VLC",
            ),
        ]
    }

    fn is_app_installed(&self, app: &str) -> bool {
        tools::WHERE.run_sync(&[app]).is_ok()
    }
}
