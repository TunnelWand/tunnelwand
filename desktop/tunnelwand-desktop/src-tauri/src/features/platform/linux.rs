use super::PlatformBridge;
use crate::features::media::domain::DriveInfo;
use crate::shared::tools;
use std::collections::HashMap;

pub struct LinuxPlatform;

impl PlatformBridge for LinuxPlatform {
    fn list_drives(&self) -> Result<Vec<DriveInfo>, String> {
        // Step 1: mounted disk stats from sysinfo (space, removable flag)
        let sysinfo_disks = sysinfo::Disks::new_with_refreshed_list();
        let mut mounted_info: HashMap<String, (u64, u64, bool)> = HashMap::new();
        for d in sysinfo_disks.list() {
            let mount = d.mount_point().to_string_lossy().to_string();
            mounted_info.insert(
                mount,
                (d.total_space(), d.available_space(), d.is_removable()),
            );
        }

        // Step 2: all partitions (mounted + unmounted) via lsblk JSON output
        let output = tools::LSBLK
            .run_sync(&["-Jbpo", "NAME,SIZE,MOUNTPOINT,FSTYPE,LABEL,RM,TYPE"])
            .map_err(|e| format!("Failed to run lsblk: {}", e))?;

        let json: serde_json::Value = serde_json::from_slice(&output.stdout)
            .map_err(|e| format!("Failed to parse lsblk output: {}", e))?;

        let mut drives = Vec::new();

        if let Some(devices) = json["blockdevices"].as_array() {
            for dev in devices {
                let partitions: Vec<&serde_json::Value> =
                    if let Some(children) = dev["children"].as_array() {
                        children.iter().collect()
                    } else {
                        vec![dev]
                    };

                for part in partitions {
                    let dev_type = part["type"].as_str().unwrap_or("");
                    if dev_type != "part" && dev_type != "lvm" {
                        continue;
                    }

                    let fs_type = part["fstype"].as_str().unwrap_or("").to_string();
                    if fs_type == "swap" || fs_type.is_empty() {
                        continue;
                    }

                    let device = part["name"].as_str().unwrap_or("").to_string();
                    let size = part["size"].as_u64().unwrap_or(0);
                    let label = part["label"].as_str().unwrap_or("");
                    let mount_str = part["mountpoint"].as_str().unwrap_or("");
                    let is_removable = part["rm"]
                        .as_bool()
                        .or_else(|| part["rm"].as_str().map(|s| s == "1" || s == "true"))
                        .or_else(|| part["rm"].as_u64().map(|n| n == 1))
                        .unwrap_or(false);

                    let is_mounted = !mount_str.is_empty();
                    let mount_point = if is_mounted {
                        Some(mount_str.to_string())
                    } else {
                        None
                    };

                    // Skip virtual/container mounts
                    if is_mounted
                        && (mount_str.starts_with("/snap/")
                            || mount_str.starts_with("/var/lib/docker"))
                    {
                        continue;
                    }

                    let (total_space, available_space) = if let Some(mp) = &mount_point {
                        mounted_info
                            .get(mp)
                            .map(|&(t, a, _)| (t, a))
                            .unwrap_or((size, 0))
                    } else {
                        (size, 0)
                    };

                    let name = if !label.is_empty() {
                        label.to_string()
                    } else if mount_str == "/" {
                        "Root".to_string()
                    } else if is_mounted {
                        mount_str
                            .split('/')
                            .rfind(|s| !s.is_empty())
                            .unwrap_or("Disk")
                            .to_string()
                    } else {
                        let short = device.split('/').next_back().unwrap_or("Disk");
                        format!("{} ({})", fs_type.to_uppercase(), short)
                    };

                    drives.push(DriveInfo {
                        name,
                        device,
                        mount_point,
                        total_space,
                        available_space,
                        is_removable,
                        is_mounted,
                        fs_type,
                    });
                }
            }
        }

        // Mounted first (root at top), then unmounted alphabetically
        drives.sort_by(|a, b| match (a.is_mounted, b.is_mounted) {
            (true, false) => std::cmp::Ordering::Less,
            (false, true) => std::cmp::Ordering::Greater,
            _ => {
                let a_mp = a.mount_point.as_deref().unwrap_or("");
                let b_mp = b.mount_point.as_deref().unwrap_or("");
                if a_mp == "/" {
                    return std::cmp::Ordering::Less;
                }
                if b_mp == "/" {
                    return std::cmp::Ordering::Greater;
                }
                a.name.cmp(&b.name)
            }
        });

        Ok(drives)
    }

    fn mount_drive(&self, device: &str) -> Result<String, String> {
        if !device.starts_with("/dev/")
            || device.contains("..")
            || device.contains(';')
            || device.contains('&')
            || device.contains('|')
        {
            return Err("Invalid device path".into());
        }

        // Try udisksctl (polkit, no password needed on a logged-in desktop session)
        match tools::UDISKSCTL.run_sync(&["mount", "-b", device]) {
            Ok(out) => {
                let stdout = out.stdout_string();
                if let Some(mp) = stdout.split(" at ").nth(1) {
                    Ok(mp.trim().trim_end_matches('.').to_string())
                } else {
                    Ok(format!(
                        "/run/media/{}",
                        device.split('/').next_back().unwrap_or("disk")
                    ))
                }
            }
            Err(tools::ToolError::NonZeroExit { stderr, .. }) => Err(format!(
                "Couldn't mount automatically — mount it in your file manager, then it'll appear here. ({})",
                stderr.trim()
            )),
            Err(_) => Err(
                "Couldn't mount automatically — mount it in your file manager, then it'll appear here."
                    .to_string(),
            ),
        }
    }

    fn open_file_default(&self, path: &str) -> Result<(), String> {
        tools::XDG_OPEN
            .spawn_detached(&[path])
            .map_err(|e| format!("xdg-open failed: {}", e))
    }

    fn open_file_with_app(&self, app: &str, path: &str) -> Result<(), String> {
        tools::spawn_program_detached(app, &[path])
            .map_err(|e| format!("Failed to open with {}: {}", app, e))
    }

    fn system_default_token(&self) -> &'static str {
        "xdg-open"
    }

    fn platform_player_candidates(&self) -> &[(&'static str, &'static str)] {
        &[
            ("celluloid", "Celluloid"),
            ("totem", "GNOME Videos"),
            ("smplayer", "SMPlayer"),
            ("mplayer", "MPlayer"),
        ]
    }

    fn is_app_installed(&self, app: &str) -> bool {
        tools::WHICH.run_sync(&[app]).is_ok()
    }
}
