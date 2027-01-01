use crate::features::settings::domain::Settings;
use std::path::{Path, PathBuf};

/// Must match `identifier` in `tauri.conf.json`. Duplicated here rather than
/// read from a Tauri `AppHandle` because `Settings::load()` runs from
/// `AppState::new()`, before the Tauri `App` (and therefore its
/// `app.path().app_data_dir()` resolver) exists -- see call site in
/// `state.rs`. This mirrors Tauri's own formula for that resolver exactly
/// (`dirs::data_dir().join(identifier)`, see `PathResolver::app_data_dir` in
/// the `tauri` crate), so settings.json ends up in the very same directory
/// the database, TLS key, and thumbnails already live in.
const APP_IDENTIFIER: &str = "com.tunnelwand.desktop";

const SETTINGS_FILE: &str = "settings.json";

/// The user's data and config directories.
#[cfg(not(test))]
fn os_dirs() -> (PathBuf, PathBuf) {
    let here = || PathBuf::from(".");
    (
        dirs::data_dir().unwrap_or_else(here),
        dirs::config_dir().unwrap_or_else(here),
    )
}

/// Tests get throwaway directories, one pair per test thread, so that no test
/// can read or write the real settings.
#[cfg(test)]
fn os_dirs() -> (PathBuf, PathBuf) {
    thread_local! {
        static ROOT: tempfile::TempDir = tempfile::tempdir().expect("temp dir");
    }
    ROOT.with(|root| (root.path().join("data"), root.path().join("config")))
}

impl Settings {
    /// Directory Tauri's `app.path().app_data_dir()` resolves to, computed
    /// independently since the `AppHandle` is not available this early (see
    /// `APP_IDENTIFIER`'s doc comment).
    fn app_data_dir() -> PathBuf {
        os_dirs().0.join(APP_IDENTIFIER)
    }

    pub fn config_path() -> PathBuf {
        Self::app_data_dir().join(SETTINGS_FILE)
    }

    /// Where settings.json lived before it moved under `app_data_dir`
    /// alongside the database/TLS key/thumbnails. Kept only as a read-only,
    /// one-time migration source -- see `load_from`.
    fn legacy_config_path() -> PathBuf {
        os_dirs()
            .1
            .join("tunnelwand")
            .join(SETTINGS_FILE)
    }

    pub fn load() -> Self {
        Self::load_from(&Self::config_path(), &Self::legacy_config_path())
    }

    /// Core of `load()`, taking explicit paths so it's testable without
    /// touching real OS directories.
    ///
    /// Reads `path`; if it doesn't exist but `legacy_path` does (a settings
    /// file from before the move to `app_data_dir`), reads that instead,
    /// writes its contents to `path` so this is a one-time migration, and
    /// returns it. The legacy file is left in place untouched -- not
    /// deleted -- as a silent, harmless fallback.
    ///
    /// A file that exists but cannot be read gives defaults marked
    /// `unreadable`: they hold no PIN, but the app must not treat that as
    /// "no PIN was set".
    fn load_from(path: &Path, legacy_path: &Path) -> Self {
        match Self::read_file(path) {
            Ok(Some(settings)) => return settings,
            Ok(None) => {}
            Err(e) => return Self::unreadable(path, &e),
        }

        let settings = match Self::read_file(legacy_path) {
            Ok(Some(settings)) => settings,
            Ok(None) => return Self::default(),
            Err(e) => return Self::unreadable(legacy_path, &e),
        };

        if let Err(e) = settings.save_to(path) {
            tracing::error!("Could not move the settings file: {e}");
        }
        settings
    }

    /// Keeps a copy of the file for repair and locks the app.
    fn unreadable(path: &Path, error: &str) -> Self {
        let aside = path.with_extension("json.corrupt");
        tracing::error!("Settings file {} is unreadable: {error}", path.display());
        if let Err(e) = std::fs::copy(path, &aside) {
            tracing::error!("Could not copy the unreadable settings file: {e}");
        }
        Self {
            unreadable: true,
            ..Self::default()
        }
    }

    /// `Ok(None)` when there is no file.
    fn read_file(path: &Path) -> Result<Option<Self>, String> {
        let text = match std::fs::read_to_string(path) {
            Ok(text) => text,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(e.to_string()),
        };
        serde_json::from_str(&text)
            .map(Some)
            .map_err(|e| e.to_string())
    }

    pub fn save(&self) -> Result<(), String> {
        self.save_to(&Self::config_path())
    }

