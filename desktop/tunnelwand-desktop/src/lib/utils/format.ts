/**
 * Canonical formatting helpers shared across the desktop app.
 *
 * These consolidate ~7 near-duplicate `formatBytes`/`formatSize` and ~6
 * duplicate date/duration helpers that were previously redefined locally in
 * many route files.
 */

/** Human-readable byte size, e.g. `formatBytes(1536)` -> `"1.5 KB"`. */
export function formatBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const val = bytes / Math.pow(1024, i);
  return `${val < 10 ? val.toFixed(1) : Math.round(val)} ${units[i]}`;
}

/**
 * Duration as `"1h 23m"` / `"5m"`, or with seconds included as `"5m 3s"`
 * when `withSeconds` is true and there are no whole hours.
 */
export function formatDuration(secs: number | null | undefined, withSeconds = false): string {
  if (secs == null || !Number.isFinite(secs) || secs < 0) return '—';
  const total = Math.floor(secs);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) return `${h}h ${m}m`;
  if (withSeconds) return `${m}m ${s}s`;
  return `${m}m`;
}

/**
 * A timestamp from the Rust backend as a Date. SQLite writes UTC with no zone
 * ("2026-12-31 17:20:00"), which `new Date` would read as local time.
 */
export function parseUtc(value: string): Date {
  if (!value.includes(':')) return new Date(value);
  return new Date(/Z|[+-]\d\d:?\d\d$/.test(value) ? value : value.trim().replace(' ', 'T') + 'Z');
}

/** When a file changed, e.g. "5 Jan", with the year only for another year. */
export function formatChanged(value: string | null, now = new Date()): string {
  if (!value) return '';
  const d = parseUtc(value);
  if (Number.isNaN(d.getTime())) return value;
  const year = d.getFullYear() === now.getFullYear() ? undefined : 'numeric';
  return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year });
}

/** Absolute date, e.g. `"Jan 5, 2026"`. Treats a bare date string as UTC. */
export function formatDate(value: string | null | undefined): string {
  if (!value) return '—';
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return '—';
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
}

/**
 * Relative time, e.g. `"Just now"`, `"5m ago"`, `"3h ago"`, `"2 days ago"`.
 * Timestamps from the Rust backend are naive UTC strings with no `Z`
 * suffix, so callers passing those should append `'Z'` before calling this.
 */
export function formatRelativeTime(value: string): string {
  const d = new Date(value);
  const diffMs = Date.now() - d.getTime();
  const diffMin = Math.floor(diffMs / 60000);
  if (diffMin < 1) return 'Just now';
  if (diffMin < 60) return `${diffMin}m ago`;
  const diffHrs = Math.floor(diffMin / 60);
  if (diffHrs < 24) return `${diffHrs}h ago`;
  const diffDays = Math.floor(diffHrs / 24);
  if (diffDays === 1) return 'Yesterday';
  return `${diffDays} days ago`;
}
