import { invoke } from '@tauri-apps/api/core';

export interface Settings {
  server_name: string;
  server_port: number;
  video_folders: string[];
  auto_start_server: boolean;
  access_token_expiry_hours: number;
  totp_enabled: boolean;
  dark_mode: boolean;
  desktop_password_hash?: string | null;
  desktop_recovery_key_hash?: string | null;
  desktop_profile_name?: string | null;
}

export interface DesktopPasswordSetupResult {
  recovery_key: string;
}

export interface MobileRecoveryChallengeStatus {
  challenge_id: string;
  code: string;
  expires_at: number;
  approved: boolean;
  expired: boolean;
  approved_by_device_name: string | null;
}

/// @deprecated Database init now runs exactly once, from Rust's async setup
/// hook (see src-tauri/src/lib.rs), not over IPC from the frontend. Kept
/// only in case some other caller still depends on it; new code should use
/// `waitForDbReady` instead.
export async function initDatabase(dataDir: string): Promise<void> {
  return invoke('init_database', { dataDir });
}

/// Resolves once the database (initialized once in Rust on startup) is
/// ready. Replaces re-running `initDatabase` from the frontend, which used
/// to duplicate every CREATE TABLE / ALTER TABLE statement on every launch.
export async function waitForDbReady(): Promise<void> {
  return invoke('wait_for_db_ready');
}

export async function getSettings(): Promise<Settings> {
  return invoke('get_settings');
}

export async function saveSettings(settings: Settings): Promise<void> {
  return invoke('save_settings', { settings });
}

export async function addVideoFolder(folder: string): Promise<string[]> {
  return invoke('add_video_folder', { folder });
}

export async function removeVideoFolder(folder: string): Promise<string[]> {
  return invoke('remove_video_folder', { folder });
}

export async function hasDesktopPassword(): Promise<boolean> {
  return invoke('has_desktop_password');
}

/// The settings file that could not be read, if any. The app stays locked then.
export async function getUnreadableSettingsPath(): Promise<string | null> {
  return invoke('get_unreadable_settings_path');
}

export async function getDesktopProfileName(): Promise<string | null> {
  return invoke('get_desktop_profile_name');
}

export async function setDesktopPassword(
  password: string,
  name?: string,
  currentPassword?: string
): Promise<DesktopPasswordSetupResult> {
  return invoke('set_desktop_password', {
    password,
    name: name ?? null,
    currentPassword: currentPassword ?? null
  });
}

export async function verifyDesktopPassword(password: string): Promise<boolean> {
  return invoke('verify_desktop_password', { password });
}

export async function startMobileRecoveryChallenge(): Promise<MobileRecoveryChallengeStatus> {
  return invoke('start_mobile_recovery_challenge');
}

export async function getMobileRecoveryChallengeStatus(
  challengeId: string
): Promise<MobileRecoveryChallengeStatus> {
  return invoke('get_mobile_recovery_challenge_status', { challengeId });
}

export async function resetDesktopPasswordWithMobileApproval(
  challengeId: string,
  newPassword: string
): Promise<DesktopPasswordSetupResult> {
  return invoke('reset_desktop_password_with_mobile_approval', {
    challengeId,
    newPassword
  });
}

export async function resetDesktopPasswordWithRecoveryKey(
  recoveryKey: string,
  newPassword: string
): Promise<DesktopPasswordSetupResult> {
  return invoke('reset_desktop_password_with_recovery_key', {
    recoveryKey,
    newPassword
  });
}

export async function removeDesktopPassword(currentPassword: string): Promise<void> {
  return invoke('remove_desktop_password', { currentPassword });
}

export async function resetLocalAppProfile(): Promise<void> {
  return invoke('reset_local_app_profile');
}

export async function resetAppData(): Promise<void> {
  return invoke('reset_app_data');
}