    /// Writes beside the file and renames over it, so a crash or a full disk
    /// cannot leave half a file (which would lock the app).
    fn save_to(&self, path: &Path) -> Result<(), String> {
        if self.unreadable {
            return Err("The settings file could not be read, so it was left as it is.".into());
        }
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent).map_err(|e| e.to_string())?;
            crate::shared::tls::restrict_dir_to_owner(parent);
        }
        let json = serde_json::to_string_pretty(self).map_err(|e| e.to_string())?;
        let staged = path.with_extension("json.tmp");
        std::fs::write(&staged, json).map_err(|e| e.to_string())?;
        std::fs::rename(&staged, path).map_err(|e| e.to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tempfile::tempdir;

    #[test]
    fn load_from_reads_the_new_location_when_present() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("new").join("settings.json");
        let legacy_path = dir.path().join("legacy").join("settings.json");

        std::fs::create_dir_all(path.parent().unwrap()).unwrap();
        let settings = Settings {
            server_name: "New Location".into(),
            ..Settings::default()
        };
        std::fs::write(&path, serde_json::to_string(&settings).unwrap()).unwrap();

        let loaded = Settings::load_from(&path, &legacy_path);
        assert_eq!(loaded.server_name, "New Location");
    }

    /// The exact scenario this migration exists for: nothing at the new
    /// app_data_dir-based path yet, but a file from before the move.
    #[test]
    fn load_from_falls_back_to_the_legacy_location_and_migrates_it() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("new").join("settings.json");
        let legacy_path = dir.path().join("legacy").join("settings.json");

        std::fs::create_dir_all(legacy_path.parent().unwrap()).unwrap();
        let settings = Settings {
            server_name: "Legacy Location".into(),
            server_port: 4242,
            ..Settings::default()
        };
        std::fs::write(&legacy_path, serde_json::to_string(&settings).unwrap()).unwrap();

        let loaded = Settings::load_from(&path, &legacy_path);
        assert_eq!(loaded.server_name, "Legacy Location");
        assert_eq!(loaded.server_port, 4242);

        // Migrated to the new location...
        assert!(
            path.exists(),
            "settings should have been copied to the new path"
        );
        let migrated: Settings =
            serde_json::from_str(&std::fs::read_to_string(&path).unwrap()).unwrap();
        assert_eq!(migrated.server_name, "Legacy Location");

        // ...without deleting the old file.
        assert!(
            legacy_path.exists(),
            "the legacy file must be left in place as a fallback"
        );
    }

    #[test]
    fn an_unreadable_settings_file_is_kept_aside() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("settings.json");
        std::fs::write(&path, "{ \"desktop_password_hash\": \"abc").unwrap();

        let loaded = Settings::load_from(&path, &dir.path().join("legacy.json"));

        assert!(loaded.unreadable);
        // Nothing may replace the file while its contents are unknown.
        assert!(loaded.save_to(&path).is_err());
        let aside = std::fs::read_to_string(dir.path().join("settings.json.corrupt")).unwrap();
        assert!(aside.contains("abc"));
    }

    #[test]
    fn an_unreadable_legacy_file_locks_too() {
        let dir = tempdir().unwrap();
        let legacy_path = dir.path().join("legacy.json");
        std::fs::write(&legacy_path, "not json").unwrap();

        let loaded = Settings::load_from(&dir.path().join("settings.json"), &legacy_path);

        assert!(loaded.unreadable);
        assert!(!dir.path().join("settings.json").exists());
    }

    /// The suite must never read or write the user's own settings.
    #[test]
    fn tests_do_not_use_the_real_directories() {
        for path in [Settings::config_path(), Settings::legacy_config_path()] {
            assert!(path.starts_with(std::env::temp_dir()), "{path:?}");
        }
    }

    #[test]
    fn a_failed_save_leaves_the_previous_file_whole() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("settings.json");
        std::fs::write(&path, "previous").unwrap();
        // The staging file cannot be written.
        std::fs::create_dir(dir.path().join("settings.json.tmp")).unwrap();

        assert!(Settings::default().save_to(&path).is_err());
        assert_eq!(std::fs::read_to_string(&path).unwrap(), "previous");
    }

    #[test]
    fn load_from_defaults_when_neither_location_has_a_file() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("new").join("settings.json");
        let legacy_path = dir.path().join("legacy").join("settings.json");

        let loaded = Settings::load_from(&path, &legacy_path);
        assert_eq!(loaded.server_name, Settings::default().server_name);
        assert!(!path.exists());
    }

    /// Once a settings.json exists at the new location, the legacy file (if
    /// still present from an earlier run) must not override it.
    #[test]
    fn load_from_prefers_the_new_location_even_if_legacy_also_exists() {
        let dir = tempdir().unwrap();
        let path = dir.path().join("new").join("settings.json");
        let legacy_path = dir.path().join("legacy").join("settings.json");

        std::fs::create_dir_all(path.parent().unwrap()).unwrap();
        std::fs::create_dir_all(legacy_path.parent().unwrap()).unwrap();
        std::fs::write(
            &path,
            serde_json::to_string(&Settings {
                server_name: "Current".into(),
                ..Settings::default()
            })
            .unwrap(),
        )
        .unwrap();
        std::fs::write(
            &legacy_path,
            serde_json::to_string(&Settings {
                server_name: "Stale".into(),
                ..Settings::default()
            })
            .unwrap(),
        )
        .unwrap();

        let loaded = Settings::load_from(&path, &legacy_path);
        assert_eq!(loaded.server_name, "Current");
    }

    #[test]
    fn config_path_lives_under_the_app_identifier_directory() {
        let path = Settings::config_path();
        assert!(
            path.ends_with(format!("{APP_IDENTIFIER}/settings.json")) || {
                // Windows path separator.
                path.to_string_lossy()
                    .ends_with(&format!("{APP_IDENTIFIER}\\settings.json"))
            }
        );
    }
}
