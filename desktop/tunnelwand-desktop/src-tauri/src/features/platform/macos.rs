use super::PlatformBridge;
use crate::features::media::domain::DriveInfo;
use crate::shared::tools;

pub struct MacosPlatform;

impl PlatformBridge for MacosPlatform {
    fn list_drives(&self) -> Result<Vec<DriveInfo>, String> {
        // sysinfo covers all mounted volumes on macOS
        let disks = sysinfo::Disks::new_with_refreshed_list();
        let mut drives: Vec<DriveInfo> = disks
            .list()
            .iter()
            .map(|d| {
                let mount = d.mount_point().to_string_lossy().to_string();
                let raw_name = d.name().to_string_lossy().to_string();
                // Prefer volume label from mount path (e.g. /Volumes/MyDisk → "MyDisk")
                let name = if mount == "/" {
                    "Macintosh HD".to_string()
                } else if let Some(vol) = mount.strip_prefix("/Volumes/") {
                    vol.to_string()
                } else {
                    raw_name.clone()
                };
                DriveInfo {
                    name,
                    device: raw_name,
                    mount_point: Some(mount),
                    total_space: d.total_space(),
                    available_space: d.available_space(),
                    is_removable: d.is_removable(),
                    is_mounted: true,
                    fs_type: d.file_system().to_string_lossy().to_string(),
                }
            })
            .collect();

        // Root first, then alphabetical
        drives.sort_by(|a, b| {
            let a_mp = a.mount_point.as_deref().unwrap_or("");
            let b_mp = b.mount_point.as_deref().unwrap_or("");
            if a_mp == "/" {
                return std::cmp::Ordering::Less;
            }
            if b_mp == "/" {
                return std::cmp::Ordering::Greater;
            }
            a.name.cmp(&b.name)
        });

        Ok(drives)
    }

    fn mount_drive(&self, device: &str) -> Result<String, String> {
        if device.contains("..")
            || device.contains(';')
            || device.contains('&')
            || device.contains('|')
        {
            return Err("Invalid device path".into());
        }

        let output = tools::DISKUTIL
            .run_sync(&["mount", device])
            .map_err(|e| match e {
                tools::ToolError::NonZeroExit { stderr, .. } => stderr,
                other => format!("Failed to run diskutil mount: {other}"),
            })?;

        // diskutil output: "Volume <name> on <device> mounted"
        let stdout = output.stdout_string();
        if let Some(rest) = stdout.strip_prefix("Volume ") {
            if let Some(end) = rest.find(" on ") {
                return Ok(format!("/Volumes/{}", &rest[..end]));
            }
        }

        Ok(stdout.trim().to_string())
    }

    fn open_file_default(&self, path: &str) -> Result<(), String> {
        tools::OPEN
            .spawn_detached(&[path])
            .map_err(|e| format!("open failed: {}", e))
    }

    fn open_file_with_app(&self, app: &str, path: &str) -> Result<(), String> {
        tools::spawn_program_detached(app, &[path])
            .map_err(|e| format!("Failed to open with {}: {}", app, e))
    }

    fn system_default_token(&self) -> &'static str {
        "open"
    }

    fn platform_player_candidates(&self) -> &[(&'static str, &'static str)] {
        &[
            ("iina", "IINA"),
            ("/Applications/VLC.app/Contents/MacOS/VLC", "VLC"),
        ]
    }

    fn is_app_installed(&self, app: &str) -> bool {
        tools::WHICH.run_sync(&[app]).is_ok()
    }
}
