# TunnelWand — Desktop Reference

> Rust + Tauri 2 + SvelteKit 2 (Svelte 5). The desktop app is the single hub/server in the system: it exposes a Tauri UI on the local machine and an HTTPS API for Android clients.

> **For what's planned see `ROADMAP.md`.** This doc describes the desktop app as it exists in code today; it intentionally does not list aspirational features.

See also: [Architecture](../architecture.md) · [Android](android.md)

---

## Tech Stack

| Component       | Technology                | Version  |
|-----------------|---------------------------|----------|
| Language        | Rust                      | 2021 ed. |
| App Framework   | Tauri                     | 2        |
| HTTPS Server    | Axum + axum-server        | 0.7      |
| Frontend        | SvelteKit 2 / Svelte 5 + TypeScript | 2.x / 5.x |
| Build Tool      | Vite                      | 6.x      |
| Styling         | Tailwind CSS              | 4        |
| Database        | SQLite (SQLx)             | 0.7      |
| Async Runtime   | Tokio                     | 1.35     |
| Auth tokens     | PASETO v4 (`pasetors`)    | 0.7      |
| Password hashing| Argon2id (`argon2`)       | 0.5      |
| QR Code         | qrcode + image            | 0.14 / 0.25 |
| TLS             | axum-server + rcgen + rustls | 0.7 / 0.13 / 0.23 |
| PDF             | printpdf                  | 0.7      |
| HTTP Client     | reqwest                   | 0.12     |
| System Info     | sysinfo                   | 0.33     |
| Hostname        | hostname                  | 0.4      |
| OS keyring      | keyring                   | 4.2      |

`pasetors` is the production auth-token library (PASETO v4 local), not JWT.

---

## Directory Structure

```
desktop/tunnelwand-desktop/
├── src/                                      # SvelteKit frontend
│   ├── lib/
│   │   ├── api/                              # Tauri/HTTP API client wrappers (one file per feature)
│   │   ├── components/                       # PageShell, Sidebar, shared cards and dialogs
│   │   ├── stores/                           # app.ts, async.svelte.ts, toast.ts, watchSession.svelte.ts
│   │   ├── utils/                            # formatting, search, errors and small helpers
│   │   └── nav.ts                            # Sections and tabs
│   └── routes/                               # SvelteKit pages (see list below)
├── src-tauri/                                # Rust backend (feature-modular)
│   ├── Cargo.toml
│   └── src/
│       ├── lib.rs                            # Tauri builder + invoke_handler registry
│       ├── main.rs                           # Entry point
│       ├── state.rs                          # AppState (shared kernel)
│       ├── error.rs                          # AppError
│       │
│       ├── features/                         # Each feature: domain/service/(handlers/commands)
│       │   ├── auth/                         # PASETO + pairing
│       │   ├── server/                       # HTTP server lifecycle + Axum router + rate limiter
│       │   ├── settings/                     # App settings, video folders, desktop password, recovery
│       │   ├── media/                        # File browse, drives, library scan, thumbnails
│       │   ├── device/                       # PairedDevice entity
│       │   ├── favorites/                    # Favorites CRUD
│       │   ├── history/                      # Watch history + continue-watching
│       │   ├── playlists/                    # Playlist CRUD + items + reorder
│       │   ├── auditlog/                     # Audit log entries
│       │   ├── notifications/                # In-memory notification list
│       │   ├── chat/                         # DB-backed chat messages + devices
│       │   ├── fileshare/                    # DB-backed shared file index
│       │   ├── clips/                        # ffmpeg -c copy clip jobs
│       │   ├── documents/                    # Scanned document library: upload/list/delete/merge-to-PDF
│       │   ├── downloads/                    # Download record CRUD
│       │   ├── watchtogether/                # In-memory watch sessions + REST + messages
│       │   └── platform/                     # NativePlatform trait impls (linux/macos/windows/mock)
│       │
│       └── shared/
│           ├── database.rs                   # SQLite pool + migrations
│           ├── network.rs                    # Local IP + port helpers
│           ├── qr.rs                         # QR PNG generation
│           ├── media_stream.rs               # HTTP byte-range streaming helper
│           ├── tls.rs                        # Self-signed TLS identity
│           ├── tools.rs                      # External-tool abstraction (locate/run ffmpeg, ffprobe, pdftoppm, LibreOffice, convert, OS plumbing) + `list_tools` command
│           ├── limits.rs                     # Connection, idle and stream limits for the LAN server
│           └── macros.rs
│       └── security_tests/                   # Security regression tests (test builds only)
├── package.json
├── svelte.config.js
├── vite.config.js
└── tsconfig.json
```

Per-feature layout:

- `domain.rs` — types
- `service.rs` — business logic (DB queries, file ops)
- `commands.rs` — `#[tauri::command]` wrappers
- `handlers.rs` — Axum HTTP handlers (only on features exposed via HTTP)

HTTP routes are all defined in `features/server/router.rs`.

---

## Tauri IPC Commands (registered in `lib.rs`)

All commands the SvelteKit frontend can invoke. Grouped by feature.

### Server
- `start_server`, `stop_server`, `get_server_status`
- `check_port_available`, `find_available_port`
- `init_database` (legacy IPC entry point; no longer called by the frontend, see "Startup" below)
- `wait_for_db_ready` — resolves once the one-time DB init spawned from the Tauri setup hook has completed
- `get_system_stats`

### Settings
- `get_settings`, `save_settings`
- `add_video_folder`, `remove_video_folder`
- `has_desktop_password`, `get_unreadable_settings_path`, `get_desktop_profile_name`, `set_desktop_password`, `verify_desktop_password`, `remove_desktop_password`
  - The desktop lock is a **6-digit numeric PIN** (validated as exactly 6 digits, Argon2id-hashed). `set_desktop_password` takes `password` plus an optional `name` (display name shown above the PIN on the unlock screen)
- `start_mobile_recovery_challenge`, `get_mobile_recovery_challenge_status`
- `reset_desktop_password_with_mobile_approval`, `reset_desktop_password_with_recovery_key`
- `reset_local_app_profile`, `reset_app_data`
  - Changing or removing a PIN requires `current_password`. After 5 wrong PINs attempts pause, doubling up to an hour (`pin_failures` in settings). `save_settings` cannot change the lock. A reset deletes scans and clip files as well as rows

### Auth & Pairing
- `google_authorize(client_id, nonce)` → `{code, code_verifier, redirect_uri}`, `cancel_google_authorize` — the browser half of Google sign-in for the cloud account (see "Cloud account session")
- `generate_pairing_qr`
- `list_paired_devices`, `remove_paired_device`, `revoke_all_devices`, `delete_all_devices`, `set_device_recovery_approval`, `cancel_pairing_codes`
- `get_local_ip`

