import type { PairedDevice } from '$lib/api/auth';

/**
 * A paired device counts as "online" if the desktop has heard from it within
 * this many seconds. Mirrors the "Online now" threshold used by the
 * paired-devices last-seen indicator on the Pair screen, so every part of
 * the app agrees on what "currently connected" means.
 */
export const ONLINE_THRESHOLD_SECONDS = 60;

/**
 * Whether a paired device should be treated as currently connected, based on
 * how recently it was last seen. A revoked device is never online.
 */
export function isDeviceOnline(device: Pick<PairedDevice, 'last_seen_at' | 'is_revoked'>): boolean {
  if (device.is_revoked) return false;

  const lastSeen = new Date(device.last_seen_at + 'Z');
  const secondsSinceLastSeen = (Date.now() - lastSeen.getTime()) / 1000;

  return secondsSinceLastSeen < ONLINE_THRESHOLD_SECONDS;
}
