# Desktop E2E Testing

End-to-end tests for the **desktop** side of TunnelWand — the Tauri app
(`desktop/tunnelwand-desktop/`) and the HTTPS API it exposes. For the Android
client see [`e2e-android.md`](e2e-android.md). For the broad manual release
checklist see [`manual-testing.md`](manual-testing.md).

There are three layers, cheapest first:

| Layer | What it drives | Needs a running server? | Needs a pairing code? |
|---|---|---|---|
| **WebdriverIO UI suite** | The Tauri webview UI (auth, nav, home, account, pages) | the Vite dev server (it builds + launches the app itself) | no |
| **API smoke test** | A quick pass over the main endpoints | yes | yes |
| **Happy-path API journey** | The full user journey as asserted steps | yes | yes |

The UI suite and the API tests are complementary: WebdriverIO checks the desktop
*UI renders*; the scripts check the *API contract* end-to-end. Unit and integration tests are
separate: `cargo test` in `src-tauri/` and `npm test` in
`desktop/tunnelwand-desktop/`.

---

## Prerequisites

- Rust (stable), Node.js + npm — same as the dev build.
- `curl`, `jq` — for the API scripts.
- A populated library so browse/stream steps find a video — run
  [`scripts/fetch-test-media.sh`](../../scripts/README-test-media.md) and add
  `test-media/` as a library folder (see [Test media](#test-media) below).
- For the UI suite only: `cargo install tauri-driver`.

---

## 1. WebdriverIO UI suite

`desktop/tunnelwand-desktop/e2e/` — WebdriverIO + [Tauri
Driver](https://v2.tauri.app/develop/tests/webdriver/), **19 spec files**. It
checks the SvelteKit UI inside the real app; it does **not** pair or stream.

| Spec | Covers |
|---|---|
| `01-auth` | Unlock view and first-run 6-digit PIN setup, guest dialog, Account form validation |
| `02-navigation` | Section rail, sections and tabs |
| `03-dashboard` | Home |
| `04-profile` | Settings → Account as guest, sign out |
| `05-v1-pages` | Every route renders |
| `06-recovery-reset` | Recovery-key reset and reset-local-profile guards (skips if not applicable) |
| `07-playlists`, `08-clips` | Page, create/delete flows |
| `10-watchtogether` | Create, leave/end a session |
| `11-chat` … `18-search` | Chat, notifications, audit log, file share, downloads, favorites, history, search |
| `19-player` | Missing/invalid video states and controls |
| `20-settings` | Structure, server controls, auto-start toggle, security section |

### Run it

```bash
cargo install tauri-driver          # one-time, if not already installed
cd desktop/tunnelwand-desktop/e2e
npm install
npm test                            # builds the debug binary, runs all specs
npm run test:headless               # same, wrapped in xvfb-run (no display / CI)
```

`wdio.conf.js` does the wiring for you: `onPrepare` runs `cargo build` for the
`src-tauri` debug binary, `beforeSession` spawns `tauri-driver` on port `4444`
(capability `browserName: 'wry'`), and both are torn down after the run. The
reporter is `spec`; per-test timeout is 30 s.

### Notes / gotchas

- If you see `tauri-driver error` or it exits immediately, it isn't installed —
  `cargo install tauri-driver`.
- The suite builds with plain `cargo build`, so the app loads the dev URL: have
  `npm run dev` running on `:1420`.
- The suite drives your real app profile (data directory and settings). `cargo test`
  does not: it uses throwaway directories and never opens the keyring.
- Selectors use `data-testid` and visible text / so UI changes can
  break specs — update the spec alongside the UI.
- **Not covered:** pairing with a device, real library scan, clip-with-crop.

---

## 2. API smoke test

`scripts/api-smoke-test.sh [BASE_URL] [PAIRING_CODE]` — health, pair, audit log,
notifications, downloads, clips, chat, video info (if the fixtures exist),
favorites, history, browse and watch-together, then revokes the refresh token.
Per-endpoint pass/fail; bails on first failure.

```bash
# Generate a pairing code in the desktop's Add a phone view first.
./scripts/api-smoke-test.sh https://127.0.0.1:3030 ABCD-EFGH
```

Read [HTTPS and ports](#https-and-ports) before running any script.

---

## 3. Happy-path API journey

`scripts/happy-path-e2e.sh [BASE_URL] [PAIRING_CODE]` — the **full user journey**
as 11 sequential steps. Core steps bail on failure with the response body; some
(progress, favorites, watch-together, chat) only warn:

```
health → pair → browse → stream (HEAD) → progress → favorites
       → watch-together → chat send → clip create → list-contains
       → delete → revoke
```

```bash
./scripts/happy-path-e2e.sh https://127.0.0.1:3030 ABCD-EFGH
```

It auto-discovers content: it browses the library root and picks the first
`.mp4/.mkv/.webm/.mov` it finds — so a **populated library is required** for the
browse/stream/clip steps to pass.

---

## 4. API edge cases / security

`scripts/api-edge-cases.sh [BASE_URL]` — the **unhappy paths** the smoke/journey
scripts don't cover. It
**self-pairs** via the dev pair-code endpoint, so no manual code:

```bash
./scripts/api-edge-cases.sh https://127.0.0.1:3030
```

Covers:
- **Auth**: protected routes reject missing/malformed tokens (401); pairing with
  invalid/empty/missing/malformed code; a code is single-use (reuse rejected).
- **Refresh/revoke lifecycle**: refresh rotates (old token rejected); revoke
  needs a `{refresh_token}` body (415 without); revoking a refresh token blocks
  further refresh and ends the session, so its access token is refused too.
- **Security**: path traversal on `/video/*` (raw, %-encoded, double-encoded) and
  `/thumbnail/*` is denied; `browse?path=/`, `/etc`, `../../..` → 403.
- **Streaming**: HEAD, `Range: bytes=0-99` → 206, range-beyond-EOF → 416,
  nonexistent file → 404.
- **Validation**: `/clips` empty body / malformed JSON / start>end → 4xx.
- **Rate limiting**: rapid `/pair` attempts → 429 (10 per 60s).

Note: `browse?path=/` is the *filesystem* root (403); the library root is the
**empty path**. `POST /auth/revoke` needs a `{refresh_token}` JSON body.

### Focused scripts

Each takes `[BASE_URL]` (default `https://127.0.0.1:3030`):
`browse-security-e2e.sh`, `chat-e2e.sh`, `clips-crop-e2e.sh`,
`concurrency-e2e.sh`, `favorites-history-e2e.sh`, `library-fixture-e2e.sh`,
`notifications-audit-e2e.sh`, `recovery-e2e.sh`, `system-stats-e2e.sh`,
`watchtogether-e2e.sh`.

## Test media

The browse/stream/clip steps need real files. The fixture corpus is **not
committed** (it's ~150 MB of binaries, gitignored); regenerate it per machine:

```bash
./scripts/fetch-test-media.sh                  # download samples + ffmpeg-generate the rest
SKIP_DOWNLOAD=1 ./scripts/fetch-test-media.sh  # fully offline
```

Then add `…/tunnelwand/test-media` as a library folder in the app and trigger a
scan. Full coverage table + security test cases:
[`scripts/README-test-media.md`](../../scripts/README-test-media.md).

---

## HTTPS and ports

The desktop server serves **HTTPS only**, with a self-signed certificate. The
`api-*`, happy-path and focused scripts default to `https://127.0.0.1:3030` and
skip certificate validation (`curl -k`), so point them at your own machine only.
Pass another `BASE_URL` if you changed `server_port` in Settings.

The scripts change data on the server they run against (pairings, clips, chat,
history). Run them against a test profile, not the one you use.

---

## Generating a pairing code

The smoke and happy-path scripts need a fresh pairing code (format `XXXX-XXXX`,
single use, expires after 5 minutes):

1. Run the desktop app, open **Devices → Add a phone**.
2. Copy the code shown.
3. Pass it as the second arg, or via `PAIRING_CODE=…` in the environment.

### Dev-only pair-code endpoint

For **automated** e2e (so no human reads the code), **debug builds** expose
a loopback-only endpoint that mints a code:

```bash
curl -sk https://127.0.0.1:3030/api/v1/auth/pair-code | jq -r .pairing_code
# -> e.g. 8BER-FGA6
```

Guards (it can never weaken a real install):
- **`#[cfg(debug_assertions)]`** — compiled into debug builds only, absent from
  release bundles.
- **Loopback-only** — rejects any client whose IP isn't `127.0.0.1`/`::1` (a
  device on the LAN cannot mint codes; the emulator's `10.0.2.2` host alias
  presents as loopback). Defined as `pair_code_handler` in
  `features/auth/handlers.rs`, wired in `features/server/router.rs`.

The Android helper `scripts/maestro-pair.sh` uses this to pair a device
end-to-end — see [`e2e-android.md`](e2e-android.md#running-across-devices-device-matrix).

---

## What desktop E2E does NOT cover yet

- **Pairing through the UI** — no WebdriverIO test pairs a device or scans a library.
- **Video playback** — no test asserts that frames are rendered.
- **No CI run** — neither the WebdriverIO suite nor the API scripts run in CI.

## Missing Desktop E2E Scenario Backlog

This backlog lists scenario ideas. Check the existing specs and scripts first;
some are already partly covered. Prefer stable `data-testid` selectors for new UI.

### Expanded Desktop WebdriverIO Flow Catalog

Use these as a naming plan for future specs or nested `describe` blocks.

#### Auth, Profile, and Account Flows

| Proposed spec/flow | Scenario |
|---|---|
| `auth-first-launch-create-view` | Clean profile opens the PIN setup view. |
| `auth-switch-login-create` | Switch between sign in and create account (Settings → Account). |
| `auth-login-validation` | Empty, invalid email, short password (account login); incomplete/incorrect 6-digit PIN (local unlock). |
| `auth-create-validation` | Account signup: empty fields, username empty, password short, mismatch. PIN setup: non-6-digit PIN, PIN mismatch. |
| `auth-guest-cancel` | Guest dialog cancel returns to setup. |
| `auth-guest-confirm` | Guest confirm reaches app shell. |
| `auth-backend-unavailable` | Backend failure shows non-crashing error. |
| `profile-guest-state` | Guest badge/info and no account-only sessions. |
| `profile-account-state` | Account row when backend login succeeds. |
| `profile-security-link` | PIN link opens Settings. |
| `profile-sign-out` | Sign out returns to auth. |

#### Shell and Navigation Flows

| Proposed spec/flow | Scenario |
|---|---|
| `nav-all-primary-links` | Home, Library, Devices, Activity, Settings and their tabs. |
| `nav-active-state` | Active dot/style follows route. |
| `nav-history-back-forward` | Browser back/forward works across routes. |
| `nav-route-reload` | Reload each v1 route and assert no crash. |
| `nav-unknown-route` | Unknown route renders safe fallback. |
| `nav-narrow-window` | Narrow (760 px) window remains usable. |
| `nav-keyboard-tab-order` | Keyboard focus reaches nav links. |
| `nav-long-user-email` | Long account/guest text truncates safely. |

#### Server and Settings Flows

| Proposed spec/flow | Scenario |
|---|---|
| `server-start-stop` | Start server, status Running, Stop server, status Stopped. |
| `server-rapid-toggle` | Rapid start/stop does not duplicate listener. |
| `server-invalid-port` | Invalid port validation. |
| `server-occupied-port` | Occupied port shows error. |
| `server-port-change` | Save new port and start on new port. |
| `server-health-visible` | Home shows whether sharing is on. |
| `settings-load-save` | Change and save settings. |
| `settings-add-folder` | Add library folder through picker or test hook. |
| `settings-remove-folder` | Remove folder and verify state. |
| `settings-duplicate-folder` | Duplicate folder behavior. |
| `settings-inaccessible-folder` | Inaccessible folder error. |
| `settings-reset-profile` | Reset local profile clears expected state. |
| `settings-reset-app-data` | Reset app data clears expected state. |

#### Pairing and Device Flows

| Proposed spec/flow | Scenario |
|---|---|
| `pair-code-renders` | Pair page renders QR and code. |
| `pair-regenerate-code` | Regenerate/refresh code changes visible code. |
| `pair-code-expiry-copy` | Expiry/copy UI behaves as expected. |
| `pair-device-list-empty` | Empty paired-devices state. |
| `pair-device-appears-after-api-pair` | API pair causes device row in UI. |
| `pair-remove-one-device` | Remove selected device. |
| `pair-revoke-all-cancel` | Cancel revoke all. |
| `pair-revoke-all-confirm` | Confirm revoke all clears list. |
| `pair-long-device-name` | Long device name truncates safely. |
| `pair-device-metadata` | Manufacturer/model/last-seen display if available. |

#### Library, Browser, Search, and Media Flows

| Proposed spec/flow | Scenario |
|---|---|
| `library-empty-state` | No folders/videos state. |
| `library-scan-test-media` | Scan `test-media/` and assert stats/list changes. |
| `library-rescan-idempotent` | Rescan does not duplicate entries. |
| `library-remove-file-rescan` | Removed file disappears after rescan. |
| `library-add-file-rescan` | New file appears after rescan. |
| `browser-root` | Browse root folder. |
| `browser-nested` | Browse nested folder and go back. |
| `browser-many-items` | Scroll pagination folder. |
| `browser-long-unicode-names` | Long/unicode names render. |
| `search-exact` | Exact query returns item. |
| `search-partial` | Partial query returns item. |
| `search-empty` | Empty query behavior. |
| `search-no-results` | No results state. |
| `thumbnail-video` | Video thumbnail or fallback. |
| `thumbnail-image` | Image thumbnail. |
| `thumbnail-document` | PDF/doc thumbnail or fallback. |
| `thumbnail-corrupt` | Corrupt file fallback. |
| `local-video-url-valid` | Valid local video URL opens. |
| `external-player-list` | Player list loads. |

#### Favorites, History, and Playlists Flows

| Proposed spec/flow | Scenario |
|---|---|
| `favorites-empty` | Empty favorites state. |
| `favorites-add` | Add favorite and assert list. |
| `favorites-remove` | Remove favorite and assert list. |
| `favorites-clear` | Clear all favorites. |
| `history-empty` | Empty history state. |
| `history-progress` | Record progress through command/API and assert UI. |
| `history-delete-one` | Delete one history entry. |
| `history-clear` | Clear all history. |
| `continue-watching` | Continue Watching list shows partial progress. |
| `playlist-empty` | Empty playlists state. |
| `playlist-create` | Create playlist. |
| `playlist-rename` | Rename playlist. |
| `playlist-delete` | Delete playlist. |
| `playlist-add-remove-video` | Add/remove video. |
| `playlist-reorder` | Reorder videos. |

#### Feature Page Flows

| Proposed spec/flow | Scenario |
|---|---|
| `chat-empty` | Chat empty device state. |
| `chat-send` | Send message and assert history. |
| `chat-long-unicode` | Long/unicode message layout. |
| `fileshare-empty` | Empty shared-files state. |
| `fileshare-share-remove` | Share/remove file if UI supports it. |
| `clips-empty` | Empty clips state. |
| `clips-create-valid` | Create valid clip. |
| `clips-create-crop` | Create crop clip. |
| `clips-invalid-range` | Invalid range error. |
| `clips-delete` | Delete clip. |
| `downloads-empty` | Empty downloads state. |
| `downloads-statuses` | Pending/downloading/completed/failed/paused render. |
| `downloads-delete` | Delete download row. |
| `watch-empty` | Empty Watch Together sessions. |
| `watch-create` | Create session. |
| `watch-join-invalid` | Invalid code error. |
| `watch-message` | Send session message. |
| `watch-leave-end` | Leave/end session. |
| `audit-list-clear` | Audit list and clear. |
| `notifications-list-read-clear` | Notifications list, mark read, clear. |

#### Security, Recovery, and Accessibility Flows

| Proposed spec/flow | Scenario |
|---|---|
| `password-set-verify-remove` | Desktop PIN (6-digit) lifecycle. |
| `password-wrong` | Wrong PIN error. |
| `recovery-key-success` | Recovery key reset (sets a new 6-digit PIN). |
| `recovery-key-failure` | Wrong recovery key failure. |
| `recovery-mobile-pending` | Mobile recovery challenge pending UI. |
| `recovery-mobile-approved` | Android approval updates desktop. |
| `a11y-keyboard-primary` | Keyboard can reach primary actions. |
| `a11y-dialog-focus` | Modal focus/escape behavior. |
| `a11y-tooltips` | Icon-only controls have names/tooltips. |
| `layout-long-text` | Long names/paths do not overlap. |
| `layout-min-window` | Minimum usable window. |
| `errors-no-secret-leak` | Errors do not expose tokens/secrets/raw panics. |

### Desktop API Scripts Still To Write

| Proposed script | Scenario |
|---|---|
| `auth-negative-e2e.sh` | Pair/refresh/revoke negative cases and token authorization matrix. |
| `video-range-e2e.sh` | Range seek, invalid range, HEAD/GET behavior, content headers. |
| `playlist-e2e.sh` | Playlist CRUD, add/remove/reorder (through the UI; there is no playlist HTTP API). |
| `fileshare-e2e.sh` | Share/remove behavior (through the UI; there is no file share HTTP API). |
| `desktop-reset-e2e.sh` | Reset profile/data and verify media files are not deleted. |

### P0 API Script Coverage To Add

Extend `scripts/api-smoke-test.sh` or create focused scripts when one endpoint
needs several negative cases. These are missing today.

- [ ] Auth pair missing body, invalid JSON, blank code, wrong code, expired code, reused code.
- [ ] Auth refresh valid token, invalid token, refresh after revoke.
- [ ] Protected endpoints without token, malformed token, revoked token.
- [ ] Pairing device metadata sanitization: long name, HTML/script name, missing optional metadata.
- [ ] Browse default root, explicit root, unknown root, invalid path, encoded spaces/unicode.
- [ ] Browse path traversal: `../`, encoded `%2e%2e`, absolute path outside root, null-byte encoded path.
- [ ] Video streaming 200/206 behavior, invalid range, missing file, unicode path, special URL characters.
- [ ] Thumbnail missing path, unsupported file, path traversal.
- [ ] Favorites add/remove/status: duplicate add, non-favorite remove, missing path, missing file.
- [ ] History progress: invalid JSON, blank path, negative position, position greater than duration, invalid delete ID.
- [ ] Audit log pagination/limit/offset and invalid query params.
- [ ] Notifications mark-read/clear idempotency.
- [ ] Downloads status filter and invalid delete ID.
- [ ] Clips create: video path flow, video ID flow, crop flow, negative start, end before start, crop outside bounds, delete invalid ID.
- [ ] Chat devices reflect paired devices; messages missing/unknown device; send blank/long/unicode content.
- [ ] Watch Together create with video path, invalid video path, get unknown session, join blank/invalid code, leave twice, message blank/long.
- [ ] System stats auth behavior and response shape.
- [ ] Recovery challenge list/approve success, unknown challenge, expired challenge, consumed challenge.

### P0 Full UI + API Journeys To Add

The existing `happy-path-e2e.sh` is API-only. These journeys are still missing.

- [ ] Desktop UI: first launch → guest mode → start sharing → add library folder → scan → Add a phone shows a code.
- [ ] Desktop UI + API: generate code in UI → redeem via API → device appears in UI.
- [ ] Desktop UI + Android: generate code in desktop UI → Android Maestro pairs → desktop paired-device list updates.
- [ ] Desktop UI + API: create clip from API → clip appears in desktop UI → delete from UI → API list no longer contains it.
- [ ] Desktop UI + API: create Watch Together session from UI → API joins by code → UI participant/message state updates.
- [ ] Desktop UI + API: send chat from API → desktop Chat UI displays it.
- [ ] Desktop UI + API: notifications/audit events generated by API actions appear in UI.
- [ ] Desktop UI + API: revoke device from UI → protected API with old token fails.

### Desktop E2E Media Corpus Coverage To Add

Use `test-media/` from `scripts/fetch-test-media.sh`.

- [ ] Library scan covers MP4, MKV, WebM, MOV, AVI, TS.
- [ ] Library scan covers HEVC, AV1, VP9.
- [ ] Library scan covers portrait/rotated/60 fps/4K files.
- [ ] Library scan covers video-only and multi-audio-track files.
- [ ] Library scan covers embedded and sidecar subtitles.
- [ ] Library scan covers MP3, M4A/AAC, FLAC, WAV, OGG, Opus.
- [ ] Library scan covers JPG, PNG, BMP, TIFF, WebP, animated GIF/WebP.
- [ ] Library scan covers PDF, Office/OpenDocument files, TXT/CSV/MD/JSON, EPUB.
- [ ] Library scan covers zero-byte, no-extension, corrupt/truncated, spaces, unicode, deep nested folders.
- [ ] Thumbnail generation covers video, image, audio fallback, PDF/doc fallback, corrupt failure.
- [ ] Video streaming covers range requests on long seek file.
- [ ] Clip creation covers start/middle/end of video and crop output.

### Desktop Non-Functional E2E To Add

- [ ] App packaged build launches: AppImage, DEB, RPM where in scope.
- [ ] Settings/library/device data persists after desktop app restart.
- [ ] Reset local app profile clears expected state and does not delete original media.
- [ ] Server start/stop repeated rapidly does not create duplicate listeners.
- [ ] UI remains responsive during library scan.
- [ ] Large library scroll/search remains usable.
- [ ] Narrow window remains usable.
- [ ] Keyboard navigation reaches sidebar, forms, dialogs, and destructive actions.
- [ ] Dialog focus/escape behavior works.
- [ ] Error messages do not expose tokens, secrets, raw panics, or SQL internals.
- [ ] Desktop handles an unavailable database.
- [ ] Desktop handles read-only app data directory with clear error.
- [ ] Desktop app recovers after forced kill/relaunch.

---

## See also

- [`e2e-android.md`](e2e-android.md) — Android instrumented + Maestro UI flows.
- [`e2e-flow-catalog.md`](e2e-flow-catalog.md) — central backlog of all Android,
  desktop, API, and cross-device E2E flows.
- [`manual-testing.md`](manual-testing.md) — full manual release matrix.
- [`scripts/README-test-media.md`](../../scripts/README-test-media.md) — fixtures.
