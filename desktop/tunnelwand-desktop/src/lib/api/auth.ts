import { invoke } from '@tauri-apps/api/core';

export interface PairingInfo {
  qr_base64: string;
  pairing_code: string;
  server_url: string;
  /** Always "https" — the desktop serves TLS. */
  scheme: string;
  /**
   * SHA-256 of this desktop's self-signed TLS certificate, in lowercase hex.
   * It travels inside the QR so the phone can pin it; shown in the UI mainly
   * so a user can compare it by eye when pairing manually.
   */
  cert_sha256: string;
}

export interface PairedDevice {
  id: number;
  device_id: string;
  device_name: string;
  ip_address: string | null;
  manufacturer: string | null;
  model: string | null;
  android_version: string | null;
  sdk_int: number | null;
  paired_at: string;
  last_seen_at: string;
  is_revoked: boolean;
  /** May approve a forgotten-PIN reset on this desktop. */
  can_recover: boolean;
}

export async function generatePairingQr(): Promise<PairingInfo> {
  return invoke('generate_pairing_qr');
}

export async function cancelPairingCodes(): Promise<void> {
  return invoke('cancel_pairing_codes');
}

export async function getLocalIp(): Promise<string> {
  return invoke('get_local_ip');
}

export async function listPairedDevices(): Promise<PairedDevice[]> {
  return invoke('list_paired_devices');
}

export async function removePairedDevice(deviceId: string): Promise<void> {
  return invoke('remove_paired_device', { deviceId });
}

export async function setDeviceRecoveryApproval(deviceId: string, allowed: boolean): Promise<void> {
  return invoke('set_device_recovery_approval', { deviceId, allowed });
}

export async function revokeAllDevices(): Promise<void> {
  return invoke('revoke_all_devices');
}

export async function deleteAllDevices(): Promise<void> {
  return invoke('delete_all_devices');
}
