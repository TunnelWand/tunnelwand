use super::PlatformBridge;
use crate::features::media::domain::DriveInfo;
use std::sync::Mutex;

/// Test double for `PlatformBridge`. Configure fields before passing to the code under test.
///
/// # Example
/// ```rust
/// use tunnelwand_lib::features::platform::{mock::MockPlatform, PlatformBridge};
///
/// let platform = MockPlatform::default();
/// platform.installed_apps.lock().unwrap().push("vlc".into());
/// assert!(platform.is_app_installed("vlc"));
/// ```
pub struct MockPlatform {
    /// Drives returned by `list_drives`. Default: empty.
    pub drives: Mutex<Vec<DriveInfo>>,
    /// Result returned by `mount_drive`. Default: Ok("/mnt/mock").
    pub mount_result: Mutex<Result<String, String>>,
    /// Applications considered "installed". Default: ["vlc", "mpv"].
    pub installed_apps: Mutex<Vec<String>>,
    /// Token returned by `system_default_token`. Default: "mock-default".
    pub system_default: &'static str,
}

impl Default for MockPlatform {
    fn default() -> Self {
        Self {
            drives: Mutex::new(vec![]),
            mount_result: Mutex::new(Ok("/mnt/mock".to_string())),
            installed_apps: Mutex::new(vec!["vlc".to_string(), "mpv".to_string()]),
            system_default: "mock-default",
        }
    }
}

impl PlatformBridge for MockPlatform {
    fn list_drives(&self) -> Result<Vec<DriveInfo>, String> {
        Ok(self.drives.lock().unwrap().clone())
    }

    fn mount_drive(&self, _device: &str) -> Result<String, String> {
        self.mount_result.lock().unwrap().clone()
    }

    fn open_file_default(&self, _path: &str) -> Result<(), String> {
        Ok(())
    }

    fn open_file_with_app(&self, _app: &str, _path: &str) -> Result<(), String> {
        Ok(())
    }

    fn system_default_token(&self) -> &'static str {
        self.system_default
    }

    fn platform_player_candidates(&self) -> &[(&'static str, &'static str)] {
        &[]
    }

    fn is_app_installed(&self, app: &str) -> bool {
        self.installed_apps
            .lock()
            .unwrap()
            .contains(&app.to_string())
    }
}
