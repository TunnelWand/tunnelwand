# TunnelWand Stream — Maestro UI flows

End-to-end UI flow tests using [Maestro](https://maestro.mobile.dev/). Each
file is a self-contained YAML script that drives a real Android emulator
(or connected device) through one user journey, asserting along the way.

## Install Maestro

```bash
curl -Ls "https://get.maestro.mobile.dev" | bash
# adds ~/.maestro/bin to PATH
```

## Available flows

Flows are numbered sequentially so they're easy to find. `00`/`01` are smokes;
`02`/`03` are regressions for reported bugs; `04`–`11` cover the core
connected-state journeys.

> **`disabled/`** holds flows for features that are switched off, so a
> whole-folder run (which does not descend into subfolders) skips them. Move one
> back when its feature returns:
> - Chat and Notifications (`FeatureFlags.CHAT_ENABLED` / `NOTIFICATIONS_ENABLED`
>   = `false`, `core/common`): `28`, `37`, `38`, `114`–`119`, `124`, `164`.
> - Accounts (`ACCOUNTS_ENABLED = false`): `71`–`75`, `77`, `78`.
>
> "Verified" notes in the table are history; nothing was re-run for the latest
> code changes.

| File | Needs desktop server? | Needs pairing code? | What it does |
| --- | --- | --- | --- |
| `00-onboarding-smoke.yaml` | no | no | App launches, Welcome or Connect Hub renders. Cheapest sanity check. |
| `01-pair-browse-play-clip.yaml` | yes | yes (6-digit, < 5 min old) | Full happy path: pair → library → open video → make a clip → assert "Saved". |
| `02-library-folder-back.yaml` | yes | yes | **Regression**: descend into a folder, press system Back, assert you return to the library root (not kicked out). |
| `03-library-image-not-player.yaml` | yes | yes | **Regression**: tap an image, assert the video player does NOT open. |
| `04-library-search-open.yaml` | yes | yes | Library → Search → type a query → open the first video result. |
| `05-player-play-pause-seek.yaml` | yes | yes | Open a video → reveal controls → Pause/Play → Forward/Rewind 10s. |
| `06-favorites-add-view.yaml` | yes | yes | Favorite a video from the player ⋮ menu → open the Favorites screen. |
| `07-recently-played.yaml` | yes | yes | Play a video → Home → assert it under Recently Played. |
| `08-downloads-screen.yaml` | yes | yes | Home → Downloads shortcut → Downloads screen (empty state is a pass). |
| `09-watch-together-create.yaml` | yes | yes | Watch tab → lobby → Create Session → assert invite code / participants. |
| `10-settings-storage.yaml` | yes | yes | Settings tab → Storage Management → Storage screen. |
| `11-home-shortcuts.yaml` | yes | yes | Home tab → assert the Home shortcuts and Recently Played/Favorites. |
| `12-video-codecs.yaml` | yes | yes | Open AV1/H.264/HEVC/VP9/MKV — each mounts the player (codec/container coverage). |
| `13-file-type-edge-cases.yaml` | yes | yes | Corrupt video fails gracefully; PDF/archive/zero-byte/unicode files are handed to another app (no crash). |
| `14-search-edge.yaml` | yes | yes | Search no-results state + clear + recent-searches surface. |
| `15-favorites-toggle.yaml` | yes | yes | Favorite **toggles both ways** (add then remove) from the player ⋮ menu. |
| `16-downloads-filters.yaml` | yes | yes | Downloads filter chips (All/Downloading/Completed/Failed) + empty state. |
| `18-watch-together-join-invalid.yaml` | yes | yes | Joining a Watch Together session with an invalid code is handled (no crash). |
| `19-nav-tabs.yaml` | yes | yes | Bottom-nav switching reaches Home/Library/Watch/Settings. |
| `20-library-filters-sort-view.yaml` | yes | yes | Library filter chips (Videos/Audio/Folders/All), the "Sort: <label>" dropdown menu sharing that same row, filter persistence across folder navigation, and the list/grid view toggle. |
| `21-player-menu-subscreens.yaml` | yes | yes | Player ⋮ menu opens Subtitles/Chapters and lists Equalizer/Bookmarks/Sleep timer. |
| `22-clip-cut-save.yaml` | yes | yes | Inline Clip Maker on the player → set cut → Save → assert saved. |
| `23-download-and-delete.yaml` | yes | yes | Library video ⋮ → Download (on-device offline) → appears in Downloads → delete. |
| `24-sleep-timer.yaml` | yes | yes | Player ⋮ → Sleep timer subscreen. |
| `25-playback-speed.yaml` | yes | yes | Player speed control changes playback rate. |
| `26-equalizer.yaml` | yes | yes | EQ enable + preset applied to audio session; persists across relaunch. |
| `27-aspect-ratio.yaml` | yes | yes | Player aspect-ratio cycling. |
| `disabled/28-chat-reachable.yaml` | yes | yes | Home → Messages icon → Chat list → Back. |
| `31-download-duplicate.yaml` | yes | yes | **Unhappy**: downloading the same video twice is de-duplicated ("already…" snackbar). |
| `32-storage-clear.yaml` | yes | yes | Storage screen shows real usage breakdown; Clear Cache works (best-effort). |
| `33-download-play-offline.yaml` | yes | yes | Download a video, wait for Completed, Play it offline from the local file. |
| `34-audio-play.yaml` | yes | yes | Tap an audio file → Now Playing (real ExoPlayer); Next is a safe no-op. |
| `35-bookmark-add-delete.yaml` | yes | yes | Player ⋮ → Bookmarks → add at current position (Room-persisted) → delete. |
| `36-share-file.yaml` | yes | yes | Library file ⋮ → Share → system chooser with the shared-folder path → cancel back. |
| `disabled/37-notifications-back.yaml` | yes | yes | **Regression**: Home → bell → Notifications has a top-bar Back arrow → returns to Home (was a dead-end). |
| `disabled/38-chat-send.yaml` | yes | yes | Home → Messages → open a device → type → Send → sent bubble persists + input clears → Back to list. |
| `39-my-clips.yaml` | yes | yes | Settings → TOOLS → My Clips: lists clips (or empty state); Delete removes one; Back → Settings. |
| `40-user-profile.yaml` | yes | yes | Accounts disabled: Settings → Account shows Device name and no Profile row. Not re-run since the change. |
| `41-player-controls-auto-hide.yaml` | yes | yes | **Regression**: open a video, don't touch it → the overlay controls fade out ~5s into playback (were stuck on screen forever). |
| `42-player-download.yaml` | yes | yes | Player ⋮ → Download enqueues the offline download; the menu reflects Downloading…/Downloaded and the item shows in Downloads. |
| `43-audio-background-playback.yaml` | yes | yes | **Regression**: play audio → Home → return: still on Now Playing and still Playing (playback now lives in a foreground MediaSessionService, not the screen). |
| `44-connect-hub-empty.yaml` | no | no | **Assumption**: needs a device that completed onboarding once and then had its saved server removed (see the flow's header). Connect Hub empty state: no saved/active servers, manual-connect entry point present. |
| `45-qr-scanner-entry.yaml` | no | no | **Assumption**: same "already paired once, currently on the Connect Hub" precondition as `55`. QR scanner opens from the Connect Hub; "Enter IP Address Manually" pops back to the (collapsed) manual-connect form. |
| `46-qr-camera-denied.yaml` | no | no | **Assumption**: same precondition as `55`. Denying the camera permission falls back to "Allow Camera" + manual entry, no crash. |
| `47-qr-invalid-payload.yaml` | no | no | **Assumption + best-effort**: same precondition as `55`; reaches the QR scanner + viewfinder. Showing it a junk QR code is a manual step (Maestro can't aim the camera; an emulator's virtual-scene camera can, see the header). |
| `48-qr-expired-code.yaml` | no | no | **Assumption + best-effort**: same precondition as `55`; reaches the QR scanner. The desktop's rejection of a stale code is covered by `54`. |
| `49-manual-pair-host-only.yaml` | no | no | **Assumption**: same precondition as `55`. A host without a port dials the default 3030 (`127.0.0.1`, so it fails at once and the error names the port). |
| `50-manual-pair-host-port.yaml` | yes | yes (+ `CERT_SHA256`) | **Assumption**: same precondition as `55`. host:port + fresh code + certificate fingerprint pairs and lands on Home. Leaves the device paired. |
| `51-manual-pair-invalid-host.yaml` | no | no | **Assumption**: same precondition as `55`. A host name that does not resolve shows a short "Can't find <host> on this network" message (not the raw "Unable to resolve host" text). |
| `52-manual-pair-invalid-port.yaml` | no | no | **Assumption**: same precondition as `55`. A non-numeric port is rejected before any network call ("Enter the desktop address, like ..."). |
| `53-manual-pair-bad-code.yaml` | yes | no (`CERT_SHA256` only) | **Assumption**: same precondition as `55`. The desktop rejects a well-formed but wrong code: "Invalid or expired pairing code". |
| `54-manual-pair-expired-code.yaml` | yes | yes, a stale one (+ `CERT_SHA256`) | **Assumption**: same precondition as `55`. A code older than 5 minutes, or already used, is rejected: "Invalid or expired pairing code". |
| `55-saved-server-connect.yaml` | yes | no (already paired) | **Assumption**: reconnect to a previously-paired saved server from the Connect Hub; see the flow's header for the precondition (device paired once, currently on the Connect Hub). |
| `56-saved-server-offline.yaml` | yes (kept off) | no | **Assumption**: same precondition as `55`, with the desktop server deliberately offline; asserts the Connection Error screen. |
| `57-server-error-retry.yaml` | no | no | **Assumption**: same precondition as `55`. "Try Again" on the Connection Error screen returns to the Connect Hub (no auto-retry). |
| `58-connect-different-server.yaml` | no | no | **Assumption**: same precondition as `55`. "Connect to Different Server" on the Connection Error screen returns to a clean (collapsed) manual-connect form. |
| `59-server-options-sheet.yaml` | yes | no | **Assumption**: same precondition as `55`; asserts the server options bottom sheet's actions. |
| `60-server-rename.yaml` | yes | no | **Assumption**: same precondition as `55`; renames a saved server via the options sheet. |
| `61-server-delete-cancel.yaml` | yes | no | **Assumption**: same precondition as `55`; cancelling Delete Server keeps the saved server. |
| `62-server-delete-confirm.yaml` | yes | no | **Assumption**: same precondition as `55`; confirming Delete Server removes it (destructive). |
| `63-server-set-default.yaml` | yes | no | **Assumption**: same precondition as `55`; "Set as Default" connects and shows the "Default server updated" toast. |
| `64-server-disconnect.yaml` | yes | no | **Best-effort**: disconnect the active server from Server Management; needs the Connect Hub to be reachable while still actively connected (e.g. a session-expiry precondition — see the flow's header comment). |
| `65-welcome-entry.yaml` | no | no | Clean cold start lands on Welcome with TunnelWand copy and Get Started (and asserts NO "Sign in" — onboarding no longer offers sign-in as a CTA). Backend-free. |
| `66-privacy-terms-required.yaml` | no | no | Continue on Privacy & Terms stays disabled until BOTH the Terms and Privacy checkboxes are checked (partial consent is still blocked); Continue now goes straight to Permissions. Backend-free. Added `privacy_terms_checkbox`/`privacy_policy_checkbox` `testTag`s to `PrivacyTermsScreen.kt` since the checkboxes had no other selector. |
| `79-library-root-empty.yaml` | yes | no | Library root empty state. **Assumption**: needs a desktop paired with zero library folders configured (not the shared `test-media/`-configured dev setup used by every other flow). |
| `80-library-root-populated.yaml` | yes | yes | Library root shows the configured folder; one level down shows `video`/`audio`/`image`/`other`. **Verified.** |
| `81-library-long-unicode-names.yaml` | yes | yes | Unicode-named file (`ünïcødé_名前.txt`) and a long/spaced nested path (`Nested Folder/Season 01/episode 1 (with spaces).mp4`) both render and stay tappable. |
| `82-library-many-items-scroll.yaml` | yes | yes | Scroll a 24-item folder (`Pagination Test/`) to the last item and open it. **Verified.** |
| `83-library-offline-error-retry.yaml` | yes (kept off) | no | **Assumption**: desktop server unreachable at launch; asserts "Unable to load files" + Retry (safe while still down). |
| `84-search-exact-result.yaml` | yes | yes | Search an exact filename. **Fixed and verified**: `GET /api/v1/videos/search` previously 404'd (route didn't exist) and `FileRepositoryAdapter.searchVideos` never even called it (it filtered a non-recursive root `browse()` instead). Both sides fixed — desktop now serves a recursive, case-insensitive filename search; Android calls it and maps results to `FileEntry`. |
| `85-search-partial-result.yaml` | yes | yes | Search a partial/prefix term expecting multiple matches. Same fix as `84`; **verified**. |
| `86-search-history-clear.yaml` | yes | yes | A search records itself into Recent Searches; Clear removes the whole history. **Verified** — history saves locally before the API call, independent of whether the query matches. Uses a short nonsense query (`zzzqqq`) so it's guaranteed not to collide with a real fixture now that search returns real results. |
| `87-player-mp4-basic.yaml` | yes | yes | MP4 play/pause/seek against a pinned fixture (`bbb_h264_720p_2mb.mp4`). **Verified.** |
| `88-player-resume-position.yaml` | yes | yes | Play briefly, leave, Recently Played shows a non-zero position, reopening resumes. |
| `89-player-landscape.yaml` | yes | yes | Rotate to landscape while the player is open; controls stay usable. **Verified** after fixing a real controls-auto-hide timing race — see the flow's header. A related bug (rotating the file browser blanked the list) has since been fixed, see `143`. |
| `90-player-network-drop.yaml` | yes | yes | **Best-effort**: server drop mid-playback. **Bug found and fixed** (tracked bug #15): there was no player-error UI anywhere in the app — a dropped stream used to stall silently forever. `PlayerViewModel`/`VideoPlayerScreen` now surface a "Playback failed" overlay with Retry/Back on `onPlayerError`. Scripted body still covers only the deterministic open+play+back part (Maestro can't freeze the desktop server mid-flow); see the header for the manual two-phase procedure that verified the fix live. |
| `91-player-corrupt-file.yaml` | yes | yes | Dedicated corrupt-file flow (`corrupt_truncated.mp4`). **Bug found and fixed** (tracked bug #15, same fix as `90`): now asserts the "Playback failed" overlay appears with a working Retry (re-attempts, fails again as expected) and Back (returns to Videos). **Verified passing live.** |
| `92-player-video-only.yaml` | yes | yes | Video-only file (`video_only_no_audio.mp4`): transport + Subtitles/Audio screen don't crash. **Verified.** |
| `93-player-portrait-video.yaml` | yes | yes | Portrait video (`portrait_1080x1920.mp4`); cycles aspect ratio. |
| `94-player-long-seek.yaml` | yes | yes | Repeated forward/back seeks on the corpus's dedicated range-request fixture (`large_150mb_seektest.mp4`). |
| `95-player-subtitles-screen.yaml` | yes | yes | Subtitles & Audio screen against a file with embedded soft subs (`embedded_soft_subs.mkv`). **Verified.** |
| `96-player-playback-settings.yaml` | yes | yes | **Bug found and fixed**: `PlaybackSettingsScreen` was fully implemented and routed but had zero UI entry point from the player. Fixed by adding a "Playback settings" entry to `PlayerTopBar`'s overflow menu and wiring `VideoPlayerScreen`'s existing `onPlaybackSettings` callback to it. Flow now opens the real screen, asserts its controls (Speed/Aspect Ratio/Auto-play next/Remember position/Hardware decoding/Quality), toggles a setting, and backs out. **Verified passing live.** |
| `97-player-chapters.yaml` | yes | yes | Chapters screen against a file with real MKV chapter markers (`chaptered.mkv`). **Fixed & verified**: the desktop now exposes chapters (and duration/resolution/codec/subtitles) via `GET /api/v1/videos/{id}` (ffprobe-backed), and the screen shows the real parsed "Intro"/"Main" chapter list instead of "No Chapters". |
| `98-player-queue.yaml` | yes | yes | Playlist queue screen. **Bug found and fixed**: tapping "Playlist queue" in the overflow menu was unreliable because the controls auto-hide timer kept running while the menu was open; it is now paused (`anyMenuExpanded` in `VideoPlayerScreen.kt`). |
| `99-audio-player-mp3.yaml` | yes | yes | Pinned MP3 fixture (`tone.mp3`): play/pause. **Verified.** |
| `100-audio-player-unsupported.yaml` | yes | yes | `.pls` playlist file. **Bug found and fixed**: `.pls` used to be misidentified as playable audio via a mime-type fallback (`isPlayableAudio` in `FileEntry.kt`) and opened a permanently broken Now Playing screen ("Unknown Artist - Unknown Album", stuck at 0:00). Fixed by excluding `.pls`/`.m3u`/`.m3u8` from the mime-type fallback so playlist files join the same "listed but not playable" bucket as `.pdf`/`.zip`/`.txt`. Flow now asserts the fixed safe no-op. **Verified.** |
| `101-favorite-remove-from-list.yaml` | yes | yes | **Bug found and fixed**: `FavoritesScreen`'s `VideoListItem` had no remove control at all (no long-press/swipe) — the only real un-favorite path was the player ⋮ menu toggle. Fixed by giving `VideoListItem` an optional `onRemove` callback that adds the same `combinedClickable` long-press + `RecentItemMenu`-style dropdown pattern already used by Recently Played, now showing "Remove from Favorites", wired to a new `HomeViewModel.removeFavorite()`. Flow now drives the fixed list-level control end-to-end. **Verified passing live.** |
| `102-continue-watching-completed.yaml` | yes | yes | **Bug fixed**: there used to be no "Continue Watching" section anywhere in the UI (`getContinueWatching()` was fully implemented but never called from `HomeViewModel`). Fixed by wiring `HomeViewModel.continueWatching` and a new Home section reusing `RecentlyPlayedRow`; renders nothing when empty. A completed video stays in Recently Played; reopening it now starts from 0. **Verified passing live.** |
| `103-clip-maker-open-cancel.yaml` | yes | yes | **Bug found, since fixed**: `VideoPlayerScreen`'s own `onCrop` parameter (wired to the standalone `ClipMakerRoute`/`ClipMakerScreen.kt`) was dead code — the real ✂ button uses the inline `ClipMakerPanel` instead. `ClipMakerScreen.kt`/`ClipMakerRoute`/`ClipsViewModel` and the dead `onCrop` plumbing have since been removed. **Verified.** |
| `104-clip-maker-invalid-range.yaml` | yes | yes | **Bug found**: `saveClip()`'s invalid-range validation branches are unreachable — every mark/slider interaction is pre-clamped to a valid 1s–120s range by `clampClipRange()`, so the UI can never actually produce an invalid range. **Verified.** |
| `105-clip-maker-crop-clear.yaml` | yes | yes | No dedicated "clear range" control distinct from Cancel (which exits the panel entirely); confirms Cancel+reopen doesn't retain the previous custom range. **Verified.** |
| `106-clip-maker-missing-video-ref.yaml` | yes | yes | **Best-effort**: the "Missing video reference" guard in `saveClip()` is real but unreachable — `PlayerRoute.videoPath` is always populated and there's no deep link to inject a blank one. Documents the gap. |
| `107-downloads-empty.yaml` | yes | no | Forces the empty state via Settings → Storage → "Clear Downloads" first (other flows leave downloads behind). **Verified.** |
| `108-downloads-delete-success.yaml` | yes | yes | Downloads a pinned fixture, confirms the "Delete download?" dialog, and asserts the row is actually gone (`23-download-and-delete.yaml`'s cleanup step only ever taps Cancel). **Verified.** |
| `109-downloads-delete-failure.yaml` | yes | yes | **Best-effort, two-phase** (adb step to break the on-disk artifact between scripted parts, same pattern as `90-player-network-drop.yaml`). **Bug found and fixed** (tracked bug #19): `OfflineDownloadManager.delete()` had no failure path exposed to the UI — the file delete was wrapped in `runCatching` and the Room row was removed unconditionally regardless of outcome, orphaning the file on a genuine delete failure. `delete()` now returns `Result<Unit>` and keeps the row on failure; `DownloadsViewModel`/`DownloadsScreen.kt` surface a snackbar. Scripted body covers the deterministic always-succeeds delete; header documents the manual repro (non-empty-directory swap) verified live. |
| `110-watch-lobby-empty.yaml` | yes | no | **Assumption**: "Active Sessions Nearby" is reliably absent with no live session; "Linked Devices" is not (every ever-paired device stays listed in this shared dev env). **Verified** for the deterministic part. |
| `111-watch-join-valid-code.yaml` | yes | no | Single-device: rejoins its own still-live session via the lobby's "Active Sessions Nearby" row (no code typing needed). **Bug found and fixed** (tracked bug #20): rejoining via a session that was properly "Left" used to fail with "Session not found or not live" — the lobby's `WatchTogetherViewModel` only fetched the session list once from `init {}`, and its `hiltViewModel()` instance survives nav-back from the Active screen, so it never refreshed. Fixed via a `LaunchedEffect(Unit) { viewModel.refreshLobby() }` in `WatchTogetherLobbyScreen.kt` that reruns on every visit. **Verified passing live**, both the Back-based still-live path and the fixed Leave path. |
| `112-watch-message-send.yaml` | yes | no | Create a session → send a chat message in the active-session composer → bubble renders. **Verified.** |
| `113-watch-leave-session.yaml` | yes | no | Leave Session returns to the lobby (Create/Join reachable again). **Bug found and fixed** (tracked bug #20, same fix as `111`). Now also asserts the left session's invite code (captured via `copyTextFrom`) no longer appears anywhere on the lobby screen — the direct stale-list regression check. **Verified failing pre-fix, passing post-fix.** |
| `disabled/114-chat-list-empty.yaml` | yes | yes | **Assumption**: the chat list is never empty in this shared dev env (every ever-linked device stays listed). **Bug found from source**: unlike Downloads/Notifications/Audit Log, `ChatListScreen` has no empty-state UI at all. |
| `disabled/115-chat-send-offline.yaml` | yes | yes | **Best-effort, two-phase** (adb `cmd connectivity airplane-mode enable/disable`). **Bug found and fixed** (tracked bug #21): a failed chat send used to silently drop the optimistic bubble with zero user-visible error — `ChatConversationScreen` never rendered `errorMessage`. `Message` now carries a `MessageStatus` (`SENDING`/`SENT`/`FAILED`, mirroring `DownloadStatus`); a failed send marks the bubble `FAILED` instead of removing it, and the bubble shows an inline "Failed to send · Tap to retry" caption wired to a new `retrySendMessage()`. Scripted body still covers only the deterministic open-conversation part; the header documents the manual two-phase procedure (adb airplane-mode toggle) that verified the fix live, including a `git stash` control test showing the pre-fix code fails the same assertions. |
| `disabled/116-chat-long-unicode-message.yaml` | yes | yes | Long ASCII message send (Maestro's `inputText` can't type unicode/emoji at all — a tool limitation, not an app bug). **Bug found and fixed** (tracked bug #25, independently duplicated as #40): tapping "Back" immediately after Send used to not navigate back (also reproduced on `38-chat-send.yaml`). Root cause: Send cleared the input but never released focus/hid the keyboard, so with the IME still open the root Scaffold's `safeDrawing` inset padding squeezed the chat screen's `TwTopAppBar` (and its Back button) down to zero size — confirmed via `uiautomator dump` showing `[0,0][0,0]` bounds, reproduced with raw `adb shell input tap` (not a Maestro-only artifact). Fixed by having the Send button call `clearFocus()`/hide the keyboard alongside `sendMessage()` in `ChatConversationScreen.kt`. Verified via a `git stash` control test: fails pre-fix, passes post-fix, both flows now pass their final Back assertion. |
| `disabled/117-notifications-empty.yaml` | yes | no | Notifications are purely server-driven and empty by default in this shared dev env. **Verified.** |
| `disabled/118-notifications-mark-all-read.yaml` | yes | no | **Assumption**: no unread notifications exist to seed from Android; verifies the reachable/no-crash part. **Verified.** |
| `disabled/119-notifications-clear.yaml` | yes | no | **Bug found and fixed** (tracked bug #22): `NotificationsViewModel.clearAll()` was fully implemented but never wired to any UI control — only "Mark all read" existed. Fixed by adding a second top-bar action to `NotificationsScreen.kt` (`TwIcons.Delete`, contentDescription "Clear all", `testTag("notifications_clear_all")`), calling `viewModel::clearAll`, disabled when the list is already empty — no confirmation dialog, matching `StorageScreen`'s "Clear Downloads" precedent. Flow now asserts "Clear all" is visible, disabled while the list is empty (via the testTag, since the contentDescription-bearing icon node itself always reports `enabled=true` — a Maestro/Compose quirk), and that tapping it is a safe no-op with no crash/error banner. **Verified failing pre-fix (`git stash` control test), passing post-fix.** |
| `120-auditlog-list.yaml` | yes | no | **Bug found and fixed** (tracked bug #23): `AuditLogRoute` was registered in the nav graph and fully implemented, but had ZERO UI entry point anywhere in the app (bigger than the usual dead-code cases — no partial wiring at all). Fixed by adding an "Audit Log" row to `SettingsScreen.kt`'s SECURITY section, a new `onNavigateToAuditLog` param, and wiring it in `SettingsNavigation.kt` to `navController.navigate(AuditLogRoute)`. Documents both `113`/`114` catalog items. Flow now navigates Settings → Audit Log, asserts the screen renders, presses back (system gesture — `AuditLogScreen.kt` has no visible Back control), and confirms the return to Settings. **Verified failing pre-fix (`git stash` control test), passing post-fix.** |
| `121-watch-session-bar-persists.yaml` | yes | no | The app-wide Watch Together bar (`WatchSessionBar`, mounted in `TunnelWandNavHost`'s `bottomBar`) stays visible after navigating out of Watch to the Library, shows "Waiting for a video" for a room with no video yet, and returns to the room when tapped — a session is a room with people in it, not a screen, so leaving the screen must not look like leaving the room. Also asserts Leave clears the bar. Reuses the number freed by the deleted transcode flows. **Not yet run live** (needs a paired device). |
| `131-settings-storage.yaml` | yes | yes | Storage Management opens and Back returns to Settings (not covered by `10`/`32`). **Verified.** |
| `132-settings-clear-cache.yaml` | yes | yes | The main Settings list's own inline "Clear Cache" row (distinct from the Storage screen's). **Bug found and verified**: no snackbar/toast feedback at all, unlike the Storage screen's equivalent. |
| `133-settings-recovery-no-requests.yaml` | yes | yes | Desktop recovery approvals section in its default/empty state; refresh doesn't crash. **Verified.** |
| `134-settings-recovery-approve.yaml` | yes | yes | **Best-effort**: reaches the recovery section and scripts the approve UI correctly, but seeding a live recovery challenge requires driving the desktop Tauri UI directly (no HTTP/DB shortcut exists) — not run end-to-end this batch. |
| `135-settings-about-privacy-feedback.yaml` | yes | yes | Privacy policy row is listed (not tapped: it opens the hosted page in the browser); About and Feedback screens open and return. Not re-run since the change. |
| `140-background-foreground-library.yaml` | yes | yes | Background (Home key) + relaunch from inside a Library subfolder. **Verified**, rewritten around a real finding — see `141`. |
| `141-background-foreground-player.yaml` | yes | yes | Background + relaunch mid-playback. **Bug/finding found and verified** (also reproduces on `43`): `MainActivity` has no `launchMode` set, so `launchApp`/re-tapping the launcher icon creates a fresh Activity instance instead of resuming, losing nav/player state even though the process never died. |
| `142-process-death-relaunch.yaml` | yes | yes | Kill the process (verified via `pidof` PID change) mid-navigation; relaunch lands on the Library as expected. **Verified.** |
| `143-rotation-core-screens.yaml` | yes | yes | Rotates Home/Watch/Settings (all survive) and Library root + subfolder. **Bug found and fixed**: rotating to landscape inside a Library **subfolder** used to blank the contents; the header rows now scroll with the file list (`FileBrowserContent`). Also notes the breadcrumb leaking the desktop's full host filesystem path. |
| `144-large-font-core-screens.yaml` | yes | yes | Home/Library/Player/Settings under a large system font. **Verified** at both default scale and `font_scale 1.3`. |
| `145-talkback-label-smoke.yaml` | yes | yes | Real contentDescriptions exist on nav/top-bar/player controls (doesn't enable actual TalkBack). **Verified.** |
| `146-slow-network-loading.yaml` | yes | no | Library load under real `adb emu network speed gsm` throttling (~14.4kbps) doesn't freeze. **Verified.** |
| `147-revoked-token-navigation.yaml` | yes | yes | **Best-effort**: scripted for the "Revoke all devices" case. The flow header describes a source-traced bug (single-device revoke left refresh tokens valid); the desktop's `revoke_device` now revokes them. Not live-verified. |
| `160-two-devices-browse.yaml` | yes | yes | Two independently-paired devices (phone + `tw_tablet` AVD) browse the shared library. **Verified passing on both**, run sequentially. |
| `161-two-devices-play.yaml` | yes | yes | Two devices each play a different pinned fixture file (env `VIDEO_FILE`, not a list index — see header). **Verified passing on both.** |
| `162-revoke-one-device.yaml` | yes | yes | The "surviving device" half only (device-A revoke needs the same manual desktop step as `147`). **Verified.** |
| `163-watch-two-devices.yaml` | yes | no | Two-device Watch Together: create → invite code → join → messages both ways → leave. **Fully verified live end-to-end.** |
| `disabled/164-chat-two-devices.yaml` | yes | yes | Two-device chat: content-addressed conversation matching (row identity is unreliable in this shared dev DB — 24 duplicate-named rows). **Fully verified live end-to-end.** |
| `165-desktop-restart-reconnect.yaml` | yes | no | Pre-restart reachability on both devices **verified**; the actual desktop restart was deliberately not performed live (shared long-running dev server other flows depend on). Post-restart now expects Home: an unreachable desktop is shown as Offline and is no longer deactivated. |
| `166-onboarding-first-run-pair.yaml` | yes | yes (+ `CERT_SHA256`) | **Coverage-audit gap**: fresh install → the current 5-screen onboarding wizard (Welcome → Privacy & Terms → Permissions → QRScanner → onboarding's own "Enter IP Address Manually") → real pairing → straight into the app on `HomeRoute` (no more terminal "All Set" screen), asserting the Home tab is the landing destination. No other flow completes a real first-run pairing through the onboarding graph. **Updated for the onboarding restructure** (feature-slides pager and standalone Install Desktop screen removed; sign-in is no longer part of onboarding). |
| `167-player-video-info-share-unreachable.yaml` | yes | no | **Coverage-audit gap, bug found and fixed** (filename kept for history — see the flow's header): `VideoInfoRoute` and the in-player `ShareRoute`/`ShareScreen` were registered in the nav graph and fully implemented but had zero UI entry point anywhere (same class of bug as `96`/`135`). Fixed by adding "Video info"/"Share" entries to `PlayerTopBar`'s overflow menu. Flow rewritten to open both real screens; not re-run in this session (no attached device/emulator). |
| `168-watch-two-devices-playback-sync.yaml` | yes | no | Two-device Watch Together **playback sync**: creator opens the session's video, joiner joins a session that is already playing and opens the same video. **Verified passing live on two emulators** (phone `emulator-5556` + tablet `tw_tablet`/`emulator-5558`); the joiner's player landed at 02:30 against a server position of 153.4s, confirming real cross-device sync. Found two live-only regressions — see the flow header and `docs/architecture.md`. |

**Accounts are disabled (`ACCOUNTS_ENABLED = false`).** Sign-in is
unreachable, so the account flows live in `disabled/` here and in
`tunnelwand-stream/.maestro/disabled/` (`sign-in`, `create-account`,
`forgot-password`).

**Deleted flows.** `67`–`70` drove onboarding screens that no longer exist
(feature slides, the old permissions screen, Install Desktop). The
`connect-smoke` and `manual-connect-*` smokes reached the Connect Hub from a
clean install through a "Sign in" button that is gone; a clean install now goes
through onboarding, so the Connect Hub has no backend-free Maestro coverage.
`44`–`63` cover it with a previously paired device, and the androidTest suite
covers it through `OnboardingCompletedRule`. The social sign-in flows were
deleted with social sign-in; Google sign-in has no flow while accounts are
disabled.

**✅ Fixed — the "Known broken" batch above.** `44-connect-hub-empty.yaml`
through `54-manual-pair-expired-code.yaml`, `57-server-error-retry.yaml`, and
`58-connect-different-server.yaml` (13 flows) all used to `tapOn: "Sign in"`
as their `clearState: true` entry point into a fresh, unpaired Connect Hub —
that shortcut is gone for good (see the "backend-free coverage was removed"
note above), so all 13 were rewritten onto the same `clearState: false` /
already-paired-then-Connect-Hub precondition `55`/`56`/`59`–`64` already use
(pair the device once, then make sure no server is active so the app resolves
to the Connect Hub instead of Home) — see each flow's header for the exact
precondition. This also
landed after `ConnectHubScreen.kt`'s copy settled (the "parallel change"
mentioned in the previous version of this note): the nearby-server-scanning
UI was removed entirely, and Manual Connect is now collapsed behind a
"Connect Manually" toggle button (submit reads "Connect") instead of
always-visible fields — every flow's tap sequence and post-navigation
assertions were updated to match. `44` specifically needs an *additional*
precondition step (delete the saved server after pairing once) to reach a
genuinely empty state, documented in its own header.

**Reaching the Connect Hub on a paired device.** A failed health check no
longer deactivates the paired server: Home shows it as Offline with "Retry"
and "Pair again", and the next launch opens Home again. For the
"no active server" precondition of `44`–`63`: with the desktop unreachable,
open the app, tap "Pair again" on Home, then on the Connect Hub tap the saved
server under "Recent servers" and choose "Disconnect" (or delete it, for
`44`). Every later launch opens the Connect Hub until a server is paired or
set as default again.

**Manual pairing needs the certificate fingerprint.** Both manual forms (Connect
Hub "Connect manually" and onboarding's "Enter IP address manually") take the
address, the pairing code and the desktop's certificate fingerprint, which the
desktop Pair screen shows under the server address. The fingerprint field takes
it as typed or pasted (groups of four, spaces, colons, dashes, any case), shows
it grouped over several lines and counts "N of 64 characters". `49`–`54` check
the specific messages; `50`, `53`, `54` and `166` take `CERT_SHA256` as `--env`
(the `cert_sha256` field of `GET /api/v1/auth/pair-code`). A wrong fingerprint
fails with "The computer that answered is not the one with this certificate
fingerprint ..." and never shows the fingerprint that answered. Connection
failures read "Can't reach <host>:<port> ..." or "Can't find <host> on this
network ..." instead of raw socket text, and pairing gives up connecting after
10 s. Connect is disabled while pairing runs and after it succeeds, so a burst
of taps sends the single-use code once.

The **Download Location** SAF picker opens external system UI, so its flow lives
in `tunnelwand-stream/.maestro-optional/download-location-picker-entry.yaml`
(needs pairing): it taps the row, opens the system folder picker, and cancels
back to Settings unchanged. When a folder *is* chosen, `OfflineDownloadManager`
writes downloads into it via SAF (`content://`) and offline playback/delete are
URI-aware; the internal-storage path of that same code is covered end-to-end by
`33-download-play-offline.yaml`.

**The app opens on the Home tab.** The tabs are Home, Saved and Settings.
Subflows cover the common moves: `subflows/open-library.yaml` (Home > Videos),
`subflows/open-servers.yaml` (Settings > Your computers) and
`subflows/to-tabs.yaml` (press Back until the tab bar shows).

**Selectors are device-independent**: navigation uses the `nav_*` `testTag`s
(exposed to Maestro via `testTagsAsResourceId` in `MainActivity`) and visible
text — no screen coordinates — so flows pass across resolutions (verified on a
1080×2400 phone and a 2560×1600 tablet AVD).

All server-backed flows assume the desktop library is the `test-media/` corpus
(run `scripts/fetch-test-media.sh`), so the root has `video` / `image` folders.
Selectors are best-guess visible-text (no testTags yet), so expect light tuning
on first run — same as `01`.

**Library tab: indexed view is now the default.** The Library tab's landing
view is the desktop's indexed media library (flat, thumbnails/duration/resume
progress, `GET /api/v1/videos`) — `test-media` and its subfolders only render
in the secondary "Browse folders" mode, reached by tapping the top-bar action
with `contentDescription = "Browse folders"` right after the tab loads. Any
flow that navigates `test-media` taps that action first; a flow that only
needs to confirm the tab loaded (`assertVisible: "Videos"`) does not,
since the title is identical in both modes on purpose. `BrowseMode` — like the
active filter and "Show all files" toggle — is in-memory `FilesViewModel`
state: it survives a bottom-nav tab switch away and back (`saveState`/
`restoreState`), but **not** a real relaunch (`launchApp`), which mounts a
fresh `MainActivity`/ViewModel and resets to the indexed view — a flow that
relaunches mid-run and then needs `test-media` again re-taps the toggle.
Non-media files (images, PDFs, archives, ...) are hidden by default behind a
"Show all files" chip in the same filter row, since tapping one has never
opened anything — a flow that needs one visible taps that chip first.

Two further reported regressions — PiP auto-entering when no video is playing,
and the PiP close (X) not stopping playback — can't be asserted by Maestro (PiP
is a system overlay); see the **adb-assisted** recipes in
[`docs/testing/e2e-flow-catalog.md`](../../../docs/testing/e2e-flow-catalog.md#reported-regression-cases).

## Running

```bash
# Cheapest smoke (no backend, no pairing):
maestro test mobile/android/maestro/00-onboarding-smoke.yaml

# Any server-backed flow — generate a pairing code from the desktop Pair
# screen first, then:
maestro test \
  --env PAIRING_CODE=123456 \
  --env RECENT_SERVER=192.168.0.192:3030 \
  mobile/android/maestro/01-pair-browse-play-clip.yaml
```

`RECENT_SERVER` must be the desktop host:port (the desktop default port is
**3030**). Override the env per run if the desktop runs elsewhere.

## How the flows are structured

Maestro flows use **`runFlow` with `when: visible:`** as soft conditionals so
the same script works whether the app starts on Onboarding or on the
Connect Hub. Selectors prefer **visible text** (Maestro auto-finds them
across the whole tree) over Compose `testTag` ids — the v1.0 codebase
doesn't widely use test tags yet.

If a script fails, Maestro saves a screenshot to `~/.maestro/tests/<run-id>/`
showing exactly which step the UI didn't match.

## Coverage today

- ✅ Cold-start smoke (`00`)
- ✅ Pair → library → video → clip happy path (`01`)
- ✅ Regressions: library folder Back (`02`), image-not-player (`03`)
- ✅ Core journeys: search (`04`), player transport (`05`), favorites (`06`),
  recently played (`07`), downloads (`08`), watch-together (`09`),
  settings→storage (`10`), home shortcuts (`11`)
- ⚠ Chat and Notifications flows exist (`28`, `37`, `38`, `114`–`119`, `124`) but
  cannot pass while their entry points are hidden.
- ✅ Connection/pairing edge cases (`44`–`64`), the surviving backend-free
  onboarding checks (`65`, `66`), and library/search/player/audio
  (`79`–`100`) — see the flow table above. The rest of the original
  `65`–`78` onboarding/auth range (feature-slides pager, Install Desktop,
  Sign In/Create Account/Forgot Password, the Skip Sign
  In warning, auth back-navigation, large-font auth) was removed by the
  onboarding restructure — see the "backend-free coverage was removed" note
  above.
  This last batch surfaced several real app bugs, since fixed: no `videos/search`
  route on the desktop, rotating the file browser to landscape blanking the list,
  an unreliable "Playlist queue" tap, and an unreachable `PlaybackSettingsScreen`.
  See each flow's header comment for details.
  **Fixed** (tracked bug #15): there was no player-error UI anywhere — a
  corrupt file or a dropped stream both failed silently (frozen/black screen,
  no message, no retry). `PlayerViewModel.kt` gained a
  `playerError: StateFlow<String?>` (mirroring the existing
  `ClipMakerState.errorMessage`/`dismissClipError()` shape) plus
  `setPlayerError()`/`dismissPlayerError()`/`retryPlayback()`;
  `VideoPlayerScreen.kt`'s `Player.Listener` now overrides `onPlayerError`,
  maps `PlaybackException.errorCode` to a short message, and a new compact
  in-player overlay (`PlayerErrorOverlay.kt`) shows it with Retry/Back
  actions. See `90-player-network-drop.yaml`/`91-player-corrupt-file.yaml`.
  **Fixed**: MKV/MP4 chapter parsing wasn't wired up server-side — there was
  no `GET /api/v1/videos/{id}` route at all, so Android's Chapters/Subtitles/
  duration always fell back to nothing. The desktop now shells out to
  `ffprobe -show_format -show_streams -show_chapters` for that route, and
  Android's `PlayerViewModel.loadVideoInfo()` (which previously skipped the
  call entirely for any absolute-path `videoPath` — i.e. every real desktop
  library video) now calls it for anything that isn't a completed offline
  download. See `97-player-chapters.yaml`.
  **Fixed**: `.pls` (and other playlist manifest formats — `.m3u`/`.m3u8`)
  were misidentified as playable audio because `isPlayableAudio`
  (`core/model/FileEntry.kt`) trusted an `audio/*` mime-type fallback for
  unrecognized extensions, and servers commonly report `audio/x-scpls` for
  `.pls`. Fixed by excluding known playlist extensions from that fallback so
  they're listed-but-not-playable like other document types. See
  `100-audio-player-unsupported.yaml`.
- ✅ Favorites/clip-maker/downloads (`101`–`109`), Watch Together/chat/
  notifications/audit (`110`–`123`) — see the flow table above.
  Surfaced more real gaps: Favorites had no list-level remove control (**fixed**), no
  "Continue Watching" UI existed despite full data-layer support (**fixed** —
  see `102-continue-watching-completed.yaml`'s row above),
  `ClipMakerScreen.kt`/`onCrop` (since removed) and
  `NotificationsViewModel.clearAll()` were both dead/unwired code
  (`clearAll()` **fixed** — tracked bug #22, see `119-notifications-clear.yaml`'s
  row above), `AuditLogRoute` had ZERO UI entry point anywhere
  (bigger than the usual dead-code cases; **fixed** — tracked bug #23, see
  `120-auditlog-list.yaml`'s row above), a failed chat send used to
  silently drop the message with no error UI (**fixed** — tracked bug #21,
  see `115-chat-send-offline.yaml`'s row above), `OfflineDownloadManager.delete()` had no failure path
  at all (**fixed** — tracked bug #19), and — found while writing `109`/`116` — tapping the chat screen's
  "Back" button immediately after a Send didn't navigate back (reproduced
  on the pre-existing `38-chat-send.yaml` too). **Fixed** (tracked bug #25,
  independently duplicated as #40, see `116-chat-long-unicode-message.yaml`'s
  row above): the Send button cleared the input but never released focus or
  hid the keyboard, so the IME stayed open; the root Scaffold's
  `safeDrawing` content padding then squeezed the chat screen's
  `TwTopAppBar`/Back button down to a zero-size, unhittable dead zone for as
  long as the keyboard stayed up (confirmed via `uiautomator dump` and raw
  `adb shell input tap`, not a Maestro artifact). Fixed by clearing focus
  and hiding the keyboard alongside `sendMessage()`. Also confirmed a
  **Maestro tool limitation**: `inputText` can't type unicode/emoji at all
  on this Maestro version. **Fixed** (tracked bug #20): joining a Watch Together
  session right after actually leaving it used to fail ("Session not found
  or not live") because the lobby's session list was only fetched once, at
  `WatchTogetherViewModel` construction, and the Lobby route's
  `hiltViewModel()` instance survives navigating to/from the Active screen —
  so returning to the lobby after Leave reused the same stale list.
  `WatchTogetherLobbyScreen.kt` now re-fetches via
  `LaunchedEffect(Unit) { viewModel.refreshLobby() }` on every visit; see
  `111-watch-join-valid-code.yaml`/`113-watch-leave-session.yaml`. See each
  flow's header comment for details.

## Missing Maestro flow backlog

Use [`docs/testing/e2e-android.md`](../../../docs/testing/e2e-android.md#missing-android-e2e-scenario-backlog)
as the canonical backlog. The first P0 list there has been written as numbered
flows. Still missing:

- Auth graph (Sign In / Create Account / Forgot Password), once accounts are
  enabled again, and Connect Hub flows that do not depend on manual
  preconditions.

The expanded catalog in `docs/testing/e2e-android.md` also lists focused component
flows (`.maestro/01-…` through `.maestro/14-…`), pairing flows (`20-…` through
`40-…`, implemented as `44-…`-`64-…`), library/player flows (`50-…` through
`76-…`, implemented as `79-…`-`100-…`), feature flows (`80-…` through
`118-…`, implemented as `101-…`-`124-…`), settings/lifecycle/accessibility
flows (`130-…` through `147-…`, implemented under those same numbers), and
multi-device flows (`160-…` through `165-…`, also implemented under those
same numbers — both ranges were pre-reserved by the catalog, so no
renumbering was needed).

- ✅ Settings/lifecycle/accessibility (`131`–`147`) and multi-device
  (`160`–`165`) — see the flow table above. Surfaced more real gaps:
  the main Settings list's own "Clear Cache" gives no feedback,
  `AboutRoute`/`FeedbackRoute` had no UI entry point (since fixed; the unused
  Settings toggles were removed), `MainActivity` has no
  `launchMode` so backgrounding-then-relaunching (or a user re-tapping the
  launcher icon) always loses in-app navigation/player state (also newly
  broke the pre-existing `43-audio-background-playback.yaml` in this
  environment — needs a follow-up look), rotating inside a Library
  subfolder blanked its contents (since fixed), the Library breadcrumb
  leaks the desktop's full host filesystem path, and (traced from source,
  not live-confirmed) a single-device revoke left refresh tokens valid (since
  fixed on the desktop). Two flows
  (`134`, `147`) and half of a third (`162`) are written-but-not-fully-
  live-verified because reproducing them needs either driving the desktop
  Tauri UI directly or a DB mutation that this environment's permission
  system correctly blocked as an inappropriate mutation of shared state —
  see each flow's header. The multi-device flows (`160`-`165`) were run for
  real against two independently-paired emulators (a phone AVD +
  `tw_tablet`); `163`/`164` (Watch Together and chat across two devices)
  were fully verified end-to-end live. Also found: this Maestro CLI
  install applies a flow's own `env:` defaults AFTER `--env` on the CLI,
  silently overwriting it — role/parameter-based flows here omit their
  `env:` block for exactly that reason (see any of `161`/`163`/`164`/`165`'s
  headers for the full write-up).
- ✅ Final coverage audit (`166`–`167`): walked the real nav graph and every
  `feature/*` composable screen against all 144 existing flows + 19
  instrumented tests to find screens/interactions the original catalog
  backlog never enumerated. Found and closed the single biggest gap — no
  flow ever completed first-run onboarding with a real pairing code all the
  way into the app (`166`, originally ending on the since-removed
  `AllSetScreen` — see the flow's header for the onboarding-restructure
  update) — plus one more dead-route pair
  (`VideoInfoRoute`, in-player `ShareRoute` — `167`) that was previously only
  mentioned in passing in a Kotlin test comment. Also confirmed several
  non-issues worth not re-investigating: no deep link scheme, no share-target
  intent filter, no home-screen widget, and no dark/light theme toggle
  (the in-progress `TunnelWandTheme.kt` diff in this repo's working tree
  actually *removes* light-theme support, not adds a toggle). Full writeup,
  including a suspected (not live-confirmed) instance of the `env:`-default
  gotcha in the pre-existing `01-pair-browse-play-clip.yaml`, is in
  `docs/testing/e2e-flow-catalog.md` § "Coverage Audit — Gaps Found Outside the
  Original Backlog".

## See also

- `scripts/api-smoke-test.sh` — per-endpoint curl smoke (no UI)
- `scripts/happy-path-e2e.sh` — full server-side journey via curl (no UI)
- `docs/testing/e2e-flow-catalog.md` — central backlog of all E2E flows to add
- `desktop/tunnelwand-desktop/e2e/specs/*.spec.js` — WebdriverIO suite for
  the Tauri desktop UI