### Media / Library
- `list_folder_contents`, `get_video_info`
- `list_drives`, `mount_drive`
- `list_library_contents`, `query_library`, `scan_library`
- `get_thumbnail`, `get_local_video_url`
- `open_with_player`, `list_video_players`
- `query_indexed_library`, `get_library_folders`, `get_subfolders`
- `get_most_viewed_videos` — ranks videos by distinct-device `watch_history` count; backs the Search page's "Most Viewed" empty-state shortcut list and its `sort_by: "Most Viewed"` result-sort toggle (implemented as a `sort_by` option on `query_indexed_library` itself, not a separate query)
- `get_dashboard_stats`, `get_recent_history`

### Favorites
- `list_favorites`, `add_favorite`, `remove_favorite`, `is_favorite`, `clear_favorites`

### History
- `get_full_history`, `get_continue_watching`
- `clear_history`, `delete_history_entry`, `record_watch_progress`

### Playlists
- `list_playlists`, `create_playlist`, `delete_playlist`, `rename_playlist`
- `get_playlist_items`, `add_to_playlist`, `remove_from_playlist`, `reorder_playlist`

### Audit Log
- `list_audit_log`, `clear_audit_log`

### Notifications (in-memory, no DB table)
- `list_notifications`, `mark_notifications_read`, `clear_notifications`

### Chat
- `list_chat_devices`, `get_chat_messages` (the newest `limit` messages, oldest first; default 50), `send_chat_message`

### File Share
- `list_shared_files`, `share_file`, `remove_shared_file`

### Clips
- `list_clips`, `create_clip` (ffmpeg `-c copy`; with a crop, re-encodes with libx264), `delete_clip`

### Documents
- `list_documents`, `delete_document`, `merge_documents` (desktop-UI-facing; phone traffic uses the `/api/v1/documents/*` HTTP handlers instead)

### Downloads
- `list_downloads`, `delete_download`

### Watch Together
- `list_watch_sessions`, `create_watch_session(name?, video_path?, host_only_control, max_participants?)`, `change_watch_video`, `join_session_by_code`, `leave_session`, `end_session`, `update_watch_playback`
- `create_watch_session` takes **no required arguments**: a room can be opened empty
  (status `idle`) and pointed at a video later. An omitted name falls back to the video's
  file name, then to `<host>'s room`.
- `change_watch_video(session_id, video_path, video_name?, duration_secs?)` is the desktop
  twin of `POST /syncplay/sessions/:id/video`. Host-only (checked against the `desktop`
  participant), broadcasts a `SessionUpdate`, and probes the duration with `ffprobe` when
  the caller does not supply one.
- `update_watch_playback(session_id, status, position_secs)` mutates the session **and** publishes a
  `SessionUpdate` on that session's broadcast channel, so devices connected over the playback-sync
  WebSocket see desktop-initiated play/pause/seek.

