use crate::features::settings::domain::{
    DesktopRecoveryChallenge, DesktopRecoveryChallengeStatus, Settings,
};
use crate::state::AppState;
use argon2::password_hash::{PasswordHash, PasswordHasher, PasswordVerifier, SaltString};
use argon2::Argon2;
use rand::RngCore;
use serde::Serialize;
use sha2::{Digest, Sha256};
use std::path::Path;
use std::sync::Arc;

#[derive(Debug, Clone, Serialize)]
pub struct DesktopPasswordSetupResult {
    pub recovery_key: String,
}

const MOBILE_RECOVERY_CHALLENGE_TTL_SECONDS: i64 = 300;

fn legacy_sha256_hash(secret: &str) -> String {
    let mut hasher = Sha256::new();
    hasher.update(secret.as_bytes());
    hex::encode(hasher.finalize())
}

fn argon2_hash_secret(secret: &str) -> Result<String, String> {
    let mut salt_bytes = [0u8; 16];
    rand::rngs::OsRng.fill_bytes(&mut salt_bytes);
    let salt = SaltString::encode_b64(&salt_bytes).map_err(|e| e.to_string())?;
    Argon2::default()
        .hash_password(secret.as_bytes(), &salt)
        .map(|hash| hash.to_string())
        .map_err(|e| e.to_string())
}

fn verify_secret_hash(stored_hash: &str, secret: &str) -> Result<(bool, Option<String>), String> {
    if let Ok(parsed_hash) = PasswordHash::new(stored_hash) {
        let verified = Argon2::default()
            .verify_password(secret.as_bytes(), &parsed_hash)
            .is_ok();
        return Ok((verified, None));
    }

    let verified = stored_hash == legacy_sha256_hash(secret);
    if verified {
        return Ok((true, Some(argon2_hash_secret(secret)?)));
    }
    Ok((false, None))
}

fn generate_recovery_key() -> String {
    let mut bytes = [0u8; 16];
    rand::rngs::OsRng.fill_bytes(&mut bytes);
    let encoded = hex::encode(bytes).to_uppercase();
    let groups = encoded
        .as_bytes()
        .chunks(4)
        .map(|chunk| std::str::from_utf8(chunk).unwrap_or_default())
        .collect::<Vec<_>>()
        .join("-");
    format!("TW-{}", groups)
}

fn generate_short_code() -> String {
    let value = rand::rngs::OsRng.next_u32() % 1_000_000;
    format!("{:06}", value)
}

fn normalize_recovery_key(recovery_key: &str) -> String {
    recovery_key
        .chars()
        .filter(|c| c.is_ascii_alphanumeric())
        .collect::<String>()
        .to_uppercase()
}

fn validate_new_password(password: &str) -> Result<(), String> {
    if password.len() != 6 || !password.chars().all(|c| c.is_ascii_digit()) {
        return Err("PIN must be exactly 6 digits.".to_string());
    }
    Ok(())
}

fn build_password_setup(password: &str) -> Result<(String, String, String), String> {
    validate_new_password(password)?;
    let password_hash = argon2_hash_secret(password)?;
    let recovery_key = generate_recovery_key();
    let recovery_hash = argon2_hash_secret(&normalize_recovery_key(&recovery_key))?;
    Ok((password_hash, recovery_key, recovery_hash))
}

fn challenge_status(challenge: &DesktopRecoveryChallenge, now: i64) -> DesktopRecoveryChallengeStatus {
    DesktopRecoveryChallengeStatus {
        challenge_id: challenge.id.clone(),
        code: challenge.code.clone(),
        expires_at: challenge.expires_at,
        approved: challenge.approved_by_device_id.is_some(),
        expired: now >= challenge.expires_at,
        approved_by_device_name: challenge.approved_by_device_name.clone(),
    }
}

/// The lock changes only through the PIN commands. A settings page holds a
/// copy that may predate a PIN change and must not write it back.
fn keep_lock_fields(mut incoming: Settings, current: &Settings) -> Settings {
    incoming.desktop_password_hash = current.desktop_password_hash.clone();
    incoming.desktop_recovery_key_hash = current.desktop_recovery_key_hash.clone();
    incoming.desktop_profile_name = current.desktop_profile_name.clone();
    incoming.pin_failures = current.pin_failures;
    incoming.unreadable = current.unreadable;
    incoming
}

