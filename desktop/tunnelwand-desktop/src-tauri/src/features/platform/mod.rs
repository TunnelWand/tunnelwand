use crate::features::media::domain::DriveInfo;

pub mod mock;

#[cfg(target_os = "linux")]
mod linux;
#[cfg(target_os = "macos")]
mod macos;
#[cfg(target_os = "windows")]
mod windows;

// NativePlatform resolves to the correct implementation at compile time
#[cfg(target_os = "linux")]
pub use linux::LinuxPlatform as NativePlatform;
#[cfg(target_os = "macos")]
pub use macos::MacosPlatform as NativePlatform;
#[cfg(target_os = "windows")]
pub use windows::WindowsPlatform as NativePlatform;

/// Abstraction over OS-specific operations: drives, file opening, and app detection.
/// Implement this trait (or use `MockPlatform`) to inject platform behaviour in tests.
pub trait PlatformBridge: Send + Sync {
    /// List drives/partitions visible to the OS.
    /// Linux returns both mounted and unmounted partitions via lsblk.
    /// macOS and Windows return mounted volumes via sysinfo.
    fn list_drives(&self) -> Result<Vec<DriveInfo>, String>;

    /// Mount a block device and return its mount point.
    /// Uses the OS-native mount mechanism (udisksctl/polkit on Linux, diskutil on macOS);
    /// no privilege-escalation prompt is shown by the app.
    fn mount_drive(&self, device: &str) -> Result<String, String>;

    /// Open `path` with the OS default application (xdg-open / open / start).
    fn open_file_default(&self, path: &str) -> Result<(), String>;

    /// Open `path` with a specific named application binary.
    fn open_file_with_app(&self, app: &str, path: &str) -> Result<(), String>;

    /// The string token that represents the system default in the player whitelist
    /// (e.g. "xdg-open" on Linux, "open" on macOS, "system-default" on Windows).
    fn system_default_token(&self) -> &'static str;

    /// Platform-specific media player candidates beyond the cross-platform ones
    /// (vlc, mpv). Each entry is (binary_name, display_label).
    fn platform_player_candidates(&self) -> &[(&'static str, &'static str)];

    /// Return true if the named application binary is available on PATH.
    fn is_app_installed(&self, app: &str) -> bool;
}