### External Tools
- `list_tools` — reports on every user-facing external binary the desktop shells out to (ffmpeg, ffprobe, pdftoppm, LibreOffice, ImageMagick's `convert`): `{name, found, path, version, install_hint}` per tool. `version` is the first line of a cheap `--version`-style probe when available; `install_hint` is only set when `found` is `false` (an OS-appropriate one-liner: `apt`/`brew` command, or a plain-text note on Windows). Backs Settings → "External tools". See `shared/tools.rs` below.

---

## Startup Sequence

Database initialization runs exactly once, in Rust: `lib.rs`'s Tauri `.setup()` hook
spawns `features::server::commands::init_database_at_path` via `tauri::async_runtime::spawn`
(not `block_on`, so it never stalls window creation/show). It opens/creates the SQLite
database, loads-or-generates the PASETO key (OS keyring, see "Auth Model"), and then flips
`AppState.db_ready_tx` (a `tokio::sync::watch<bool>`). The frontend's mount sequence
(`+layout.svelte`) calls `wait_for_db_ready` and awaits it instead of re-invoking database
init itself — the old code path had the frontend call `init_database` a second time over
IPC on every launch, re-running every `CREATE TABLE IF NOT EXISTS` / speculative `ALTER
TABLE` statement for nothing. `init_database` is kept as a command for compatibility but is
no longer called by the frontend.

---

## HTTPS API (Axum, on `features/server/router.rs`)

The server listens on the configured port (default 3030) over **HTTPS only**, with a self-signed certificate generated on first run (`shared/tls.rs`); Android pins its SHA-256 fingerprint, which it gets from the pairing QR. (`serve_http_server` is a plaintext variant used only by in-process tests.)

### Public (no auth)
| Method | Path                       | Handler         |
|--------|----------------------------|-----------------|
| GET    | `/health`                  | `health_handler` — liveness only: `{"status":"healthy","app":"TunnelWand"}` |
| POST   | `/api/v1/auth/pair`        | exchange pairing code → PASETO access + refresh token |
| POST   | `/api/v1/auth/refresh`     | refresh PASETO via refresh token |
| POST   | `/api/v1/auth/revoke`      | revoke refresh token |
| GET    | `/api/v1/auth/pair-code`   | **debug builds only**, loopback only: mint a pairing code for automated tests |

### Protected (PASETO bearer via `AuthenticatedDevice` extractor)

- `POST /api/v1/auth/device-name` — rename this device

Media / browse:
- `GET  /api/v1/browse` — folder browse
- `GET  /api/v1/videos` — list the shared `videos` table (id/path/name/size/mime_type/media_type/duration_secs/thumbnail_path/modified_at), filtered to currently-allowed roots (`features/media/handlers.rs::videos_list_handler` → `features/media/service.rs::list_all_videos`). Backs the Android Library tab's primary (indexed) view; see `android.md`.
- `GET  /api/v1/videos/search?q=<term>` — recursive, case-insensitive filename substring search over the configured library roots (`features/media/handlers.rs::search_handler`)
- `GET  /api/v1/videos/:id` — video metadata: duration/resolution/codec/subtitle tracks/chapter markers. `:id` is the URL-encoded absolute file path (not a DB id), same convention as `/video/*file_path` and `/thumbnail?path=`. Backed by a single `ffprobe -show_format -show_streams -show_chapters` shell-out (`features/media/handlers.rs::video_info_handler` → `features/media/service.rs::probe_video_metadata`); degrades to zero/empty fields rather than failing if ffprobe is missing or errors.
- `GET  /api/v1/video/*file_path` — byte-range video stream
- `GET  /api/v1/thumbnail`

History:
- `GET    /api/v1/history`
- `GET    /api/v1/history/recent`
- `GET    /api/v1/history/continue`
- `GET    /api/v1/history/progress?path=` — this device's saved entry for one video (`{"entry": ... | null}`), which the Android player resumes from (`features/history/handlers.rs::history_video_progress_handler` → `service::get_video_history`)
- `POST   /api/v1/history/progress?path=`
- `DELETE /api/v1/history/:id`

Favorites:
- `GET    /api/v1/favorites`
- `POST   /api/v1/favorites`
- `DELETE /api/v1/favorites`
- `GET    /api/v1/favorites/status`

SyncPlay (Watch Together):
- `GET  /api/v1/syncplay/sessions`
- `POST /api/v1/syncplay/sessions`
- `GET  /api/v1/syncplay/sessions/:id`
- `POST /api/v1/syncplay/sessions/:id/leave`
- `GET  /api/v1/syncplay/sessions/:id/messages`
- `POST /api/v1/syncplay/sessions/:id/messages`
- `POST /api/v1/syncplay/join`
- `GET  /api/v1/syncplay/devices`
- `POST /api/v1/syncplay/sessions/:id/video` (host-only: repoint session at a new video; position resets to 0 and status to `live`)
- `POST /api/v1/syncplay/sessions/:id/control` (host-only: toggle host-only playback control)
- `GET  /api/v1/syncplay/sessions/:id/qr`
- `WS   /api/v1/syncplay/sessions/:id/ws` (playback sync; bearer header, `?token=` fallback; see architecture.md)

System:
- `GET  /api/v1/system/stats` — CPU usage and memory used/total
- `GET  /api/v1/auditlog`
- `GET`/`DELETE /api/v1/notifications`, `POST /api/v1/notifications/read`
- `GET  /api/v1/downloads`; `DELETE /api/v1/downloads/:id` answers 403 to phones

Clips:
- `GET`/`POST /api/v1/clips`
- `DELETE /api/v1/clips/:id`
- `GET  /api/v1/clips/:id/stream`

Documents (scanned document library — upload/list/delete/merge-to-PDF):
- `POST   /api/v1/documents/upload` — multipart, one scanned page (JPEG) per call
- `GET    /api/v1/documents/list`
- `DELETE /api/v1/documents/:id`
- `POST   /api/v1/documents/merge` — body `{document_ids: [...], title}`, merges source pages into one multi-page PDF (`printpdf`), async via `tokio::spawn` with `status` `processing → completed/failed`

Recovery (desktop PIN recovery; only devices allowed on the desktop to approve PIN resets):
- `GET  /api/v1/recovery/challenges`
- `POST /api/v1/recovery/approve`

Chat:
- `GET  /api/v1/chat/devices`
- `GET  /api/v1/chat/messages`
- `POST /api/v1/chat/send`
- `GET  /api/v1/chat/ws` — WebSocket (currently an echo loop)

Limits: request bodies are capped at 2 MB (25 MB for document upload) and requests time out after 30 s (120 s for upload; streaming and WebSocket routes have no request timeout). Per-minute rate limits apply to `/auth/pair` (10 per IP), `/auth/refresh` and `/auth/revoke` (30 per IP) and `/syncplay/join` (per device). Connection and stream caps are in `shared/limits.rs`. The router adds no CORS layer.

---

## Error Handling

- A 500 answer is always `{"error": "Internal error"}`: `media_lookup::json_error` logs the detail and does not send it, as it can name SQL or desktop paths. Phones also get `""` for a document's `file_path` and `null` for a download's `output_path`.
- A database failure is never reported as a refusal. The token check answers 503 (not 401, which makes a phone drop its pairing); refresh, revoke, thumbnail and watch party video lookups answer 500. A refresh revokes the old token only after the new one is stored.
- Merge refusals are typed (`documents::service::MergeError`): 400 bad request, 404 unknown or foreign page, 507 limit reached. An impossible clip range is 400; a message to a party that does not exist is 404.
- Clips and merges still `processing` at startup were cut off and are marked `failed` (`Database::new`).
- `settings.json` is written to a staging file and renamed into place. An unreadable one is left untouched (a copy goes to `settings.json.corrupt`) and the app stays locked: `Settings::unreadable` makes `has_desktop_password` true, refuses saving and PIN changes, and the login screen shows the file's path. The ways out are repairing the file and restarting, or "Start over", which wipes the profile. Defaults are served meanwhile, so the library folders are empty and the default port is used.
- `wait_for_db_ready` fails when the database could not be opened, and `+layout.svelte` shows that on every screen.
- Unit tests get throwaway data and config directories per test thread and cannot use the keyring.

---

## Auth Model

- **PASETO v4 local tokens** (symmetric), not JWT.
- 32-byte key stored in the OS keyring (Keychain / Credential Manager / Secret Service, via the `keyring` crate) under service `com.tunnelwand.desktop`, username `paseto_local_key` — see `features/server/key_store.rs`. Without a keyring service the key is kept in `<app_data_dir>/paseto.key`, readable by the owner only (like the TLS key), and moves into the keyring once one is available. `AppState::with_platform` seeds an in-memory random key as a placeholder before the async DB-init task (see "Startup" below) loads or generates the real one from the keyring. A key previously stored in the `app_config` SQLite table (legacy, pre-keyring) is migrated into the keyring on first run after upgrade and the SQLite row is cleared. "Reset local profile" (`reset_local_app_profile`) rotates this key, invalidating all existing tokens. Refresh tokens themselves are persisted in the `refresh_tokens` SQLite table as SHA-256 hashes, not plaintext — a plaintext row from before this change won't match on lookup and is effectively invalidated (re-pair required).
- Access token TTL configurable via `Settings.access_token_expiry_hours` (default 24). Legacy field name `jwt_expiry_hours` is still accepted on load via serde alias.
- Pairing: `generate_pairing_qr` Tauri command creates an 8-character code (`XXXX-XXXX`) with a 5-minute TTL (`PAIRING_CODE_TTL_SECONDS`) stored in `PairingCodeStore`; only the newest code is valid, and it works once. Mobile redeems via `POST /api/v1/auth/pair`. The `/pair` page keeps one code on screen and replaces it itself; see "Pair page" under SvelteKit Frontend.
- Refresh tokens last 30 days. Each access token carries the pairing's session id (`sid`) and is refused once that session is no longer current (revoked or re-paired).
- Axum extractor: `AuthenticatedDevice(Claims)` checks the `Authorization: Bearer ...` header.
- WebSocket auth: the same header; the syncplay WS also accepts `?token=...` from older apps.
- `Settings.totp_enabled` exists as a stored flag only; TOTP is not implemented and has no toggle in the UI.

---

## Key Types

```rust
// state.rs
pub struct AppState {
    pub database: RwLock<Option<Database>>,
    pub data_dir: RwLock<Option<PathBuf>>,
    pub settings: RwLock<Settings>,
    pub server_running: RwLock<bool>,
    pub server_start_time: RwLock<Option<Instant>>,
    pub server_shutdown: RwLock<Option<oneshot::Sender<()>>>,
    pub server_generation: watch::Sender<u64>,  // open WebSockets close when it changes
    pub paseto_key: RwLock<Vec<u8>>,
    pub pairing_codes: PairingCodeStore,
    pub pin_guard: Mutex<PinGuard>,
    pub notifications: RwLock<Vec<Notification>>,
    pub watch_sessions: RwLock<Vec<WatchSession>>,
    pub desktop_recovery_challenges: RwLock<Vec<DesktopRecoveryChallenge>>,
    pub sync_channels: RwLock<HashMap<String, broadcast::Sender<String>>>,
    pub platform: Arc<dyn PlatformBridge>,
    pub db_ready_tx: watch::Sender<bool>,
    pub db_ready_rx: watch::Receiver<bool>,
    pub app_handle: OnceLock<tauri::AppHandle>,
}

// features/settings/domain.rs
pub struct Settings {
    server_name, server_port, video_folders, auto_start_server,
    access_token_expiry_hours,            // serde alias jwt_expiry_hours
    totp_enabled,                          // flag only; no TOTP code
    pin_failures,                          // wrong-PIN counter for the lockout
    dark_mode,
    desktop_password_hash: Option<String>,  // Argon2id PHC of the 6-digit PIN (legacy SHA-256 hashes upgraded on login)
    desktop_recovery_key_hash: Option<String>,
    desktop_profile_name: Option<String>,   // display name shown above the PIN unlock screen
}
pub struct DesktopRecoveryChallenge { id, code, expires_at, approved_by_device_id, approved_by_device_name, consumed }

// features/server/domain.rs
pub struct ServerStatus { running, ip, port, uptime_secs }
pub struct SystemStats  { cpu_usage, memory_used, memory_total, disk_used, disk_total }

// features/auth/domain.rs
pub struct Claims { sub: String /* device_id */, device_name: String, sid: Option<String> }
pub struct PairingCodeStore { /* 8-char codes, 5-min TTL, one-time use */ }

// features/media/domain.rs
pub struct FileEntry        { name, path, is_dir, size, mime_type, modified }
pub struct LibrarySubfolder { name, path, file_count, total_size }
pub struct DriveInfo        { name, device, mount_point, total_space, available_space, is_removable, is_mounted, fs_type }
pub struct LibraryEntry     { library_folder, name, path, is_dir, size, mime_type, modified }
pub struct VideoInfo         { path, name, size, mime_type }  // desktop-local Tauri command only
pub struct VideoSubtitleTrack { index, language, label, is_default, is_forced }
pub struct VideoChapter       { title, start_time, end_time, thumbnail_url }  // ms
pub struct VideoInfoResponse  { path, name, duration, resolution, codec, size, subtitles, chapters }  // GET /api/v1/videos/:id

// features/device/domain.rs
pub struct PairedDevice {
    id, device_id, device_name, ip_address,
    manufacturer, model, android_version, sdk_int,
    paired_at, last_seen_at, is_revoked, can_recover,
}

// features/favorites/domain.rs / history / playlists / auditlog / notifications
// Names mirror their tables — see Database Schema below.

// features/chat/domain.rs
pub struct ChatMessage { id, device_id, device_name, direction, content, file_name, file_size, created_at }
pub struct ChatDevice  { device_id, device_name, last_message, unread_count, is_online }

// features/fileshare/domain.rs
pub struct SharedFile  { id, file_name, file_path, file_size, mime_type, shared_by, created_at }

// features/clips, documents, downloads — see schema

// features/watchtogether/domain.rs   (in-memory; not persisted)
pub struct WatchSession      { id, name, invite_code, host_name,
                               video_path: Option<String>, video_name: Option<String>,
                               thumbnail_path, status, position_secs, duration_secs, last_sync_ms,
                               host_only_control, max_participants, participants, messages, created_at }
// `video_path`/`video_name` are None while the room is idle. A session is a room
// with people in it, not a video with viewers, so it outlives any one video —
// use `has_video()` rather than assuming there is one. The REST layer still
// serialises both as non-null strings ("" when absent) for the Android DTO.
// `position_secs` is only the last explicitly-set value. Use
// `effective_position_secs()` / `with_effective_position()` for the real
// playhead: while status == "playing" it advances with wall-clock from
// `last_sync_ms`, capped at `duration_secs`. Comparing a client's reported
// position against the raw field instead makes every normally-playing client
// look like it has drifted by however long it has been playing.
pub struct SessionParticipant{ device_id, device_name, is_host }
pub struct SessionMessage    { id, device_id, device_name, text, created_at }
pub enum   SyncMessage       { Play, Pause, Seek, SyncCheck, Buffering, Ready, Ping,   // client -> server
                               SessionUpdate(WatchSession), Pong, Error }             // server -> client
```

---

## Database Schema (SQLite via SQLx, created in `shared/database.rs`)

All tables are created with `CREATE TABLE IF NOT EXISTS` (safe to run unconditionally on every startup). Schema *changes* to tables that already shipped — adding a column, or a one-time data backfill — go through a numbered, versioned migration system keyed on `PRAGMA user_version` instead: `run_migrations` reads the current version, then runs each `migration_0NN_*` function newer than it, in order, each inside its own transaction that also bumps the version (so a crash mid-migration can't leave the version bumped without the change applied). This replaced an earlier approach that re-ran every `ALTER TABLE ... ADD COLUMN` on every single startup and discarded the "duplicate column" error once already applied — functionally similar for the common case, but it could not tell a harmless "already applied" error apart from a genuine failure, and (migration 004) at least one of those ALTERs — `videos.indexed_at DEFAULT (datetime('now'))`, a non-constant default SQLite refuses on a non-empty table — silently never succeeded at all for any installation with an already-indexed library. There are 17 migrations: 1–4 add `videos` columns, 5–6 device-scope favorites and watch history, 7–10 add Android metadata to `paired_devices`, 11–12 add `audit_log` columns, and 13–16 add the pairing secret, session id, clip owner and recovery-approval columns, and 17 clears cached video durations that were stored in milliseconds. Every column they add already exists in the `CREATE TABLE` statements for a new database, so on a fresh install they are no-ops that still advance to the latest version.

The database file itself is locked down to the owner only (`shared::tls::restrict_to_owner` — the same helper used for the TLS private key), called right after the pool connects in `Database::new`, on every launch.

The pool (`SqlitePoolOptions`, `max_connections(5)`) connects via `SqliteConnectOptions` with **WAL journal mode**, `synchronous=NORMAL`, `foreign_keys=ON`, and a **10s busy timeout**. WAL + busy timeout are required because the single pool is shared by UI commands, the library scan, the background thumbnail pass, and HTTP audit-log writes — with the default rollback journal + `busy_timeout=0` any overlap failed instantly with "database is locked" (observed as the scan doing nothing and the Library page showing no media).

**`foreign_keys` is enabled on the connect options**, not executed once as a statement — it is a per-connection pragma and the pool opens several. Until this was set it was off (SQLite's default), which silently made every `ON DELETE CASCADE` below a no-op: deleting a video left orphaned rows in `device_favorites`, `watch_history`, `playlist_items` and `clips` forever. Two consequences:

- `Database::new` runs a one-time `purge_orphaned_rows` sweep on open to clear rows orphaned while the pragma was off. It is idempotent and matches zero rows after the first run.
- Deleting a video row now really does cascade. `scan_library`'s prune loop was tightened to match: it only prunes rows under a library root it could actually *read* this pass, so an unmounted external drive is no longer mistaken for "the user deleted these files" and does not destroy their favorites/history/clips. Rows under no configured root at all are still pruned, since removing a folder from the library is intentional.

Indexes are created in `create_indexes` (`shared/database.rs`), covering: library browse/filter (`videos.media_type`, `library_folder`, `name`), every cascade target's FK column (SQLite table-scans the child on each parent delete without one), audit-log paging (`created_at DESC`, `severity`), the per-device chat/documents reads, and `refresh_tokens.device_id` / `downloads.status`.

```sql
app_config(key PRIMARY KEY, value, created_at)

videos(
  id INTEGER PK, path UNIQUE, name, library_folder, size, mime_type, media_type,
  duration_secs, width, height, thumbnail_path,
  modified_at, indexed_at, created_at, updated_at
)

playlists(id, name, description, created_at, updated_at)
playlist_items(id, playlist_id FK→playlists, video_id FK→videos, position)

favorites(id, device_id, video_id FK→videos, created_at, UNIQUE(device_id, video_id))
-- Plus a parallel `device_favorites` table (created unconditionally, like the tables
-- above) that migration 005 backfills `favorites` rows into for device-scoped queries.

watch_history(id, device_id, video_id FK→videos, progress_secs, duration_secs, watched_at)
-- Indexes: idx_watch_history_device_video_watched, idx_watch_history_device_watched,
--          idx_watch_history_video

paired_devices(
  id, device_id UNIQUE, device_name, ip_address,
  manufacturer, model, android_version, sdk_int,
  paired_at, last_seen_at, is_revoked, secret_hash, session_id, can_recover
)

audit_log(id, event_type, action, severity, detail, ip_address, device_id, device_name, created_at)

chat_messages(id, device_id, device_name, direction, content, file_name, file_size, created_at)

shared_files(id, file_name, file_path, file_size, mime_type, shared_by, created_at)

clips(id, video_id FK→videos, title, start_secs, end_secs, output_path, status, created_at, device_id)

documents(id, device_id, title, doc_type, file_path, mime_type, page_count, size_bytes,
  source_document_ids, status, created_at)

downloads(id, url, file_name, file_size, downloaded_bytes, status, speed_bps, output_path, error,
          created_at, completed_at)

refresh_tokens(id, token UNIQUE, device_id, device_name, expires_at, revoked, created_at)
  -- `token` stores SHA-256(raw token), not the raw value (see `features/auth/repository.rs`).
```

All `FK→` arrows above are now enforced (see the `foreign_keys` note at the top of this section); before that they were decorative.

There is **no** `videos_fts` virtual table ; `query_indexed_library` is plain SQL. Note that `GET /videos/search` does not use this table at all — it walks the filesystem on every request; moving it onto `videos` (or an FTS5 table) is an open performance item.

---

## SvelteKit Frontend

### Pages (`src/routes/<name>/+page.svelte`)

`+page.svelte` (root home), `auditlog`, `browser`, `chat`, `clips`, `downloads`, `favorites`, `fileshare`, `history`, `library`, `login`, `notifications`, `pair`, `player`, `playlists`, `profile`, `search`, `settings`, `watchtogether`.

19 entries total (18 named routes + root).

### Pair page (`src/routes/pair/`)

`+page.svelte` lists the phones and their details. **Remove all** in the toolbar revokes every phone after a confirmation, via the same `revoke_all_devices` command as Settings. Its dialog has an unchecked option to delete them permanently (`delete_all_devices`: every `paired_devices` and `refresh_tokens` row; messages and history are kept). With only removed phones left the button reads **Delete all** and deletes them. **Add a phone** (`?add`, opened by itself when there are no phones) is a full-window view with the pairing QR as the main path and, under **Type it instead**, the three values manual pairing needs: server address, pairing code, and the certificate fingerprint (SHA-256). If **Start sharing** fails there, the reason shows inside that view. The fingerprint is shown uppercase in 16 groups of 4 (a 4 × 4 grid, large mono type) with a **Copy** button that copies it in that grouped form; the phone ignores spaces, line breaks and letter case, so the pin is unchanged. If the clipboard is refused, the page selects the fingerprint and says to press Ctrl+C.

The code lifecycle lives in `pairing.ts` beside the page (`PairingCodeController` and `classifyDevicesChange`, plain TypeScript so `tests/pairing.test.mjs` runs it under `npm test`):
- A code exists only while the add view is open. A fresh one is fetched when the view opens, and whenever the server starts or its `ip:port` changes (`setServer`); stopping the server clears the code, so a restarted server never shows the old code or certificate. Nothing else starts a request, so a failure cannot turn into a loop.
- "Code expires in m:ss" counts down from the request start plus 5 minutes (`PAIRING_CODE_TTL_MS`, matching `PAIRING_CODE_TTL_SECONDS`), turns amber in the last 30 s, and a new code is fetched automatically at expiry. A 1-second tick drives the countdown, expiry and retries. The code is marked expired the moment it is, even while another request (a Regenerate or a retry) is running, so the QR is covered and the code struck through rather than left looking valid.
- At most one `generate_pairing_qr` call is in flight, and one that takes over 15 s counts as failed. A failure ends loading, shows the error, keeps **New code** enabled, and plans a retry after 5, 10, 20, 30, then every 60 s ("Trying again in m:ss"). A planned retry keeps its delay even if the code expires before it. The error reads "Couldn't create a pairing code: <reason>." when `friendlyError` has a short reason, otherwise just "Couldn't create a pairing code."
- `devices-changed` events (sent after a pairing, a rename or a revoke) are compared with the previous event's list. A device that was not active before (the first phone, a new phone, a revoked phone pairing again) counts as a pairing. So does an event that changes no active id and no name: that is a phone pairing again under an id that is still active, which is common because Android keeps its device id across reinstalls. A rename or a revoke keeps the code. On a pairing the code on screen is treated as used and replaced; "A new device paired. Here is a new code." (or "A device paired again. …") appears only if the new code arrived, otherwise the QR is covered with "This code was just used" and the error is shown. A fetched device list (page load, after Revoke) only updates the list, so it is never mistaken for a pairing. A phone that pairs again and also sends a different name looks like a rename and is not detected; an extra refresh (e.g. a rename to the same name) only replaces the code, and the server keeps just the newest one. An expired code that could not be replaced is covered with "This code has expired" and struck through.

`tests/pair-page.test.mjs` drives the page itself in headless Chrome with the Tauri bridge stubbed: it starts `vite dev` on a free port, then checks that a failing `generate_pairing_qr` is called once and leaves **New code** enabled, the countdown and grouped fingerprint, **Copy** (and its select fallback), expiry (also under a running retry), the pairing notice only after a new code, re-pairing, rename and revoke, and a server restart. It is part of `npm test` and is skipped when Chrome (`google-chrome-stable`, `google-chrome`, `chromium`, or `CHROME_BIN`) is not found or `SKIP_BROWSER_TESTS` is set.

### Shared lib
- `src/lib/utils/search.ts` (where Enter in the Library search goes) and `latest.ts` (only the newest search's reply is shown); with the date formatting in `format.ts` they are tested by `tests/desktop-fixes.test.mjs`.
- `src/lib/utils/mediaType.ts` (audio or video from a file name, for the Favorites and History menus) and `drives.ts` (which unconnected drive a missing folder is on); same test file.
- `src/lib/api/` — one wrapper per feature: `account, auditlog, auth, chat, clips, config, downloads, favorites, fileshare, history, media, notifications, playlists, server, settings, tauri, tools, watchtogether`.
- `src/lib/nav.ts` — the five sections (Home, Library, Devices, Activity, Settings) and the tabs in each. Every route belongs to one; add new pages here.
- `src/app.css` — the design tokens and shared classes (`.btn`, `.btn-primary`, `.card`, `.rows`, `.tabs`, `.field`, `.dialog`). Light theme, Outfit font, ink for text and main buttons, copper only for live marks. Smallest window is 760 px wide.
- `src/lib/components/` — `PageShell` (title, section tabs, "Sharing on"), `Sidebar`, `EmptyState`, `Logo`, `SessionPill`, `Toast`, `PinInput`, and per area: `HomePhones`, `PhoneGlyph`, `VideoCard`, `VideoMenu`, `LibraryDropdown`, `LibrarySearch`, `PlayLibrarySearch`, `SettingsActivityDialog`, `libraryShared.svelte.ts`.
  - `Sidebar.svelte`: icon rail with the five sections, plus Lock, shown only when a desktop PIN is set.
  - `/pair` shows the phone list; the QR code is on its "Add a phone" view (`/pair?add`, opened directly when there are no phones). Codes are made only while that view is open.
- `src/lib/utils/format.ts` `parseUtc()` — use it for backend timestamps, which are UTC with no zone.
  - `Toast.svelte`: a small stacked snackbar (bottom-of-screen, auto-dismiss, dismissible early) driven by `$lib/stores/toast.ts`. Mounted once in `routes/+layout.svelte` **outside `<main>`**, alongside `SessionPill`.
- `SessionPill.svelte` is mounted in `routes/+layout.svelte` **outside `<main>`**, so the
  active watch room follows the user across every page. It shows the current video,
  headcount, and invite code, and is the app-wide leave button.
- `src/lib/stores/` — `app.ts`, `async.svelte.ts`, `toast.ts`, `watchSession.svelte.ts`.
- `toast.ts` exports a shared `toast` store: `toast.show(message, type?)` queues a toast (default type `'success'`, auto-dismissed after ~3.5s) and `toast.dismiss(id)` removes one early; `Toast.svelte` subscribes to it directly (`$toast`).
- `watchSession.svelte.ts` holds the one room this desktop is in. `watchTogether(path)` is
  the single entry point behind every "watch together" affordance: it repoints the running
  room, or opens one if there isn't a room yet.

### Frontend IPC

The SvelteKit UI calls Rust commands directly via `@tauri-apps/api` `invoke()`. It does not call the LAN server, which is for Android clients. The only HTTP the UI makes is to the optional account backend (`VITE_BACKEND_URL`).

---

## Quick Reference: Key Files

| File | Purpose |
|------|---------|
| `src-tauri/src/lib.rs` | Tauri builder + `invoke_handler!` registry of all commands |
| `src-tauri/src/main.rs` | Entry point |
| `src-tauri/src/state.rs` | `AppState` shared kernel |
| `src-tauri/src/features/server/router.rs` | Axum router, public + protected routes, `health_handler` |
| `src-tauri/src/features/server/rate_limiter.rs` | IP rate limiter |
| `src-tauri/src/features/server/commands.rs` | start/stop server, port checks, `init_database`/`init_database_at_path` (one-time async DB init + PASETO key load/migrate), `wait_for_db_ready`, `rotate_paseto_key` |
| `src-tauri/src/features/server/key_store.rs` | Signing key storage: OS keyring, or an owner-only file without one |
| `src-tauri/src/shared/network.rs` | Port checks and the address given to phones: a private home-network address, not a VPN, container or (when both exist) tethering one |
| `src-tauri/src/features/auth/domain.rs` | PASETO encode/decode, pairing-code store |
| `src-tauri/src/features/auth/handlers.rs` | `pair_handler`, `refresh_handler`, `revoke_handler`, `AuthenticatedDevice` extractor |
| `src-tauri/src/features/auth/commands.rs` | QR generation, device list/revoke, Google sign-in commands |
| `src-tauri/src/features/auth/google.rs` | Google sign-in: system browser, PKCE, loopback redirect, state check (its tests are in the file) |
| `src-tauri/src/features/media/handlers.rs` | `browse_handler`, `video_stream_handler` (byte ranges), `thumbnail_handler`, `video_info_handler` (duration/resolution/codec/subtitles/chapters via ffprobe), `videos_list_handler` (`GET /api/v1/videos` — indexed library list for Android) |
| `src-tauri/src/features/media/service.rs` | Folder listing, mime detection, library scan, `probe_video_metadata` (ffprobe shell-out + JSON parse for chapters/subtitles), `list_all_videos` (reads the shared `videos` table for `GET /api/v1/videos`, distinct from the Tauri-only `query_indexed_library`) |
| `src-tauri/src/features/history/handlers.rs` | History list/recent/continue/progress/delete |
| `src-tauri/src/features/favorites/handlers.rs` | List/add/remove/status |
| `src-tauri/src/features/watchtogether/handlers.rs` | SyncPlay REST endpoints |
| `src-tauri/src/features/watchtogether/service.rs` | In-memory session CRUD using `AppState.watch_sessions` |
| `src-tauri/src/features/watchtogether/ws.rs` | Playback-sync WebSocket: per-session broadcast fan-out + drift correction |
| `src-tauri/src/features/watchtogether/tests.rs` | Unit tests: moving-clock position, buffering, host checks, video repoint, idle rooms |
| `src/lib/stores/watchSession.svelte.ts` | The active watch room, held outside any page so the session pill survives navigation |
| `src/lib/components/SessionPill.svelte` | App-wide floating indicator for the room you are in |
| `src-tauri/src/features/watchtogether/ws_tests.rs` | Two-client WS integration tests against a real server (fan-out, host-only gating, drift, session isolation, auth) |
| `src-tauri/src/features/settings/persistence.rs` | JSON load/save to `<app_data_dir>/settings.json` (same directory as the database/TLS key/thumbnails; `app_data_dir` computed independently via `dirs::data_dir()/com.tunnelwand.desktop` since `Settings::load()` runs before the Tauri `AppHandle` exists). Falls back to reading the pre-migration `~/.config/tunnelwand/settings.json` once if the new location has no file yet, copying it forward without deleting the old one. |
| `src-tauri/src/features/platform/{linux,macos,windows,mock}.rs` | OS-specific bridge (drives, opening files, etc.) |
| `src-tauri/src/shared/database.rs` | SQLite pool + all `CREATE TABLE` statements, numbered `PRAGMA user_version` schema migrations (`run_migrations`/`migration_0NN_*`), and owner-only ACL on the database file (`restrict_to_owner`) |
| `src-tauri/src/shared/tls.rs` | Self-signed TLS identity: load-or-generate, stable fingerprint, owner-only key permissions (`chmod 0600` on Unix, `icacls` owner-only ACL on Windows via `restrict_to_owner`, routed through `shared::tools::ICACLS`) |
| `src-tauri/src/shared/tools.rs` | `Tool` abstraction for every external binary the app shells out to: `locate()` (PATH, then common per-OS install paths, cached per tool name), `run_sync`/`run` (sync/async, timeout + captured stderr, `ToolError::NotInstalled`/`SpawnFailed`/`NonZeroExit`/`TimedOut`), `spawn_detached` (fire-and-forget launches like `xdg-open`/`open`). `KNOWN_TOOLS` registers ffmpeg, ffprobe, pdftoppm, libreoffice, convert, plus OS plumbing (lsblk, udisksctl, xdg-open, which/where, diskutil, open, cmd, icacls). `list_tools` Tauri command reports install status for the user-facing subset. Every `media::service`, `clips::service`, `features::platform::*`, and `shared::tls` call site that used to build a raw `Command` now goes through this. |
| `src-tauri/src/shared/network.rs` | Local IP + port helpers |
| `src-tauri/src/shared/limits.rs` | Connection, idle and stream limits for the LAN server |
| `src-tauri/src/security_tests/` | Regression tests for the 2026-12 security audit; `tests/security.test.mjs` covers the UI and committed secrets |
| `src-tauri/src/shared/qr.rs` | QR PNG generation |
| `src-tauri/src/shared/media_stream.rs` | HTTP byte-range stream helper |
| `src-tauri/Cargo.toml` | All Rust dependencies |
| `src/routes/+page.svelte` | Home (whether sharing is on, recently played and earlier, phones, and tiles for videos, favorites, library size and phones connected) |
| `src/routes/pair/+page.svelte` | Phones page: paired phones and details; the Add a phone view with QR, countdown and manual-pairing values (address, code, grouped fingerprint + Copy) |
| `src/routes/pair/pairing.ts` | Pairing-code expiry, refresh, retry back-off, pairing detection from `devices-changed`, and fingerprint formatting; tested by `tests/pairing.test.mjs` (the page itself by `tests/pair-page.test.mjs`) |
| `src/lib/api/*.ts` | One Tauri-invoke wrapper per feature |

---

## Notes on Specific Features

### Watch Together (SyncPlay)
Sessions are kept in memory only (`AppState.watch_sessions`); they vanish on restart. Both the SvelteKit-side commands (`create_watch_session`, etc.) and the Axum HTTP routes (`/api/v1/syncplay/*`) operate on the same in-memory list.

Playback synchronization runs over `WS /api/v1/syncplay/sessions/:id/ws` (`watchtogether/ws.rs`). Each
session gets its own `tokio::sync::broadcast` channel, held in `AppState.sync_channels` and dropped once
its last subscriber disconnects, so `SessionUpdate` never leaks across sessions. Because the WebSocket
cannot set an `Authorization` header, the handler reads `?token=` and validates it via
`auth::handlers::authenticate_token` (the same revocation-checked path the header extractor uses).

### Clips
- `create_clip` shells out to `ffmpeg`: stream copy (`-c copy`) without a crop; with a crop, video is re-encoded (libx264) and audio copied.

### External Tools
`shared/tools.rs` is the single place that knows how to find and run every third-party binary the desktop shells out to — no feature module builds a raw `std::process::Command`/`tokio::process::Command` directly any more. A `Tool` (`FFMPEG`, `FFPROBE`, `PDFTOPPM`, `LIBREOFFICE`, `CONVERT`, plus the OS-plumbing tools `LSBLK`/`UDISKSCTL`/`XDG_OPEN`/`WHICH`/`DISKUTIL`/`OPEN`/`CMD`/`WHERE`/`ICACLS`) knows its candidate PATH names, a short list of common per-OS install locations, and a timeout; `locate()` resolves it once and caches the result per tool name so a large library scan doesn't re-probe the filesystem per file. `run_sync`/`run` (sync for `PlatformBridge` and most of `media::service`, async for clip export) apply the timeout, capture stderr, and distinguish `ToolError::NotInstalled` from a generic `SpawnFailed`/`NonZeroExit`/`TimedOut`; `spawn_detached` covers fire-and-forget launches (`xdg-open`, macOS `open`, Windows `cmd /c start`) that were never waited on before either. The `list_tools` Tauri command reports install status (found/path/version/install hint) for the user-facing subset (ffmpeg, ffprobe, pdftoppm, LibreOffice, convert), backing Settings → "External tools".

### Notifications
Purely in-memory (`AppState.notifications: Vec<Notification>`). There is no DB table. `notifications::service::notify` adds one when a phone is paired and when a clip export finishes or fails, and emits `notifications-changed` for the Activity page. Reading or clearing from a phone affects only that phone (`read_by` / `hidden_from`); on the computer it affects everyone.

### File Share (HTTP side)
The DB-backed `shared_files` table is currently only manipulated via Tauri commands, not HTTP. Phone uploads go through `/api/v1/documents/*` (see **Documents** below).

### Documents (scanned document scanner — Phase 1)
Feature module `features/documents/` (`domain.rs`, `service.rs`, `handlers.rs`, `commands.rs`, `tests.rs`), structured like `features/clips/`. Backs the "TunnelWand Files" document-scanning MVP (scan ID cards etc., delete, merge multiple scans into one PDF).

- `domain.rs::ScannedDocument { id, title, doc_type, file_path, mime_type, page_count, size_bytes, source_document_ids, status, created_at }` and `MergeRequest { document_ids, title }`.
- `service::save_scanned_page(pool, data_dir, device_id, filename, bytes)` — writes JPEG bytes to `data_dir/documents/<uuid>.jpg`, inserts a `doc_type='scan'`, `status='ready'` row.
- `service::list_documents(pool)` — all documents, newest first.
- `service::delete_document(pool, data_dir, id)` — deletes the DB row and the on-disk file, with a canonicalize + `starts_with` path-containment check against `data_dir/documents` before removing the file.
- `service::merge_documents_to_pdf(pool, data_dir, ids, title)` — inserts a `doc_type='merged_pdf'`, `status='processing'` row immediately (storing `source_document_ids` as a JSON-encoded string), returns it, then in a `tokio::spawn`ed background task builds a multi-page PDF (one source image per page, in order) via the `printpdf` crate and updates the row to `status='completed'` (with final `file_path`/`size_bytes`) or `status='failed'`.
- `handlers.rs` — Axum handlers using `AuthenticatedDevice`: `documents_upload_handler` (Axum `Multipart`), `documents_list_handler`, `documents_delete_handler`, `documents_merge_handler`.
- `commands.rs` — Tauri commands for the desktop UI: `list_documents`, `delete_document`, `merge_documents` (phone traffic goes through the HTTP handlers instead).
- Deps: `image` with the `png` and `jpeg` features; `printpdf` (`embedded_images`) for the image→PDF merge.
- Quotas per device and merge limits are the constants at the top of `service.rs`.

### Login screen vs. cloud account linking
`routes/login/+page.svelte` gates only *local* access to this desktop install — it never shows cloud sign-in/sign-up UI. Its `view` state is one of `login` (PIN unlock, shown when a desktop PIN already exists), `create` (first-run 6-digit PIN setup, shown when none exists yet — this is also where "Skip for now" lives, which opens the guest dialog), `recover` / `reset-profile` / `recovery-key-created` (PIN recovery flows, unchanged). A `ready` flag gates the initial render so the screen never flashes the wrong view while `hasDesktopPassword()` resolves.

Linking or managing a cloud **TunnelWand account** (email and password, or Google, via `$lib/api/account.ts`) is a single entry point inside the app at `routes/profile/+page.svelte` (Settings → Account): sign-in form and **Continue with Google** when not linked; the account row with **Disconnect** once linked — reached after unlocking with a PIN or continuing as guest, never from the lock screen.

### Destructive-action confirmation pattern
Destructive actions ask for confirmation in an in-app dialog (the confirm button in red, the other usually **Keep it**) instead of the browser's native `confirm()` — see `history/+page.svelte`, `auditlog/+page.svelte` and `settings/+page.svelte`. Completion surfaces a toast (`$lib/stores/toast.ts`).

### Cloud account session

`$lib/api/account.ts` signs up and logs in, and keeps the access token, refresh token and email in `sessionStorage` (`tw_account_token`, `tw_refresh_token`, `tw_email`). `accountFetch` refreshes once on a 401, sharing one request between concurrent callers because the backend revokes a session whose refresh token is used twice. The session is forgotten only when the refresh is answered with 401; an unreachable, rate-limiting or failing backend leaves it in place. The launch check in `+layout.svelte` (which stops waiting after 3s) and the Profile page both go through it. Disconnect, Sign out and Reset Profile call `logoutAccount`, which revokes the session on the server. "Forgot password?" on the Profile card calls `requestPasswordReset`, which has the server mail a link.

`account.ts` stores each new session itself and counts it in the `accountChanges` store, which the Profile page subscribes to, so a page that was left and opened again follows a sign-in it did not start. A `notice` from the server (an account was linked or replaced) is kept in `sessionStorage` as `tw_account_notice` and shown on the signed-in card. `npm test` runs `tests/account.test.mjs` against this module with the Tauri bridge and server stubbed; it needs Node 22.18 or later and CI does not run it.

**Google sign-in** ("Continue with Google" on the same card). `backendGoogleLogin` asks the server for a nonce and the desktop client ID, invokes `google_authorize`, and posts the code, PKCE verifier, redirect URI and nonce back to the server, which redeems the code (it holds the client secret) and checks the ID token. The result is saved the same way as a password login, so refresh and logout are identical. `google.rs` opens the system browser (never the webview) with `code_challenge_method=S256`, a random `state`, the server's nonce, scope `openid email` and `prompt=select_account`, and listens on `127.0.0.1` on a free port. Only a `GET /callback` carrying that `state` ends the wait; anything else gets a 404. It gives up after 5 minutes (the nonce lives 10), on Cancel, or when a new attempt starts.

The flow in progress is the `googleFlow` store, outside any page. Cancel covers all of it: while the nonce is fetched the browser is not opened; while the server is signing in, the session it returns is revoked and not stored (an account the server already linked or replaced stays so, and is mailed). Disconnect, Sign out and Reset Profile cancel it too.

**Connect Google** (`connectGoogle`, on the signed-in card of a password account without Google) takes the account password, runs the same browser step and posts to `POST /api/v1/me/google`. Cancel is hidden once the code is sent, as the server connects on receiving it. The app needs no Google configuration of its own, and the webview never contacts Google, so the CSP needs no Google origin.

The packaged app's CSP (`src-tauri/tauri.conf.json`) lists the account server in `connect-src`: `http://localhost:8188`, `http://127.0.0.1:8188` and `https://api.tunnelwand.com`. `vite.config.js` fails a build whose `VITE_BACKEND_URL` is not listed. Outside development the server must also list `tauri://localhost,http://tauri.localhost` in `CORS_ALLOWED_ORIGINS`.