/// Wrong PINs allowed before attempts are paused.
const PIN_FREE_ATTEMPTS: u32 = 5;
const PIN_FIRST_LOCKOUT_SECS: u64 = 60;
const PIN_MAX_LOCKOUT_SECS: u64 = 3600;

/// How long to pause after `failures` wrong PINs: doubling, up to an hour.
fn lockout_secs(failures: u32) -> Option<u64> {
    let over = failures.checked_sub(PIN_FREE_ATTEMPTS)?;
    Some((PIN_FIRST_LOCKOUT_SECS << over.min(10)).min(PIN_MAX_LOCKOUT_SECS))
}

/// Counts wrong PIN entries. Six digits fall quickly to unlimited guessing.
#[derive(Default)]
pub struct PinGuard {
    locked_until: Option<std::time::Instant>,
    /// Whether a pause carried over from before a restart has been applied.
    resumed: bool,
}

impl PinGuard {
    /// Checks `pin` against the stored PIN. `failures` is updated in place.
    fn check(
        &mut self,
        stored_hash: &str,
        failures: &mut u32,
        pin: &str,
    ) -> Result<(bool, Option<String>), String> {
        let now = std::time::Instant::now();
        let pause = |failures| lockout_secs(failures).map(|s| now + std::time::Duration::from_secs(s));
        if !std::mem::replace(&mut self.resumed, true) {
            self.locked_until = pause(*failures);
        }
        if let Some(until) = self.locked_until.filter(|until| now < *until) {
            return Err(format!(
                "Too many wrong PINs. Try again in {} seconds.",
                (until - now).as_secs() + 1
            ));
        }
        let result = verify_secret_hash(stored_hash, pin)?;
        if result.0 {
            *failures = 0;
            self.locked_until = None;
        } else {
            *failures += 1;
            self.locked_until = pause(*failures);
        }
        Ok(result)
    }
}

/// Checks a PIN, remembers the failure count and records wrong attempts.
async fn check_pin(state: &AppState, pin: &str) -> Result<(bool, Option<String>), String> {
    let mut guard = state.pin_guard.lock().await;
    let mut settings = state.settings.write().await;
    let Some(stored) = settings.desktop_password_hash.clone() else {
        return Ok((false, None));
    };
    let mut failures = settings.pin_failures;
    let result = guard.check(&stored, &mut failures, pin)?;
    if failures != settings.pin_failures {
        settings.pin_failures = failures;
        settings.save()?;
    }
    if !result.0 {
        if let Some(db) = state.database.read().await.as_ref() {
            let _ = crate::features::auditlog::service::log_audit_event(
                &db.pool,
                "pin_failed",
                "Wrong desktop PIN",
                "warning",
                None,
                None,
                None,
                None,
            )
            .await;
        }
    }
    Ok(result)
}

/// Changing or removing an existing PIN needs that PIN: an unlocked window
/// left unattended must not let someone else take over the lock.
async fn require_current_pin(state: &AppState, current: Option<&str>) -> Result<(), String> {
    {
        let settings = state.settings.read().await;
        if settings.unreadable {
            return Err("The settings file could not be read, so the PIN cannot be changed.".into());
        }
        if settings.desktop_password_hash.is_none() {
            return Ok(());
        }
    }
    if check_pin(state, current.unwrap_or_default()).await?.0 {
        Ok(())
    } else {
        Err("Current PIN is incorrect.".to_string())
    }
}

#[tauri::command]
pub async fn get_settings(state: tauri::State<'_, Arc<AppState>>) -> Result<Settings, String> {
    let settings = state.settings.read().await;
    // The page has no use for the hashes.
    Ok(Settings {
        desktop_password_hash: None,
        desktop_recovery_key_hash: None,
        ..settings.clone()
    })
}

#[tauri::command]
pub async fn save_settings(
    state: tauri::State<'_, Arc<AppState>>,
    settings: Settings,
) -> Result<(), String> {
    let mut current = state.settings.write().await;
    let settings = keep_lock_fields(settings, &current);
    settings.save()?;
    *current = settings;
    Ok(())
}

