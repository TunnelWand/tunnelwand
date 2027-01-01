# TunnelWand - System Architecture

> For what's planned see [`ROADMAP.md`](../ROADMAP.md).
> This doc describes the system as it exists in code.

Platform-specific docs: [Desktop](reference/desktop.md) | [Android](reference/android.md)

---

## Overview

TunnelWand is a local-network media streaming platform. A desktop server (Rust + Tauri + SvelteKit) hosts a media library and streams it to an Android client (Kotlin + Jetpack Compose) over a REST API (HTTP range requests). Around that core sit chat, file share, clips, watch-together, and a Go-based shared auth backend.

### Project structure

```
tunnelwand/
├── desktop/                 Tauri app (Rust backend + SvelteKit UI)
├── mobile/android/tunnelwand-stream/          Android app (Kotlin + Compose)
└── web/backend/             Go account backend (Hertz + Postgres + PASETO)
```

---

## System Diagram

```
┌────────────────────────────────────────────────────────────────┐
│                      TunnelWand                                │
│                                                                │
│  DESKTOP (Rust + Tauri)              ANDROID (Kotlin+Compose)  │
│  ├─ Axum HTTPS server                ├─ Compose UI             │
│  ├─ ffmpeg (thumbs, clips)           ├─ ExoPlayer (Media3)     │
│  ├─ SQLite (SQLx)                    ├─ Room                   │
│  ├─ Library scanner + thumbs         ├─ Retrofit + OkHttp      │
│  ├─ SvelteKit GUI                    ├─ Cert-pinned OkHttp     │
│  ├─ PASETO auth + QR pairing         ├─ Hilt DI                │
│  ├─ Chat (HTTP, SQLite)              ├─ Chat (HTTP)            │
│  ├─ File share list (local)          ├─ Offline downloads      │
│  ├─ Watch Together (SyncPlay)        ├─ QR code scanner        │
│  └─ Audit log + notifications        │                         │
│                                                                │
│  ┌──────── Communication ────────┐                             │
│  │  HTTPS (REST)  video, library, chat, rooms                  │
│  │  WSS           syncplay                                     │
│  └────────────────────────────────┘                            │
└────────────────────────────────────────────────────────────────┘
```

---

## Communication Protocol

### Connection Flow

```
1. Desktop starts the Axum HTTPS server on the local IP + port.
2. Desktop shows a QR code with {host, port, name, pairing_code, scheme, cert_sha256}.
3. Android scans it and pins cert_sha256 (or the user types the same values).
4. Android POST /api/v1/auth/pair → access token (PASETO) + refresh token.
5. GET /health is the reachability probe.
6. API calls carry Authorization: Bearer <access token>.
7. The SyncPlay WebSocket takes the same header; ?token= still works for older apps
  .
```

### Streaming Modes

| Mode | Protocol | Use case | Latency |
|------|----------|----------|---------|
| HTTPS | REST + `Range` / `206 Partial Content` | All video and audio playback | Normal |

There is no adaptive-bitrate or P2P path. On a LAN the link is fast enough that
progressive HTTP with range-request seeking is sufficient; ABR would only earn
its complexity over a bandwidth-constrained WAN link.

---

## API Reference

Base: `https://{host}:{port}`

