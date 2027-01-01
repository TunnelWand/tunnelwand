/**
 * Maps a raw error (typically a Tauri IPC rejection) to a short, human-readable
 * message. Falls back to a generic message instead of leaking raw Rust/IPC
 * error text into the UI. The original error is always logged to the console.
 */
export function friendlyError(e: unknown, fallback = 'Something went wrong. Please try again.'): string {
  console.error(e);

  const raw = String(e instanceof Error ? e.message : e)
    .replace(/^Error:\s*/i, '')
    .trim();

  const lower = raw.toLowerCase();

  const patterns: Array<[RegExp, string]> = [
    [/file not found|no such file|not found on disk/, 'File not found. It may be on an unmounted drive or was moved.'],
    [/permission denied|access denied/, "Permission denied. Check the app's file access permissions."],
    [/network|connection refused|econnrefused|failed to fetch/, 'Connection lost. Check your network and try again.'],
    [/timed? ?out/, 'The request timed out. Please try again.'],
    [/invalid (pin|password|credential)|incorrect (pin|password)|unauthorized/, 'Incorrect PIN or credentials.'],
    [/already exists|duplicate/, 'That already exists.'],
    [/disk (full|space)|no space left/, 'Not enough disk space.'],
  ];

  for (const [pattern, message] of patterns) {
    if (pattern.test(lower)) return message;
  }

  // Keep short, non-technical raw messages (no stack traces / error codes) as-is.
  if (raw.length > 0 && raw.length < 80 && !/^\w+error|0x[0-9a-f]+|at \w+:\d+/i.test(raw)) {
    return raw;
  }

  return fallback;
}