#[tauri::command]
pub async fn add_video_folder(
    state: tauri::State<'_, Arc<AppState>>,
    folder: String,
) -> Result<Vec<String>, String> {
    let mut settings = state.settings.write().await;
    let new_path = Path::new(&folder);

    // Reject if the new folder is a subfolder of an existing library folder
    for existing in &settings.video_folders {
        let existing_path = Path::new(existing);
        if new_path.starts_with(existing_path) && new_path != existing_path {
            return Err(format!("Already covered by parent folder: {}", existing));
        }
    }

    if !settings.video_folders.contains(&folder) {
        // Remove any existing folders that are subfolders of the new one
        settings.video_folders.retain(|existing| {
            let existing_path = Path::new(existing);
            !existing_path.starts_with(new_path) || existing_path == new_path
        });

        settings.video_folders.push(folder);
        settings.save()?;
    }
    Ok(settings.video_folders.clone())
}

#[tauri::command]
pub async fn remove_video_folder(
    state: tauri::State<'_, Arc<AppState>>,
    folder: String,
) -> Result<Vec<String>, String> {
    let mut settings = state.settings.write().await;
    settings.video_folders.retain(|f| f != &folder);
    settings.save()?;
    Ok(settings.video_folders.clone())
}

/// The path of a settings file that could not be read, if there is one.
#[tauri::command]
pub async fn get_unreadable_settings_path(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Option<String>, String> {
    let unreadable = state.settings.read().await.unreadable;
    Ok(unreadable.then(|| Settings::config_path().display().to_string()))
}

/// Whether opening the app needs a PIN.
fn is_locked(settings: &Settings) -> bool {
    settings.unreadable || settings.desktop_password_hash.is_some()
}

/// Returns true if a desktop password has been set.
#[tauri::command]
pub async fn has_desktop_password(state: tauri::State<'_, Arc<AppState>>) -> Result<bool, String> {
    let settings = state.settings.read().await;
    Ok(is_locked(&settings))
}

/// Returns the display name shown above the PIN unlock screen, if one was set.
#[tauri::command]
pub async fn get_desktop_profile_name(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<Option<String>, String> {
    let settings = state.settings.read().await;
    Ok(settings.desktop_profile_name.clone())
}

/// Set (or change) the desktop login PIN and issue a fresh recovery key. An optional
/// display name is stored when provided; passing `None` keeps any existing name.
#[tauri::command]
pub async fn set_desktop_password(
    state: tauri::State<'_, Arc<AppState>>,
    password: String,
    name: Option<String>,
    current_password: Option<String>,
) -> Result<DesktopPasswordSetupResult, String> {
    require_current_pin(&state, current_password.as_deref()).await?;
    let (password_hash, recovery_key, recovery_hash) = build_password_setup(&password)?;
    let mut settings = state.settings.write().await;
    settings.desktop_password_hash = Some(password_hash);
    settings.pin_failures = 0;
    settings.desktop_recovery_key_hash = Some(recovery_hash);
    if let Some(name) = name {
        let trimmed = name.trim();
        settings.desktop_profile_name = if trimmed.is_empty() {
            None
        } else {
            Some(trimmed.to_string())
        };
    }
    settings.save()?;
    Ok(DesktopPasswordSetupResult { recovery_key })
}

/// Verify a password attempt. Returns true on match.
#[tauri::command]
pub async fn verify_desktop_password(
    state: tauri::State<'_, Arc<AppState>>,
    password: String,
) -> Result<bool, String> {
    let (verified, upgraded_hash) = check_pin(&state, &password).await?;
    if let Some(upgraded_hash) = upgraded_hash {
        let mut settings = state.settings.write().await;
        settings.desktop_password_hash = Some(upgraded_hash);
        settings.save()?;
    }
    Ok(verified)
}

#[tauri::command]
pub async fn start_mobile_recovery_challenge(
    state: tauri::State<'_, Arc<AppState>>,
) -> Result<DesktopRecoveryChallengeStatus, String> {
    let settings = state.settings.read().await;
    if settings.desktop_password_hash.is_none() {
        return Err("No desktop password is set.".to_string());
    }
    drop(settings);

    let now = chrono::Utc::now().timestamp();
    let challenge = DesktopRecoveryChallenge {
        id: uuid::Uuid::new_v4().to_string(),
        code: generate_short_code(),
        expires_at: now + MOBILE_RECOVERY_CHALLENGE_TTL_SECONDS,
        approved_by_device_id: None,
        approved_by_device_name: None,
        consumed: false,
    };
    let status = challenge_status(&challenge, now);

    let mut challenges = state.desktop_recovery_challenges.write().await;
    challenges.retain(|item| !item.consumed && item.expires_at > now);
    challenges.push(challenge);
    Ok(status)
}

#[tauri::command]
pub async fn get_mobile_recovery_challenge_status(
    state: tauri::State<'_, Arc<AppState>>,
    challenge_id: String,
) -> Result<DesktopRecoveryChallengeStatus, String> {
    let now = chrono::Utc::now().timestamp();
    let challenges = state.desktop_recovery_challenges.read().await;
    let challenge = challenges
        .iter()
        .find(|item| item.id == challenge_id)
        .ok_or_else(|| "Recovery request was not found.".to_string())?;
    Ok(challenge_status(challenge, now))
}

/// Uses up an approved recovery request and returns the new credentials. The PIN
/// is checked first, so a mistyped one does not cost the phone's approval.
async fn consume_recovery_approval(
    state: &AppState,
    challenge_id: &str,
    new_password: &str,
) -> Result<(String, String, String), String> {
    let setup = build_password_setup(new_password)?;
    let now = chrono::Utc::now().timestamp();
    let mut challenges = state.desktop_recovery_challenges.write().await;
    let challenge = challenges
        .iter_mut()
        .find(|item| item.id == challenge_id)
        .ok_or_else(|| "Recovery request was not found.".to_string())?;
    if challenge.consumed {
        return Err("Recovery request has already been used.".to_string());
    }
    if now >= challenge.expires_at {
        return Err("Recovery request expired.".to_string());
    }
    if challenge.approved_by_device_id.is_none() {
        return Err("Recovery request has not been approved yet.".to_string());
    }
    challenge.consumed = true;
    Ok(setup)
}

#[tauri::command]
pub async fn reset_desktop_password_with_mobile_approval(
    state: tauri::State<'_, Arc<AppState>>,
    challenge_id: String,
    new_password: String,
) -> Result<DesktopPasswordSetupResult, String> {
    let (password_hash, next_recovery_key, next_recovery_hash) =
        consume_recovery_approval(&state, &challenge_id, &new_password).await?;
    let mut settings = state.settings.write().await;
    settings.desktop_password_hash = Some(password_hash);
    settings.pin_failures = 0;
    settings.desktop_recovery_key_hash = Some(next_recovery_hash);
    settings.save()?;

    Ok(DesktopPasswordSetupResult {
        recovery_key: next_recovery_key,
    })
}

/// Reset the desktop password with a saved recovery key. The used key is rotated.
#[tauri::command]
pub async fn reset_desktop_password_with_recovery_key(
    state: tauri::State<'_, Arc<AppState>>,
    recovery_key: String,
    new_password: String,
) -> Result<DesktopPasswordSetupResult, String> {
    let normalized_key = normalize_recovery_key(&recovery_key);
    if normalized_key.len() < 16 {
        return Err("Recovery key is invalid.".to_string());
    }

    let mut settings = state.settings.write().await;
    let stored_recovery_hash = settings
        .desktop_recovery_key_hash
        .clone()
        .ok_or_else(|| "No recovery key is available for this desktop password.".to_string())?;

    let (verified, upgraded_hash) = verify_secret_hash(&stored_recovery_hash, &normalized_key)?;
    if !verified {
        return Err("Recovery key is incorrect.".to_string());
    }

    let (password_hash, next_recovery_key, next_recovery_hash) =
        build_password_setup(&new_password)?;
    settings.desktop_password_hash = Some(password_hash);
    settings.pin_failures = 0;
    settings.desktop_recovery_key_hash = Some(next_recovery_hash);
    if upgraded_hash.is_some() {
        tracing::info!("Desktop recovery key hash upgraded to Argon2id before rotation");
    }
    settings.save()?;

    Ok(DesktopPasswordSetupResult {
        recovery_key: next_recovery_key,
    })
}

/// Remove the desktop password (disable login gate).
#[tauri::command]
pub async fn remove_desktop_password(
    state: tauri::State<'_, Arc<AppState>>,
    current_password: Option<String>,
) -> Result<(), String> {
    require_current_pin(&state, current_password.as_deref()).await?;
    let mut settings = state.settings.write().await;
    settings.desktop_password_hash = None;
    settings.desktop_recovery_key_hash = None;
    settings.desktop_profile_name = None;
    settings.save()
}

/// Destructive fallback for a forgotten desktop password. Resets settings, clears local user data,
/// revokes paired devices, and disables the login gate.
#[tauri::command]
pub async fn reset_local_app_profile(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    // Wipe first. If anything fails the PIN stays, so a failed reset never
    // leaves the data behind an open door.
    wipe_profile_data(state.inner()).await?;

    // Rotate the PASETO signing key: this is a full local-profile reset, so
    // every existing access/refresh token should stop validating immediately
    // rather than remaining live under the old identity.
    let data_dir = state.data_dir.read().await.clone().ok_or("Database not initialized")?;
    let new_key = crate::features::server::commands::rotate_paseto_key(&data_dir)?;
    *state.paseto_key.write().await = new_key;

    let mut settings = state.settings.write().await;
    *settings = Settings::default();
    settings.save()
}

/// Wipe all user-generated data: history, favorites, audit log, chat, clips,
/// scans, downloads, shared files, and revoke all paired devices + refresh
/// tokens. Does NOT delete the video library index or settings.
#[tauri::command]
pub async fn reset_app_data(state: tauri::State<'_, Arc<AppState>>) -> Result<(), String> {
    reset_user_data_tables(state.inner()).await
}

/// Everything about the previous owner, including what a data reset keeps:
/// the library index, thumbnails and the list of their devices.
pub(crate) async fn wipe_profile_data(state: &Arc<AppState>) -> Result<(), String> {
    reset_user_data_tables(state).await?;
    execute_all(
        state,
        &["DELETE FROM videos", "DELETE FROM paired_devices", "DELETE FROM refresh_tokens"],
    )
    .await?;
    remove_data_dirs(state, &["thumbnails"]).await
}

pub(crate) async fn reset_user_data_tables(state: &Arc<AppState>) -> Result<(), String> {
    execute_all(
        state,
        &[
            "DELETE FROM watch_history",
            "DELETE FROM device_favorites",
            "DELETE FROM favorites",
            "DELETE FROM audit_log",
            "DELETE FROM chat_messages",
            "DELETE FROM clips",
            "DELETE FROM documents",
            "DELETE FROM downloads",
            "DELETE FROM shared_files",
            "DELETE FROM playlists",
            "UPDATE paired_devices SET is_revoked = 1, can_recover = 0",
            "UPDATE refresh_tokens SET revoked = 1",
        ],
    )
    .await?;
    // Rooms live in memory and would outlive the rows.
    state.watch_sessions.write().await.clear();
    state.notifications.write().await.clear();
    remove_data_dirs(state, &["clips", "documents"]).await
}

async fn execute_all(state: &AppState, statements: &[&str]) -> Result<(), String> {
    let db_guard = state.database.read().await;
    let db = db_guard.as_ref().ok_or("Database not initialized")?;
    for sql in statements {
        sqlx::query(sql)
            .execute(&db.pool)
            .await
            .map_err(|e| format!("Reset failed ({sql}): {e}"))?;
    }
    Ok(())
}

async fn remove_data_dirs(state: &AppState, names: &[&str]) -> Result<(), String> {
    let Some(data_dir) = state.data_dir.read().await.clone() else {
        return Ok(());
    };
    for name in names {
        match std::fs::remove_dir_all(data_dir.join(name)) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => {
                return Err(format!("Reset failed (could not delete {name}): {e}"))
            }
            _ => {}
        }
    }
    Ok(())
}

#[cfg(test)]
mod command_tests {
    use super::*;

    #[tokio::test]
    async fn a_rejected_new_pin_keeps_the_phone_approval() {
        let state = AppState::new();
        state
            .desktop_recovery_challenges
            .write()
            .await
            .push(DesktopRecoveryChallenge {
                id: "c1".into(),
                code: "123456".into(),
                expires_at: chrono::Utc::now().timestamp() + 60,
                approved_by_device_id: Some("phone".into()),
                approved_by_device_name: None,
                consumed: false,
            });

        assert!(consume_recovery_approval(&state, "c1", "12").await.is_err());
        assert!(consume_recovery_approval(&state, "c1", "123456").await.is_ok());
        assert!(consume_recovery_approval(&state, "c1", "123456").await.is_err());
    }

    #[tokio::test]
    async fn unreadable_settings_stay_locked() {
        let state = AppState::new();
        state.settings.write().await.unreadable = true;

        assert!(is_locked(&*state.settings.read().await));
        assert!(require_current_pin(&state, None).await.is_err());
        assert!(!check_pin(&state, "123456").await.unwrap().0);
        // A settings page cannot clear the flag.
        let saved = keep_lock_fields(Settings::default(), &*state.settings.read().await);
        assert!(saved.unreadable);
        // Starting over is the way out.
        assert!(!is_locked(&Settings::default()));
    }

    #[test]
    fn pin_validation_requires_exactly_six_digits() {
        assert!(validate_new_password("123456").is_ok());
        assert!(validate_new_password("000000").is_ok());
        assert!(validate_new_password("12345").is_err()); // too short
        assert!(validate_new_password("1234567").is_err()); // too long
        assert!(validate_new_password("12345a").is_err()); // non-digit
        assert!(validate_new_password("abcdef").is_err()); // letters
        assert!(validate_new_password("").is_err());
    }

    #[test]
    fn recovery_key_normalization_ignores_spacing_and_case() {
        assert_eq!(
            normalize_recovery_key("tw-abcd ef12"),
            normalize_recovery_key("TW-ABCD-EF12")
        );
    }

    #[test]
    fn recovery_key_generation_has_expected_prefix_and_entropy_length() {
        let key = generate_recovery_key();
        assert!(key.starts_with("TW-"));
        assert_eq!(normalize_recovery_key(&key).len(), 34);
    }

    #[test]
    fn argon2_hash_verifies_and_legacy_hash_upgrades() {
        let hash = argon2_hash_secret("correct horse battery staple").unwrap();
        let (verified, upgraded) = verify_secret_hash(&hash, "correct horse battery staple").unwrap();
        assert!(verified);
        assert!(upgraded.is_none());

        let legacy = legacy_sha256_hash("old password");
        let (legacy_verified, upgraded) = verify_secret_hash(&legacy, "old password").unwrap();
        assert!(legacy_verified);
        assert!(upgraded.unwrap().starts_with("$argon2"));
    }

    /// F44.
    #[test]
    fn saving_settings_cannot_change_the_lock() {
        let current = Settings {
            desktop_password_hash: Some("new-pin".into()),
            desktop_recovery_key_hash: Some("new-key".into()),
            ..Settings::default()
        };
        // A page that loaded before the PIN was set.
        let saved = keep_lock_fields(Settings::default(), &current);
        assert_eq!(saved.desktop_password_hash.as_deref(), Some("new-pin"));
        assert_eq!(saved.desktop_recovery_key_hash.as_deref(), Some("new-key"));
    }

    /// F77.
    #[test]
    fn wrong_pins_are_paused_longer_each_time_and_across_restarts() {
        let hash = argon2_hash_secret("123456").unwrap();
        let mut guard = PinGuard::default();
        let mut failures = 0;
        for _ in 0..PIN_FREE_ATTEMPTS {
            assert!(!guard.check(&hash, &mut failures, "000000").unwrap().0);
        }
        // Even the right PIN waits out the pause, also after a restart.
        assert!(guard.check(&hash, &mut failures, "123456").is_err());
        assert!(PinGuard::default().check(&hash, &mut failures, "123456").is_err());
        assert_eq!(lockout_secs(PIN_FREE_ATTEMPTS + 1), Some(120));
        assert_eq!(lockout_secs(u32::MAX), Some(PIN_MAX_LOCKOUT_SECS));
    }
}
