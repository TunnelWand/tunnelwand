# TunnelWand — Roadmap

Version planning.

**Current focus: v1.0** — ship a clean, scoped media-streaming product. Drop dead and stub features; finish the ones that nearly work.

---

## Architecture Direction

- **One desktop server** (Rust/Tauri + SvelteKit) — the hub at `desktop/tunnelwand-desktop/`. Exposes REST, WebSockets and HTTP range streaming. Stays as a single app.
- **Multiple Android clients** as sibling Gradle projects under `mobile/android/`. Each app is focused, small, and self-contained.
  ```
  mobile/android/
  ├── tunnelwand-stream/   # TunnelWand Stream — v1.0 media client
  └── tunnelwand-cast/     # TunnelCast — future screencast / remote-desktop client (v2)
  ```
- Shared code (auth/network/design-system) currently lives inside each app. When `tunnelwand-cast/` lands, extract common modules to a shared Gradle module (e.g. `mobile/android/core/`).

---

## v1.0 — TunnelWand Media (current focus)

A focused media library + streaming client. Pair desktop, browse library, stream over HTTP, watch together, chat, share files, manage downloads, make clips, cast to TV.

### Wired on both sides

- Pairing (QR or manual, pinned HTTPS)
- Media Library (browse, search, thumbnails)
- Player (HTTP range streaming), audio player
- Favorites
- History (watch progress, continue watching)
- Watch Together (SyncPlay)
- Clips + Crop
- Downloads (offline, on the phone)
- Audit Log
- Login flow: token refresh on 401 for the desktop pairing

### Still to do for v1.0

| Feature | Description |
| --- | --- |
| Chat | Wired, but hidden on Android (`CHAT_ENABLED = false`). Turn on and test, or drop from v1.0 |
| Notifications | Wired, but hidden on Android (`NOTIFICATIONS_ENABLED = false`). Same decision |
| Playlists | Desktop only: needs HTTP routes and an Android screen |
| File Share | Desktop only: needs HTTP routes and an Android screen |
| Chromecast | Cast SDK in the Android player. Deferred to v1.1 in the beta plan |
| Desktop Player Remote (RC1) | Phone as remote for the desktop player. Not MPRIS2. Deferred to v1.1 in the beta plan |
| Server Switcher | `TwServerSwitcher` widget exists; not placed in the top bar |
| Private Mode | No watch history while active, enforced by the desktop. |

### v1.0 acceptance criteria

- [ ] All wired features above verified end-to-end on a real device
- [ ] Each "still to do" item finished or moved to a later version
- [ ] Server switcher works with ≥2 paired desktops
- [ ] v1.0 designs in the Pencil file (`screens/android/wireframes/pencil/tunnelwand-stream.pen`) implemented in code (dark theme)
- [ ] `docs/architecture.md` / `docs/reference/desktop.md` / `docs/reference/android.md` reflect shipped reality

### Explicitly cut from v1.0

| Feature | Why |
| --- | --- |
| Media Remote (MPRIS2 / D-Bus) | Removed from the code; not the same as RC1 above |
| Terminal | Removed from the code |
| App Launcher | No Android module exists |
| Import Jobs | Removed from the code |
| Transcode | Removed from the code |
| Screencast | Moved to its own app (v2 — TunnelCast) |
| Accounts | Off on Android (`ACCOUNTS_ENABLED = false`) until the backend has a public HTTPS host and the app has account deletion |
| Apple / GitHub OAuth | Google + email is enough |

### v1.0 "extras" — decide before build

- [ ] Updates (UP1 Force, UP2 Optional) — version-bump prompts. **Probably in.**
- [ ] What's New (WN1), Accessibility (AC1) — settings polish. **In or out?** (Feedback and a Rate app row already exist in Settings.)

---

## Beta Release Plan


- **Scope:** LAN-only. Remote access (tunnel/TURN) is a separate post-beta milestone.
- **Constraint:** solo, ~<10 hrs/week.
- **Platform order:** Linux + Windows + Android → macOS → iOS (future).

| Wave | Date | Platforms |
| --- | --- | --- |
| 1 | 2026-07-31 (date passed; new date not set) | Linux + Windows + Android (LAN closed beta) |
| 2 | ~2026-10 | macOS |
| 3 / future | unscoped | iOS app |

Parallel workstreams: marketing site (`web/tunnelwand.com/`), binary hosting (GitHub Releases → Cloudflare R2; none set up yet), store deployments (Play / Microsoft Store / Mac App Store), Tauri auto-updater. Signing/notarization deferred to pre-public-release.

> Windows in Wave 1 uses a beta shortcut: testers install `ffmpeg` manually. Proper bundled ffmpeg sidecar is a pre-public-release task (also unblocks macOS). If CI or Private Mode overruns, Windows trails by a few weeks; Linux + Android hold the date.

---

## v1.1 — Polish & Quality of Life

Post-launch polish. Things that didn't make v1.0 cutoff.

- Apple / GitHub OAuth (if there's user demand)
- 2FA / TOTP (if there's user demand)
- Folder Sync (bidirectional)
- File Versioning
- TMDB metadata scraping
- mDNS auto-discovery (not built)
- Wake-on-LAN
- Audit Log enhancements (filters, export)
- Update check / version-bump prompt

---

## v2 — TunnelCast (separate app)

New Android app for screencast / remote desktop at `mobile/android/tunnelwand-cast/`. Sibling of `tunnelwand-stream/`. Will share pairing/auth/network code, extracted to `mobile/android/core/` when this app lands.

### Scope
- Live screencast viewing
- Mouse + keyboard input injection
- Hardware encoding selection
- (Eventually) audio routing

This is intentionally **not** v1.0 scope.

---

## Future / Unscoped

Features that have been discussed but have no firm version. Most are from old aspirational docs and need re-validation before committing to a version:

- Plugin system (WASM)
- Gamepad / controller passthrough
- SMS read/reply relay
- Find My Phone
- Battery status push
- Clipboard sync
- Presentation remote
- Screen annotation / whiteboard
- Session recording (MP4)
- Phone-as-webcam
- Audio / sensor / hotkey streaming
- Adaptive bitrate streaming
- Quick Commands

If any of these turns out to be in scope, move it into a numbered version above.
