import type { DriveInfo } from '$lib/api/media';

/**
 * The unconnected drive a missing Linux path is probably on, if that can be told.
 * Desktops name the mount folder after the drive's label; without a match, only
 * a single candidate is safe to offer.
 */
export function driveForPath(drives: DriveInfo[], path: string): DriveInfo | undefined {
  if (!['/mnt/', '/media/', '/run/media/'].some((p) => path.startsWith(p))) return undefined;
  const waiting = drives.filter((d) => !d.is_mounted);
  const folders = path.split('/').filter(Boolean);
  return waiting.find((d) => folders.includes(d.name)) ?? (waiting.length === 1 ? waiting[0] : undefined);
}