The desktop serves **HTTPS with a self-signed certificate** generated on first
run (`shared/tls.rs`). There is no CA to validate it, so Android does not try:
it pins the certificate's SHA-256 fingerprint, which it learns from the pairing
QR, or which the user types from the desktop's Pair screen when pairing by hand.
See [TLS & certificate pinning](#tls--certificate-pinning).

All paths are relative to the base URL. Routes are registered in
`desktop/tunnelwand-desktop/src-tauri/src/features/server/router.rs`. Everything
under `/api/v1` needs a bearer token except pair, refresh and revoke.

### Core

| Method | Path | Description |
|--------|------|-------------|
| GET | `/health` | Public, liveness only: `{"status":"healthy","app":"TunnelWand"}` |
| GET | `/api/v1/browse?path=` | Browse the library folders; with no `path`, lists the configured roots |
| GET | `/api/v1/video/*file_path` | Stream a file (`Range` supported; 429 past the stream limits) |
| GET | `/api/v1/system/stats` | CPU and memory use of the desktop |

### Authentication (`/api/v1`)

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/auth/pair` | Public | Exchange the pairing code for tokens |
| POST | `/auth/refresh` | Refresh token | Rotate the refresh token and get a new access token |
| POST | `/auth/revoke` | Refresh token | End the pairing session: the access and refresh tokens stop working |
| POST | `/auth/device-name` | Bearer | Rename THIS device (max 40 chars). Updates `paired_devices`; refresh to get a token with the new name |
| GET | `/recovery/challenges` | Bearer | Pending desktop PIN resets (empty unless this device may approve them) |
| POST | `/recovery/approve` | Bearer | Approve a PIN reset (`{challenge_id}`); needs the owner's permission for this device |

**Pair request:** `{"pairing_code", "device_id", "device_secret", "device_name", "manufacturer", "model", "android_version", "sdk_int"}` (only the code is required)
**Pair response:** `{"device_id", "token", "refresh_token", "expires_in"}`. The access token lasts 24 hours by default (`access_token_expiry_hours`).

Debug builds also have a loopback-only `GET /auth/pair-code` for automated tests.

### Audit Log (`/api/v1`)

| Method | Path           | Description                                   |
|--------|----------------|-----------------------------------------------|
| GET    | `/auditlog`    | The calling device's own entries (`limit` ≤ 500, `offset`) |

Phones cannot read other devices' entries or clear the log; clearing is a
desktop-only Tauri command. The log keeps the newest 10,000 rows.

### Videos (`/api/v1`)

| Method | Path               | Description            |
|--------|--------------------|------------------------|
| GET    | `/videos`          | List the desktop's indexed media library. **Implemented**: rows from the shared `videos` table — the same table `query_indexed_library` (Tauri-only, desktop's own Library page) reads, and the one `ensure_video_id` upserts into, which also happens when a phone saves progress, a favorite or a clip for a file, so rows can exist before any desktop-side scan. Response: `{"videos":[{"id","path","name","size","mime_type","media_type","duration_secs","thumbnail_path","modified_at"}]}` — `id` is the absolute file path (matching the `/videos/:id`, `/video/*file_path` and `/thumbnail?path=` convention, not the row's numeric DB id), `thumbnail_path` is a raw filesystem path resolved through `/thumbnail?path=` exactly like History/Favorites already do, `duration_secs` is a float and may be `null` (unknown until a device has saved progress for the file — no ffprobe pass at index time). Results are filtered to paths still inside a currently configured/accessible library root. Unpaginated (capped at 5000 rows); no `?filter=`/`?search=`/`?folder=` query params yet, unlike the Tauri-only `query_indexed_library` this mirrors. This is what the Android Library tab's primary (indexed) view calls — see [android.md](reference/android.md)'s Files section — as opposed to the raw, un-indexed `/browse` walk it used exclusively before. See `features/media/handlers.rs::videos_list_handler` / `features/media/service.rs::list_all_videos` in [desktop.md](reference/desktop.md). |
| GET    | `/videos/search`   | Search videos by filename. **Implemented**: recursive, case-insensitive substring match on filename over the configured library roots (`?q=<term>`, standard PASETO bearer auth, at most 200 results, no path input so no traversal surface) — a live filesystem walk, not FTS5/DB-indexed as originally planned here. See `features/media/handlers.rs::search_handler` in [desktop.md](reference/desktop.md). |
| GET    | `/videos/:id`      | Get video metadata (duration, resolution, codec, subtitle tracks, chapter markers). **Implemented**: `:id` is the URL-encoded absolute file path (percent-decoded by axum), matching the `/video/*file_path` and `/thumbnail?path=` convention — not a database row id. Backed by a single `ffprobe -show_format -show_streams -show_chapters` shell-out (ffmpeg/ffprobe is already a hard dependency for thumbnailing elsewhere in this feature). Chapters resolve Matroska `ChapterAtom`/`ChapterDisplay` (and MP4 chapter tracks) without a dedicated container parser. Response: `{"path","name","duration","resolution","codec","size","subtitles":[{"index","language","label","is_default","is_forced"}],"chapters":[{"title","start_time","end_time","thumbnail_url"}]}` (`duration`/`start_time`/`end_time` in milliseconds). Files with no chapters/subtitles return empty arrays, not an error. See `features/media/handlers.rs::video_info_handler` / `features/media/service.rs::probe_video_metadata` in [desktop.md](reference/desktop.md). |

Scanning the library, tags, playlists, settings and subtitle files have no HTTP
routes; the desktop app handles them through Tauri commands.

### Watch History (`/api/v1`)

| Method | Path | Description |
|--------|------|-------------|
| GET | `/history` | This device's history (`limit`, `offset`, `time_filter`) |
| GET | `/history/recent` | Recent history |
| GET | `/history/continue` | Continue watching list |
| DELETE | `/history/:id` | Delete a history entry |
| GET | `/history/progress?path=` | This device's saved progress for one video: `{"entry": <history entry> \| null}`. Does not index the file |
| POST | `/history/progress?path=` | Update progress: `{position, duration, is_completed}` (ms) |

### Favorites (`/api/v1`)

The video is named by `?path=` or `?video_id=`.

| Method | Path | Description |
|--------|------|-------------|
| GET | `/favorites` | List favorites |
| GET | `/favorites/status` | Check if favorited |
| POST | `/favorites` | Add to favorites |
| DELETE | `/favorites` | Remove from favorites |

### Thumbnails, clips, downloads, notifications (`/api/v1`)

| Method | Path | Description |
|--------|------|-------------|
| GET | `/thumbnail?path=` | Thumbnail image |
| GET, POST | `/clips` | List / create this device's clips |
| DELETE | `/clips/:id` | Delete one of this device's clips |
| GET | `/clips/:id/stream` | Stream a clip |
| GET | `/downloads` | List the desktop's download records (`?status=`; `output_path` is `null`) |
| DELETE | `/downloads/:id` | Always 403: the records are removed on the computer only |
| GET, DELETE | `/notifications` | List / clear this phone's view of the in-memory notifications (cap 100). Raised when a phone is added and when a clip export finishes or fails |
| POST | `/notifications/read` | Mark all read, for this phone only |

### Watch Together / SyncPlay (`/api/v1`)

| Method | Path                                   | Description                 |
|--------|----------------------------------------|-----------------------------|
| GET    | `/syncplay/sessions`                   | List active sessions (`invite_code` blanked for non-participants) |
| GET    | `/syncplay/sessions/:id`               | Get session details (`invite_code` blanked for non-participants) |
| POST   | `/syncplay/sessions`                   | Create session (`video_id`/`video_path` optional — omit for an idle room; unnamed rooms are named after the video or `<host>'s room`) |
| POST   | `/syncplay/sessions/:id/leave`         | Leave session               |
| POST   | `/syncplay/sessions/:id/video`         | Host-only: repoint at a new video |
| POST   | `/syncplay/sessions/:id/control`       | Host-only: toggle `host_only_control` |
| GET    | `/syncplay/sessions/:id/messages`      | List session chat messages (participants only, else 403) |
| POST   | `/syncplay/sessions/:id/messages`      | Send session chat message (participants only, else 403) |
| WS     | `/syncplay/sessions/:id/ws` | Playback-sync WebSocket (participants only, else 403) |
| GET    | `/syncplay/sessions/:id/qr`            | Scannable join QR (participants only, else 403) |
| POST   | `/syncplay/join`                       | Join by invite code (rate-limited; 409 when the room is full) |
| GET    | `/syncplay/devices`                    | List linked devices         |

Session lifecycle (create / join / leave / chat) is REST. The WebSocket carries
**only playback events** for a session a client has already joined.

**Session membership is an authorization boundary.** Holding a valid pairing
token gets a device onto the server, not into a room. Sessions stay listable for
lobby discovery, but the invite code, the chat transcript, the join QR and the
sync socket are restricted to devices that actually joined — the socket in
particular broadcasts the `WatchSession` (invite code included, chat transcript
left out) and accepts `Play`/`Pause`/`Seek`. Access is re-checked while the
socket is open, so revoking a device or leaving the room closes it.

**Invite codes** are 6 digits (`INVITE_CODE_DIGITS`), chosen so they can be read
aloud and typed on a phone; the previous 9-character alphanumeric code could
not. Codes are unique among live sessions — `join_by_code` takes the first
match, so a collision would silently route a joiner into the wrong room. A
10^6 keyspace is not a strong secret on its own, so guessing is bounded from
several directions:

- `POST /syncplay/join` is rate-limited to `JOIN_RATE_LIMIT_PER_MINUTE` (10)
  attempts per device per minute, on its own limiter (not the pairing one) and
  keyed by device id rather than IP — joining already requires a valid token,
  and phones behind one NAT must not share a budget. At that rate covering the
  keyspace takes about ten weeks, while idle sessions expire after 12 hours.
- Codes exist only for the life of the session.
- A session at its participant cap refuses joiners outright.

Join input is normalised to its digits, so whatever spacing or separators the
user typed (or a QR payload carried) is accepted.

**Participant cap.** `max_participants` on session creation is an optional
headcount including the host — a host who already knows how many people are
coming sets it once, and everyone else leaves it unset for an uncapped session
(the default). Capped at `MAX_PARTICIPANT_CAP` (100) since sessions are held in
memory. A full room returns 409 on join, and responses carry `max_participants`
and `is_full` so clients can show state without counting themselves. An existing
participant may always rejoin a full session — a reconnecting device is not a
new head and must not be turned away by its own occupied seat.

### Chat (`/api/v1`)

| Method | Path                   | Description     |
|--------|------------------------|-----------------|
| GET    | `/chat/devices`        | The caller's own thread summary |
| GET    | `/chat/messages`       | The caller's own messages       |
| POST   | `/chat/send`           | Send a message as the caller    |
| WS     | `/chat/ws`             | Chat WebSocket, bearer header (currently an echo stub — no real delivery) |

Chat is desktop <-> device: `chat_messages.device_id` always names the *phone*
side of the thread, and `direction` is `outbound` for desktop-authored messages,
`inbound` for device-authored ones. **The sender's identity comes from the
bearer token, never the request.** `device_id`/`device_name` are still accepted
in the query/body for wire compatibility with existing clients but are ignored;
honouring them let any paired device read every other device's thread and post
messages attributed to another device or to the desktop.

### File Share

File Share (`shared_files` table) is currently Tauri-command only (`list_shared_files`, `share_file`,
`remove_shared_file`) — it has no HTTP routes. The previously-documented `/api/v1/files/list` and
`/api/v1/files/upload` HTTP endpoints were dead stubs (`{"files": []}` / a canned "ok" response, no
real storage behind them) and have been removed; they never matched this table's `download`/`delete`
rows, which were never implemented either.

### Documents (`/api/v1`)

Scanned-document library backing the "TunnelWand Files" document-scanner MVP (Phase 1: scan, store,
delete, merge to PDF — no LLM). Real upload/list/delete/merge, backed by a new `documents` SQLite
table and `features/documents/` (mirrors `features/clips/`'s shape).

| Method | Path                 | Description                                               |
|--------|----------------------|-------------------------------------------------------------|
| POST   | `/documents/upload`  | Multipart upload of one scanned page (JPEG) per call       |
| GET    | `/documents/list`    | List the **calling device's** documents, newest first       |
| DELETE | `/documents/:id`     | Delete one of the **calling device's** documents (row + on-disk file); another device's id gives 404 |
| POST   | `/documents/merge`   | `{document_ids, title}` — merge the **calling device's** scans into one multi-page PDF (async, `printpdf`); a source owned by another device gives "not found" |

Documents are per-device over HTTP: every row carries the uploading device's id
and the API scopes reads, deletes and merges to the caller's own. The desktop's
Tauri commands are unscoped by design — the machine owner sees every device's
scans.

> **Transcode removed.** The desktop's transcode feature (`/api/v1/transcode`,
> `features/transcode/`, the `transcode_jobs` table) and the Android client's
> Transcode module have both been removed.

---

## SyncPlay (Watch Together) Protocol

Connect to `WSS /api/v1/syncplay/sessions/:id/ws` with `Authorization: Bearer <paseto>`
(`?token=<paseto>` is accepted as a fallback). The session id comes
from the route, so no message carries one. On connect the server immediately sends the
current `SessionUpdate` so a joining client starts in sync.

```json
// Client -> Server
{"type": "Play",      "data": {"position_secs": 45.0}}
{"type": "Pause",     "data": {"position_secs": 45.0}}
{"type": "Seek",      "data": {"position_secs": 120.0}}
{"type": "SyncCheck", "data": {"position_secs": 45.1, "latency_ms": 42}}
{"type": "Ping",      "data": {"client_sent_ms": 1700000000000}}
{"type": "Buffering", "data": {"device_id": "uuid"}}
{"type": "Ready",     "data": {"device_id": "uuid"}}

// Server -> Client
{"type": "SessionUpdate", "data": {"id": "uuid", "status": "playing", "position_secs": 45.0, "duration_secs": 3600.0, "participants": [...], ...}}
{"type": "Seek",          "data": {"position_secs": 45.0}}  // corrective seek, sent only to the drifting client
{"type": "Pong",          "data": {"client_sent_ms": …, "server_recv_ms": …, "server_send_ms": …}}
{"type": "Error",         "data": {"message": "..."}}
```

Sync rules:
- Each session has its own `tokio::sync::broadcast` channel (`AppState.sync_channels`);
  `SessionUpdate` fans out to that session's clients only. The channel is dropped when its
  last subscriber disconnects.
- **The host is the clock.** A `SyncCheck` from the host SETS the session position;
  one from anyone else is only compared against it. The server used to advance
  position purely by wall-clock, which no real player can match (buffering, decode
  jitter) — so every client drifted, got a corrective seek, and the seek caused the
  rebuffer that produced the next drift: a self-reinforcing stutter that looked like
  the video randomly pausing.
- **Clock sync**: `Ping`/`Pong` carry four timestamps, so the client computes an
  NTP-style offset (`((t1-t0)+(t2-t3))/2`) and RTT without the two machines' clocks
  agreeing. The client keeps 8 samples and uses the **lowest-RTT** one (averaging
  would fold in queueing asymmetry). Greedy at 1s for 5 samples, then every 15s.
- **Correction happens on the client, by playback RATE, not by seeking.**
  `SessionUpdate` is treated as an ANCHOR (`position_secs` was true at
  `last_sync_ms`), which the client projects forward onto the synced clock to get
  the group target. A proportional controller then nudges speed — gain 0.15/s,
  clamped 0.96–1.04, 50ms deadband, actuated at most 1Hz, error smoothed (EWMA
  α=0.7). Rate changes neither flush the pipeline nor rebuffer, and Media3's Sonic
  processor preserves pitch, so a few percent is inaudible. Seeking is reserved for
  gaps over 4s (joining, scrubbing), followed by a 2s lockout.
  This mirrors ExoPlayer's own `DefaultLivePlaybackSpeedControl`.
- The server's seek correction remains as a backstop only. It is **damped**, because correcting by seeking is otherwise a
  positive feedback loop: a seek rebuffers, the rebuffer causes more drift, which
  triggers another seek. Widening the threshold alone only delays the onset. Three
  devices break the loop (values follow Syncplay and Jellyfin):
  - `MAX_DRIFT_SECS` (4s) — how far off counts as out of sync at all.
  - `DRIFT_SUSTAIN_MS` (3s) — the drift must PERSIST this long. A single late or
    stale sample can never move anyone.
  - `CORRECTION_LOCKOUT_MS` (2s) — after correcting, ignore that client's reports,
    so we don't measure the rebuffer our own seek just caused.
  - `SEEK_OVERSHOOT_SECS` (0.25s) — seek slightly PAST the target, since the seek
    itself takes time and landing exactly on target means arriving already late.
- Buffering: when a participant reports `Buffering` while the session is `playing` or
  `live`, its status becomes `buffering`. A `Ready` resumes it to `playing`.
- `session.status` values: `idle` (room open, no video selected), `live` (a video is
  picked but not yet started: set at creation and again whenever the room is repointed,
  with the position reset to 0), `playing`, `paused`, `buffering`, `ended`. Clients must
  not treat `live` as a pause at 0.
- **A session is a room, not a video.** `video_path`/`video_name` are `Option` in the
  domain and `None` for an idle room, so a room survives the end of whatever it was last
  pointed at instead of having to be recreated. On the wire both are still non-null
  strings (`""` when absent) because the Android DTO types them as non-null.
  An idle room accepts joiners and chat, but `update_playback` rejects it with
  "Pick a video before starting playback" — a moving playhead with nothing behind it is
  a state no client can follow.
- The desktop UI drives playback through the `update_watch_playback` Tauri command, which
  publishes to the same per-session channel so Android clients receive it.
- Session create/join/leave, chat, and changing the session's video remain REST;
  they are not WebSocket messages.
- **Host-only control**: sessions created with `host_only_control: true` reject
  `Play`/`Pause`/`Seek`/`Buffering`/`Ready` from non-hosts with an `Error`. `SyncCheck`
  and `Ping` stay open to everyone so followers can still be drift-corrected.
- Changing the session video (`POST /syncplay/sessions/:id/video`, or the
  `change_watch_video` Tauri command on desktop) is always host-only regardless of that
  flag, since it resets everyone's playhead to 0 and pauses. Both paths broadcast a
  `SessionUpdate`, and both resolve the video's duration — the HTTP path from the media
  DB, the Tauri path via `ffprobe` — so the room never shows a zero-length seek bar.

---

## Data Flows

### Pairing & Connection

```
Desktop generates pairing code + QR
    (host, port, name, pairing_code, scheme=https, cert_sha256)
→ Android scans QR → pins cert_sha256 → POST /api/v1/auth/pair (over TLS)
→ receives access token + refresh token
→ stores tokens and fingerprint on the server row → saves ServerHistory
```

The QR is the trust-bootstrapping channel: it tells the phone which certificate
to accept. **Pairing fails without a `cert_sha256`** rather than falling back
to an unvalidated connection.

**Manual pairing** is the fallback when the camera can't be used. The user types
the address, the pairing code and the certificate fingerprint, all shown on the
desktop's Pair screen (the fingerprint in groups of four). The fingerprint is
checked exactly as strictly as the QR's: the phone ignores spaces, colons,
dashes and case, but it needs all 64 hex digits, and the certificate that
answers must match them. A wrong fingerprint never pairs. The error says that
the computer that answered is not the one with that fingerprint and to check
the desktop's Pair screen; it never shows the fingerprint that answered.

On Android:

- Addresses are validated before any request (`ServerAddress`). The base-URL
  interceptor turns any URL it can't build into an `IOException`, so a bad host
  fails the request instead of crashing the app.
- The pairing request goes to the typed address on its own client, pinned to
  the typed fingerprint, so its TLS handshake always checks that fingerprint
  (a connection pooled for another server is never reused). The active
  server's address and pin change only after the desktop accepts the code.
- The pairing request has a 10 s connect timeout.
- Pairing and health-check failures get short messages ("Can't reach
  <host>:<port> ...", "Can't find <host> on this network ...").
- Connect is ignored while pairing runs and after it succeeds, so the
  single-use code is sent once.

**Offline desktop.** A failed health check (at launch, on Home, or on the
Connect Hub) never deactivates or forgets the paired server. The app opens
Home and shows the server as Offline with Retry. Only an explicit Disconnect
or Delete stops using it.

### TLS & certificate pinning

The desktop generates a self-signed certificate (ECDSA P-256) on first run and stores it
next to the database (`server-cert.pem`, `server-key.pem`, key mode `0600`).
The SQLite database file gets the same owner-only lock-down (`shared::tls::restrict_to_owner`,
called from `Database::new` right after the pool connects, on every launch —
not just when the file is first created).
The identity is **stable across restarts** — it is written once and reloaded —
because rotating it would invalidate every paired device's pin. A certificate
present without its key is reported as an error rather than silently
regenerated, for the same reason.

On Android, `PinnedTrustManager` (`core:network`) trusts exactly the pinned
fingerprint and nothing else. It deliberately does not consult the system trust
store: a public CA has no business vouching for a machine on the LAN, and
accepting one would reintroduce the attack pinning exists to prevent. With no
pin set it refuses everything — it fails closed, never open. A mismatch throws
`CertificatePinMismatchException` and a missing pin `NoCertificatePinException`;
neither message carries a fingerprint, and only debug builds log the expected
and presented values.

The hostname verifier is also overridden, which is not a weakening: the
certificate is bound to whatever IP the desktop had when it was generated, and
LANs reassign addresses. Identity comes from the pinned key, not the SAN list,
so a desktop whose IP changes keeps working without re-pairing while anything
whose fingerprint differs is still rejected.

The pin is checked on every request, not only at the handshake. OkHttp reuses
a pooled connection without a new handshake, so a network interceptor checks
the certificate of the connection each request is about to use. If it doesn't
match the current pin, nothing is sent, the connection is closed, and the
request is retried once on a new connection, whose handshake checks the
current pin. The hostname verifier checks the pin too, which covers resumed
TLS sessions, where the trust manager isn't called.

Everything the phone speaks to the desktop goes through this one pinned
client — REST, the SyncPlay WebSocket (`wss://`), media playback (media3's
`OkHttpDataSource`, not `DefaultHttpDataSource`, which uses the platform trust
store and cannot validate a self-signed certificate) and Coil thumbnails.
Pairing and the `/health` probe use per-call copies pinned to the fingerprint
of the server they talk to, so neither changes what the shared client trusts.

`BaseUrlProvider.setActiveServer(host, port, certSha256)` sets the base URL and
the pin together, in one call. They used to be separate and two call sites had
already drifted — hand-building an `http://` URL and never touching the pin —
so the combination is now unrepresentable.

**Migration.** Devices paired before this change have no stored fingerprint
(`servers.cert_sha256` is NULL after Room migration 2→3). They fail closed and
must pair again; there is no plaintext fallback, since offering one would let an
attacker force the downgrade.

### Video Folder Persistence

```
Desktop start → load AppSettings from <app_data_dir>/settings.json
  (app_data_dir = Tauri's per-OS app data directory, the same one the
  database, TLS key, and thumbnails already live in; independently
  computed in Settings::app_data_dir() as dirs::data_dir()/com.tunnelwand.desktop
  since Settings load before the Tauri AppHandle exists.
  First read after the move: if that path has no file yet but
  ~/.config/tunnelwand/settings.json (the pre-migration location) does,
  read from there and copy it forward -- the old file is left in place.)
→ video_folders restored into AppState.root_folders
→ Video serving validates path against all configured root folders
→ Browse lists the configured roots when no path is given
```

### Playback

```
Select video → PlayerViewModel (local download, else stream URL) → ExoPlayer
→ GET /api/v1/video/*path → stream
```

**Resume (Android).** Before loading, the player picks a start position: in a Watch
Together room, the session's position (projected forward while playing, and checked
again after the lookup below in case the room answered late); otherwise the newer by
last-watched time of `GET /history/progress` (3 s timeout) and this phone's Room record
(so progress made offline is not replaced by the desktop's older copy; the two times
come from different clocks), else the `startPositionMs` it was navigated with. A finished video (completed, or past 95%)
starts at 0. Nothing is saved until that video has reached ExoPlayer's ready state.
Returning from a player sub-screen keeps the loaded item and its position.

### Library Scan

```
Phase 1 (sync, returns immediately):
  Desktop recursive `std::fs::read_dir` walk over root folders → upsert file metadata to SQLite
  → ScanResult returned to caller. New rows get NULL thumbnail_path.

Phase 2 (background task, bounded parallelism = min(cores, 4)):
  SELECT rows WHERE thumbnail_path IS NULL → generate thumbnail per file
  → UPDATE thumbnail_path. Each external tool runs in spawn_blocking under
  a hard timeout (30s; LibreOffice 60s) so one slow/hung file can't stall
  the rest. Failed files stay NULL and are retried cheaply on next scan.

Thumbnail generation per media type:
  image  → ImageMagick convert (HEIF, WebP, TIFF, SVG, ...) → fallback ffmpeg
  video  → ffmpeg frame extraction at 1s
  audio  → ffmpeg album art extraction → fallback waveform image
  pdf    → pdftoppm (poppler-utils) → fallback ImageMagick convert
  docs   → LibreOffice headless export to PNG → ImageMagick resize
           (doc, docx, odt, ppt, pptx, odp, xls, xlsx, ods, rtf)
           NOTE: txt/csv excluded — each cold-started LibreOffice and froze
           scans on folders full of junk .txt files.
```

The `videos` table this scan populates is also reachable over HTTP as `GET /api/v1/videos` (see API Reference above) — read-only, and without the pagination/filter/search query params the Tauri-only `query_indexed_library` (desktop's own Library page) supports. A phone cannot trigger a scan, so on a desktop that has never scanned, the list holds only files a phone has saved progress, a favorite or a clip for.

### Chat

```
Send:    Android → POST /chat/send → chat_messages row (sender taken from the token)
Read:    Android → GET /chat/messages (limit default 50, max 500)
Desktop: Tauri commands list, read and send on the same table
```

### Opening a document on the phone

```
Tap a non-media file → offline download (GET /api/v1/video/*path, any file type)
→ ACTION_VIEW with a FileProvider content URI → another app
```

Paths in `/browse`, `/videos`, `/videos/search`, history, favorites and playlists are
absolute desktop paths, used by phones as identifiers. Android shows and shares them
only from the shared folder's name down.

### File Share

Desktop only: `share_file` / `list_shared_files` / `remove_shared_file` manage the
`shared_files` table. Nothing is transferred to or from a phone by this feature.

### SyncPlay (Watch Together)

```
Host: POST /syncplay/sessions (or the create_watch_session command)
→ Participant: POST /syncplay/join {invite_code}
→ Both open WSS /syncplay/sessions/:id/ws → server sends SessionUpdate
→ Host: Play/Pause/Seek → SyncManager updates the room → SessionUpdate to all
→ Android: SyncCheck every 4s; Ping/Pong for clock sync
→ Follower corrects by playback rate; server Seek only after sustained drift > 4s
→ Buffering pauses the room, Ready resumes it
→ POST .../leave removes the participant; an empty room is deleted.
  A leaving host hands the room to the longest-standing participant.
→ Between videos: host POSTs /sessions/:id/video → status `live`, position 0
  → SessionUpdate → room persists, everyone follows to the new video
```

The desktop entry point into a room is the library context menu ("Watch together" when
idle, "Play in session" when a room is running), not a filesystem path typed into a
form: `watchSession.watchTogether(path, name)` hosts a new room or (`playInSession`)
`POST`s `.../video` on the existing one, then returns to `/watchtogether`.

On Android, the entry point is Watch Together's "Choose something to watch" / "Change
video" (host-only — repointing is a host-only call), which sends the host to the file
browser in **picker mode** for that session id (`FileBrowserRoute(pickForSessionId)`,
`mobile/android/.../feature/files`) rather than a session-blind browse. Opening a video
from there launches `PlayerRoute(videoPath, watchTogetherSessionId = sessionId)`, and
the player's own repoint-on-open flow (`PlayerViewModel.connectWatchTogether` →
`repointSessionVideo` → `SyncPlayApi.updateSessionVideo`, i.e. the same
`POST /syncplay/sessions/:id/video` desktop calls) attaches it. More generally, opening
*any* video while already in a room repoints the room to it — the player falls back to
`SyncPlaybackClient.activeSessionId` (an app-wide singleton set whenever the Watch
Together screen or a prior player connects to a session) when it wasn't launched with an
explicit `watchTogetherSessionId`, so "pick a video for the session" is usually just
"open a video" even outside the picker-mode path above.

Both clients surface the running room outside its own screen, because a room the user
cannot see is a room they assume they left: the desktop's `SessionPill.svelte` (root
layout, outside `<main>`) and Android's `WatchSessionBar` (`TunnelWandNavHost`'s
`bottomBar`, driven by `SyncPlaybackClient.activeSession`). Both are hidden where they
would be redundant, render nothing when there is no room, and tap through to it. The active room is held in `src/lib/stores/watchSession.svelte.ts`
and surfaced app-wide by `SessionPill.svelte`, mounted in the root layout so it survives
navigation.

---

## Security

| Measure                                  | Status |
|------------------------------------------|--------|
| Path traversal prevention                | Done   |
| CORS allow-list (account backend; the desktop server sends no CORS headers) | Done |
| URL path validation                      | Done   |
| PASETO token-based API auth              | Done   |
| QR code pairing flow                     | Done   |
| Permission-based access                  | Done   |
| File upload path validation              | Done   |
| Audit logging                            | Done   |
| Rate limiting (pairing endpoint)         | Done   |
| Rate limiting (syncplay join)            | Done   |
| TLS (self-signed + fingerprint pinning)  | Done   |
| Manual pairing with the typed fingerprint (same pin check as QR) | Done |
| Cleartext traffic disabled on Android    | Done   |
| No HTTP logging in Android release builds (debug: headers only, secrets redacted) | Done |
| Input sanitization (device names)        | Done   |
| IP spoofing prevention (X-Forwarded-For) | Done   |
| At-rest encryption                       | TODO   |
| TLS for the Go account backend (terminate at a reverse proxy) | TODO |
| Account passwords (argon2id), rotating refresh tokens with reuse detection | Done |
| Account email verification and password reset | Done (API, web pages, reset request from desktop, Android and web) |
| Account rate limits (per IP, IPv6 /48, email, session; server-wide mail caps) | Done |
| Account deletion API                     | Done (password or fresh Google sign-in) |
| Google sign-in: account server and desktop app | Done |
| Connect Google to a password account (API, desktop Profile page) | Done |
| Google sign-in: Android (Credential Manager) | Done, unreachable while `ACCOUNTS_ENABLED = false`; not tried on a device |
| Account deletion in the Android app      | TODO   |

Android accounts are disabled (`ACCOUNTS_ENABLED = false`) until the account backend has TLS and the app has a delete-account action; the Android app currently makes no calls to it.

---

### Ownership and limits on the LAN API

Each item has a regression test in `src-tauri/src/security_tests/` (or beside the
code); changing one means changing its test.

- **Pairing:** the request carries `device_id` and a per-install `device_secret`
  (16–128 chars). A known id without its secret gets a new id; reserved ids
  (`desktop`, `host`, …) and duplicate names are refused. Re-pairing ends the
  earlier session (`sid` claim) and its refresh tokens. One pairing code is live at
  a time; regenerating, leaving the Pair screen or stopping the server cancels it.
- **Files:** only visible files under a configured library folder are served,
  listed or looked up (by path or id); anything else answers 403.
- **Ownership:** a phone lists, streams and deletes only its own clips and reads
  only its own audit entries. PIN-reset approval needs the owner's per-device
  permission (Devices page).
- **Connections:** 256 total, 32 per address, dropped after 10 minutes without a
  byte; 8 media streams per device, 32 total. Token endpoints: 30/min per address.
- **Work:** documents 25 MB per upload, 500 and 1 GB per device, 50 pages per
  merge; 5 pending clips per device; 5 watch rooms per host (50 total, 200
  messages, 12 h idle expiry); 10 join attempts per minute.

## Go Backend (`web/backend/`)

Account server for the mobile and desktop apps. It is self-contained: Postgres
for storage, SMTP for email, no external identity service. The apps work without
it; the media server in `desktop/` has its own pairing tokens and never calls it.

### Tech Stack
- **HTTP:** Hertz (CloudWeGo)
- **DB:** PostgreSQL via `database/sql` + pgx, SQL migrations embedded in the binary
- **Access tokens:** PASETO v4.local (`aidanwoods.dev/go-paseto`), 15 minutes
- **Password:** argon2id (19 MiB, 2 iterations)
- **Email:** SMTP (`net/smtp`), STARTTLS or implicit TLS

### Account API

All responses use the envelope `{status, message, timestamp, data}`; errors put
`{error_code}` in `data`. "Bearer" means `Authorization: Bearer <access token>`.

| Endpoint | Method | Auth | Description |
|---|---|---|---|
| `/api/v1/auth/signup` | POST | Public | `{email, username, password, platform?}`. 201 with credentials; 409 email or username taken |
| `/api/v1/auth/login` | POST | Public | `{email, password, platform?}`. 401 never says whether the email exists |
| `/api/v1/auth/refresh` | POST | Public | `{refresh_token}`. New pair; the old refresh token stops working |
| `/api/v1/auth/logout` | POST | Bearer and/or `{refresh_token}` | Revokes the session |
| `/api/v1/auth/forgot-password` | POST | Public | `{email}`. Same 200 whether or not the account exists |
| `/api/v1/auth/reset-password` | POST | Emailed token | `{token, password}`. Signs the account out everywhere and unlinks Google; the answer's message says when it removed Google |
| `/api/v1/auth/verify-email` | POST | Emailed token + password | `{token, password}`. 403 wrong password; the token stays usable |
| `/api/v1/auth/verify-email/resend` | POST | Bearer | Sends a new verification link. 403 for an account without a password, which could not use it |
| `/api/v1/me` | GET | Bearer | `{user_id, email, username, email_verified, platform, has_password, google_linked}` |
| `/api/v1/me` | DELETE | Bearer + `{password}` or a fresh Google sign-in | Deletes the account, its sessions and tokens. 403 wrong password or Google account. See [Google sign-in](#google-sign-in) |
| `/api/v1/me/google` | POST | Bearer + `{password}` and a fresh Google sign-in | Connects Google to the account. See [Google sign-in](#google-sign-in) |
| `/api/v1/me/sessions` | GET | Bearer | `[{id, platform, ip_address, created_at, last_used_at, current}]` |
| `/api/v1/me/sessions/:id` | DELETE | Bearer | Revokes one of the caller's sessions |
| `/api/v1/auth/social/google/nonce` | POST | Public | `{platform?}` → `{nonce, client_id, expires_in}`. 503 if Google is not configured for the platform |
| `/api/v1/auth/social/google` | POST | Public | `{nonce, platform?}` plus `{id_token}` or `{code, code_verifier, redirect_uri}`. 200 with credentials, and a `notice` to show if an existing account was linked or replaced |
| `/api/v1/auth/social/:provider`, `/api/v1/auth/oauth/config` | POST, GET | — | 501 `NOT_SUPPORTED`: Google is the only provider |
| `/reset-password`, `/verify-email` | GET | Public | Pages the emailed links open |
| `/forgot-password` | GET | Public | Page that asks for a reset link |
| `/health`, `/ping` | GET | Public | Health check with DB status, liveness |

Other statuses: 400 invalid input or dead email link, 429 rate limited (with
`Retry-After`), 503 email not configured or (forgot, resend) mail queue or cap
full.

**Credentials** (signup, login, refresh)
```json
{ "status": "success", "message": "Login successful",
  "data": { "user": { "id": "uuid", "email": "...", "username": "...", "email_verified": false },
            "token": "v4.local.xxx", "refresh_token": "...", "expires_in": 900 } }
```

### Google sign-in

The only social provider. Setup: [`account-setup.md`](guides/account-setup.md#google-sign-in).

```
App                    Account server                 Google
 |-- POST social/google/nonce -->|  stores SHA-256(nonce), 10 min
 |<-- {nonce, client_id} --------|
 |
 | Desktop: system browser, PKCE S256 + state + nonce ------------->|
 |          redirect to http://127.0.0.1:<port>/callback <--- code -|
 | Android: Credential Manager (web client ID + nonce) <- ID token -|
 |
 |-- POST social/google -------->|
 |   desktop: code, code_verifier,|-- code + client secret ------->|
 |            redirect_uri, nonce |<------------------- ID token --|
 |   android: id_token, nonce     |  verify, use up the nonce
 |<-- access + refresh token ----|
```

**ID token checks:** RS256 signature against Google's published keys (fetched
from `www.googleapis.com/oauth2/v3/certs`, cached, refetched for an unknown key
ID); issuer `accounts.google.com`; exactly one audience, the web client ID for an
`id_token` and the desktop client ID for a `code`; expiry; the nonce equals the
request's, was issued by this server and is unused; `email_verified` is true.
Keys that cannot be fetched give 503, not 401.

**Which account:** the Google subject (`sub`) identifies the person; a later
change of their Google address changes nothing. On the first sign-in of a subject:

| Existing account with the address | Google runs the mailbox (`@gmail.com`, `@googlemail.com`, or `hd` set) | Any other address |
|---|---|---|
| None | New account, address verified, no password | New account, address **not** verified, no password; the address is mailed |
| Address verified, no Google linked | Linked; the password keeps working | 409, sign in with the password |
| Address never verified | **Deleted** with its password, Google link and sessions, and a new account made | 409 |
| Address verified, linked to another Google subject | 409 | 409 |

An unverified account may have been made by anybody who typed the address, so it
is never linked: the Google owner gets a new account and whoever made the old one
is signed out at once. For other addresses Google only checked ownership at some
point in the past, so it does not open an existing account, and an account made
that way has not proved the address: the current holder takes it over with a
password reset, and Google's later owner of the domain replaces it.

**Telling people:** when a sign-in links or replaces an account, the response
carries a `notice` and the address is mailed; a new account for an address
Google does not run is mailed too. These messages count against the
verification mail cap, and none is sent without SMTP. Linking leaves the
password and sessions in place: if an address was given to somebody else, the
former holder keeps access until the new one resets the password, which the
notice says.

**Connecting Google** to a signed-in account: `POST /api/v1/me/google` with
`{password, nonce}` plus `id_token` or the code fields. The Google account must
have the account's own email address, and for an address Google does not run the
account must be verified already (a password reset does that). Connecting an
authoritative address marks it verified. 403 wrong password, other address or
failed Google sign-in (never 401, which means the access token); 409 if either
side is already connected elsewhere. The desktop Profile page offers it.

A password reset unlinks Google, because it hands the account to whoever reads
the address now. The reset email and page say so beforehand. A Gmail or
Workspace user is linked again by their next Google sign-in; anybody can
connect it again from the desktop Profile page.

**Deleting with Google:** `DELETE /api/v1/me` with `{provider: "google", nonce}`
plus `id_token` or the code fields. The subject must be the linked one. The
single-use nonce is at most 10 minutes old, so the sign-in is a fresh one.
Neither app has a delete button yet.

`platform` is `desktop` (default), `android`, `ios` or `web`. Usernames are 3-32
of `A-Z a-z 0-9 _ . -`, unique without regard to case; passwords are 8-256
characters. Emails are stored lower-cased.

### Sessions and tokens

- One row per signed-in device. Every authenticated request checks that the
  session is live, so logout, revoke, password reset and account deletion take
  effect immediately, not when the access token expires.
- Refresh tokens are random, stored as SHA-256, and rotated on every use.
  Presenting one that was already rotated revokes the session. Clients must
  therefore never refresh in parallel. A session expires `REFRESH_TOKEN_TTL`
  (30 days) after its last refresh.
- Verification links live 24 hours, reset links 30 minutes. Both work once, and a
  newer link voids the older one. The token sits in the URL fragment, which
  browsers never send, so it stays out of server and proxy logs.
- Signing in does not require a verified email. A password sign-up is never
  linked or merged by email (Google sign-in links only as described above). If
  somebody registers an address they do not own, its owner
  cannot verify that account by following the mailed link (verification needs
  the account's password) and takes it over with a password reset, which signs
  the squatter out. The reset can be asked for from the desktop Profile page,
  the Android Forgot Password screen or `/forgot-password`, which the
  verification mail links to. The username stays what the squatter chose; the
  owner can delete the account and sign up again.
- Signup does answer "already registered" for a taken email or username; login
  and forgot-password reveal nothing.

### Rate limits

Fixed windows, counted in Postgres, so they survive restarts. Keys are HMACs
under a secret derived from `PASETO_SYMMETRIC_KEY` (so with the random
development key they start over with the server). IPv6 clients are counted
per /64, and per /48 at four times the per-IP number.

| Action | Per IP | Per email |
|---|---|---|
| Signup | 10 / hour | 5 / hour |
| Login | 30 / 15 min | 10 / 15 min (cleared by a successful sign-in or a reset) |
| Forgot password | 10 / hour | 3 / hour |
| Resend verification | 10 / hour | 3 / hour |
| Delete account | 20 / 15 min | 5 / 15 min |
| Google nonce | 60 / 15 min | |
| Google sign-in | 30 / 15 min | |
| Connect Google | 20 / 15 min | 5 / 15 min |
| Refresh, logout | 120 / 15 min each | |
| Reset password | 20 / hour | |
| Verify email | 30 / hour | 10 / hour |

One session can be issued 30 refresh tokens per 15 minutes; past that, refresh
answers 429 and the token stays valid. Reuse is detected regardless.

Outgoing mail is capped for the whole server, per hour: 100 verification
messages (Google account notices included), 100 resets for verified accounts,
50 resets for unverified ones.
Verification and reset mail have separate queues (2 workers, 100 places each).
Past the verification cap, sign-up still succeeds without mail and resend
answers 503. Past a reset cap, forgot-password still answers 200 (anything else
would reveal the account) and logs a warning. The caps bound abuse; they do not
stop an attacker from using up the verification and unverified-reset budgets.

The login limit per email is counted for each client network (10 per 15 minutes),
so a stranger who knows an address cannot lock its owner out from another network.
Across all networks together the address is limited to ten times that. A password
reset clears it.

### Beta waiting list

The website's form on `tunnelwand.com` posts to one public route:

| Method | Path | Body | Answers |
|---|---|---|---|
| POST | `/api/v1/beta/signups` | `{email, computer, phone, model}` as `application/json`, 2 KB at most | 200 for a new and a listed address alike; 400, 413, 415, 429 (`Retry-After`), 500 |

- `email` is a bare address (254 bytes), stored lower-cased; `computer` is
  `Windows`, `Linux` or `Mac`; `phone` is `Android` or `iPhone`; `model` is
  optional, 80 printable characters, and dropped for an iPhone.
- A repeat address replaces the earlier answers. Whoever knows an address can
  do that; nothing is emailed or confirmed.
- Limits: 10 per hour per IP (an IPv6 /48 may do four times that) and 5 per hour
  per email, counted in `auth_rate_limits`.
- CORS: only `WAITLIST_ALLOWED_ORIGINS` (default `https://tunnelwand.com`, plus
  localhost in development), without credentials. The site origin gets no access
  to the account API, and `CORS_ALLOWED_ORIGINS` does not apply to this route.
- No route reads or deletes entries; the owner uses
  [SQL](guides/account-setup.md#beta-waiting-list).
- Nothing sent by the visitor is logged.
- The site falls back to a prefilled `mailto:` if the request fails for any
  reason. `index.html`'s CSP lists the API host in `connect-src`.

### Configuration

See `web/backend/.env.example`. The client IP is the connection's, and
`X-Forwarded-For` is read only from peers in `TRUSTED_PROXIES` (entries may
carry a port). With `APP_ENV`
other than `development` the server does not start without
`PASETO_SYMMETRIC_KEY`, `TRUSTED_PROXIES` (a list, or `none`), `SMTP_HOST`,
`SMTP_FROM` and an https `APP_URL`. In development, with `SMTP_HOST` empty,
accounts work, no mail is sent and forgot-password answers 503. The server
speaks plain HTTP; put TLS in front of it.
A number, boolean or duration that cannot be read stops the start, naming the
variable, as does a `.env` file that is malformed.

A request is cancelled, with its database work, after `SERVER_WRITE_TIMEOUT`
(30 s), and an email job after a minute. At start, connecting
gives up after 30 s and migrating, including the wait for another instance, after
5 minutes.

### Layout
```
cmd/main.go                 start-up; `migrate` applies migrations and exits
internal/app/router.go      Hertz server, CORS, health
internal/app/auth.go        composition root of the auth feature
internal/app/waitlist.go    composition root of the waitlist feature
internal/app/features/waitlist/
                            beta waiting list: domain/, usecase/, adapter/
internal/app/features/auth/
  domain/                   entities, rules (validation, rate limits), errors
  usecase/                  one file per use case; ports.go and repository.go
                            are the interfaces it needs; email queue
  adapter/httpapi/          routes, handlers, response JSON, web pages (web/)
  adapter/postgres/         the repository: SQL, transactions, row locks
  adapter/security/         argon2id passwords, PASETO access tokens
  adapter/google/           ID token verification, code exchange
internal/app/shared/        response envelope, key resolution
internal/config/            environment configuration
internal/database/          connection and migrations (migrations/*.sql)
internal/mail/              SMTP sender
internal/clientip/          trusted-proxy client IP resolution
```

### Layering

The auth feature follows Clean Architecture. Dependencies point inward:

```
adapter/*  ──▶  usecase  ──▶  domain
```

- `domain` imports the standard library only.
- `usecase` imports `domain`, the standard library (not `database/sql` or
  `net/http`) and `google/uuid`. Anything else it needs is an interface it
  declares itself: `Repository` and `Tx`, `Mailer`, `PasswordHasher`,
  `TokenIssuer`, `GoogleVerifier`, `Clock`.
- Adapters implement those interfaces, or drive the use cases (`httpapi`).
  JSON field names and status codes exist only in `httpapi`, SQL only in
  `postgres`.
- Only `internal/app` knows every layer.

The use cases decide what belongs in one transaction (`Repository.InTx`) and
which rows are locked; `adapter/postgres` supplies the statements.
`features/auth/architecture_test.go` fails the build if an inner layer gains an
outward import.

### Database
- PostgreSQL on port 5433 (docker-compose, bound to 127.0.0.1)
- Tables `auth_users` (`password_hash` and `google_subject`, at least one set),
  `auth_sessions`, `auth_refresh_tokens`, `auth_email_tokens`,
  `auth_google_nonces`, `auth_rate_limits`, `beta_signups`; applied migrations are listed in `tw_schema_migrations`
- Migrations run at startup unless `AUTO_MIGRATE=false`
- Dead rows are purged at start and hourly: expired or revoked sessions and
  email tokens after a day, rotated refresh tokens after `REFRESH_TOKEN_TTL`,
  rate-limit counters after an hour, Google nonces once expired. Deleting an account removes its sign-in,
  verification and deletion counters at once
- Mail errors are logged as SMTP status codes only, never the server's text

### Tests
`GOWORK=off go test ./...` in `web/backend/`. The tests that need Postgres are
skipped unless `TEST_DATABASE_URL` is set; each uses a schema of its own (see
`internal/app/harness_test.go`). CI provides Postgres, so they run there. The
use-case tests in `features/auth/usecase/` use fakes and need no database.
