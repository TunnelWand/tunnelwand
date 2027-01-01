# TunnelWand v1.0 E2E Flow Catalog

This is the central backlog of E2E flows to automate. It complements:

- [`e2e-android.md`](e2e-android.md) — Android-specific E2E tooling and flow details.
- [`e2e-desktop.md`](e2e-desktop.md) — desktop UI/API E2E tooling and flow details.
- [`manual-testing.md`](manual-testing.md) — full manual release testing matrix.

Use this document to track what still needs a Maestro flow, Android
instrumented test, WebdriverIO spec, shell API script, or multi-device test.

`[x]` means the flow or test was written, not that it passes today. "Verified
passing" notes record a run at the time they were written.

Current limits (checked against the code 2027-01-01):

- Device chat and notifications are hidden on Android (`CHAT_ENABLED` and
  `NOTIFICATIONS_ENABLED` are `false`), so Maestro flows that enter them from Home
  or More (`28`, `37`, `38`, `114`–`119`, `124`, `164`) cannot reach those screens.
- The API shell scripts in `scripts/` default to `http://` and do not accept the
  desktop's self-signed certificate; they need updating before they can run.
  `notifications-audit-e2e.sh` also still expects `DELETE /api/v1/auditlog`, which
  was removed.

## Existing Automated E2E Coverage

### Android

- [x] `mobile/android/maestro/00-onboarding-smoke.yaml` — cold-start smoke.
- [x] `mobile/android/maestro/01-pair-browse-play-clip.yaml` — pair → library → player → clip happy path. **Beta P0 baseline.**
- [x] `mobile/android/maestro/02-library-folder-back.yaml` — **regression**: system Back inside a folder returns to the library root.
- [x] `mobile/android/maestro/03-library-image-not-player.yaml` — **regression**: tapping an image does not open the video player.
- [x] `mobile/android/maestro/04-library-search-open.yaml` — search → open the first video result.
- [x] `mobile/android/maestro/05-player-play-pause-seek.yaml` — player transport (play/pause/seek).
- [x] `mobile/android/maestro/06-favorites-add-view.yaml` — favorite from player → Favorites screen.
- [x] `mobile/android/maestro/07-recently-played.yaml` — played video appears under Recently Played.
- [x] `mobile/android/maestro/08-downloads-screen.yaml` — Downloads opens from the Home shortcut.
- [x] `mobile/android/maestro/09-watch-together-create.yaml` — create a Watch Together session.
- [x] `mobile/android/maestro/10-settings-storage.yaml` — Settings → Storage screen.
- [x] `mobile/android/maestro/11-home-shortcuts.yaml` — Home shortcuts + content sections.
- [x] `mobile/android/maestro/12-video-codecs.yaml` — codec/container coverage (AV1/H.264/HEVC/VP9/MKV each mount the player).
- [x] `mobile/android/maestro/13-file-type-edge-cases.yaml` — corrupt video fails gracefully; PDF/archive/zero-byte/unicode files are handed to another app (no crash).
- [x] `mobile/android/maestro/14-search-edge.yaml` — search no-results + clear + recent searches.
- [x] `mobile/android/maestro/15-favorites-toggle.yaml` — favorite toggles both ways from the player menu.
- [x] `mobile/android/maestro/16-downloads-filters.yaml` — Downloads filter chips + empty state.
- [~] `mobile/android/maestro/17-settings-toggles.yaml` — Settings sections + toggles (no crash). **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [x] `mobile/android/maestro/18-watch-together-join-invalid.yaml` — invalid session-code join handled.
- [x] `mobile/android/maestro/19-nav-tabs.yaml` — bottom-nav switching across all tabs.
- [x] `mobile/android/maestro/20-library-filters-sort-view.yaml` — filter chips + sort dropdown (single row) + filter persistence across navigation + list/grid toggle.
- [x] `mobile/android/maestro/21-player-menu-subscreens.yaml` — player ⋮ menu sub-screens.
- ~~`manual-connect-blank-smoke.yaml`~~ — blank manual-connect never pairs. **Deleted**: it reached the Connect Hub through a removed button.
- ~~`manual-connect-unreachable-smoke.yaml`~~ — unreachable host → Connection Error screen. **Deleted**: it reached the Connect Hub through a removed button.
- [x] `mobile/android/maestro/22-clip-cut-save.yaml` — cut/trim a clip → "Saved — clip #N" (verified).
- [x] `mobile/android/maestro/24-sleep-timer.yaml` — sleep-timer preset → start → cancel (verified).
- [x] `mobile/android/maestro/25-playback-speed.yaml` — change playback speed (verified).
- [x] `mobile/android/maestro/disabled/28-chat-reachable.yaml` — **Tier-0 impl**: Chat reachable via Home → Messages (verified phone+tablet).
- [~] `mobile/android/maestro/29-transcode-reachable.yaml` — **Tier-0 impl**: Transcode reachable via Settings → Transcode Jobs (verified phone+tablet). **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [~] `mobile/android/maestro/30-settings-pickers.yaml` — **Tier-1 impl**: Theme/Subtitle/Quality pickers actionable + persist; legal links wired (verified). **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [x] `mobile/android/maestro/23-download-and-delete.yaml` — **Tier-2.1 impl**: on-device offline download from library → appears in Downloads → delete (authored; run on a paired emulator).
- [x] `mobile/android/maestro/31-download-duplicate.yaml` — **Tier-2.1 unhappy**: duplicate download de-duplicated ("already…" snackbar).
- [x] `mobile/android/maestro/32-storage-clear.yaml` — **Tier-1.8 impl**: Storage real-usage breakdown + Clear Cache.
- [x] `mobile/android/maestro/33-download-play-offline.yaml` — **Tier-2.1 impl**: play a completed download offline from the local file.
- [x] `mobile/android/maestro/34-audio-play.yaml` — **Tier-2.2 impl**: real audio playback from the library.
- [x] `mobile/android/maestro/35-bookmark-add-delete.yaml` — **Tier-2.3 impl**: add/delete a Room-persisted bookmark.
- [x] `mobile/android/maestro/36-share-file.yaml` — **Tier-3.1 impl**: share a file's shared-folder path via the system chooser.
- [x] `mobile/android/maestro/41-player-controls-auto-hide.yaml` — **Regression impl**: player overlay controls auto-hide ~5s into playback when untouched (were stuck on screen).
- [x] `mobile/android/maestro/42-player-download.yaml` — **Regression impl**: Download added to the player ⋮ menu; enqueues the offline download and reflects Downloading…/Downloaded state.
- [x] `mobile/android/maestro/43-audio-background-playback.yaml` — **Regression impl**: audio playback moved into a foreground `AudioPlaybackService` (MediaSessionService) — survives Home/return; media notification verified via adb (`dumpsys notification`).
- [x] `mobile/android/tunnelwand-stream/.maestro-optional/download-location-picker-entry.yaml` — **Tier-1.5 impl**: Download Location SAF picker opens + cancel keeps previous.
- [x] `mobile/android/maestro/26-equalizer.yaml` — **Tier-2.4 impl**: enable + preset applied to the audio session + persists across relaunch.
- [x] `mobile/android/maestro/27-aspect-ratio.yaml` — ⚠ passes but needs selector/timing tuning (flaky).
- [x] `mobile/android/maestro/disabled/37-notifications-back.yaml` — notifications entry + system Back returns to Home.
- [x] `mobile/android/maestro/disabled/38-chat-send.yaml` — send a chat message from a conversation.
- [x] `mobile/android/maestro/39-my-clips.yaml` — My Clips list opens and shows saved clips.
- [x] `mobile/android/maestro/40-user-profile.yaml` — Profile row hidden while accounts are disabled (not re-run since the change).

> **Implementation backlog:** the e2e pass surfaced many stubbed/unreachable
> actions (settings pickers, storage clear, download-from-library, chat,
> transcode, share, audio player, clips list, equalizer/bookmark persistence).
- [x] `mobile/android/tunnelwand-stream/.maestro/onboarding-smoke.yaml` — onboarding entry smoke.
- [x] `mobile/android/tunnelwand-stream/.maestro/qr-scanner-entry-smoke.yaml` — QR scanner entry smoke (rerouted through onboarding's own QR scanner after the onboarding restructure below).
- [x] `app/src/androidTest/java/com/tunnelwand/OnboardingSmokeTest.kt` — first-launch onboarding smoke cases.
- **Onboarding restructure**: `WelcomeScreen`'s "Sign in" button and the skip
  sheet, the only backend-free ways to the Auth graph and Connect Hub, are gone.
  The account smokes moved to `tunnelwand-stream/.maestro/disabled/`;
  `connect-smoke` and the `manual-connect-*` smokes were deleted. androidTest
  covers the Connect Hub (`ConnectionHubStateTest`,
  `ConnectionErrorActionsTest`).
- **Accounts disabled** (`ACCOUNTS_ENABLED = false`): Maestro `71`–`75`, `77`
  and `78` are in `maestro/disabled/`, and `SignInValidationTest`,
  `CreateAccountValidationTest`, `ForgotPasswordStateTest` and
  `SkipSignInDialogTest` are `@Ignore`d.

### Desktop

- [ ] `desktop/tunnelwand-desktop/e2e/specs/01-auth.spec.js` — auth/guest validation.
- [ ] `desktop/tunnelwand-desktop/e2e/specs/02-navigation.spec.js` — sidebar/navigation.
- [ ] `desktop/tunnelwand-desktop/e2e/specs/03-dashboard.spec.js` — dashboard cards and quick actions.
- [ ] `desktop/tunnelwand-desktop/e2e/specs/04-profile.spec.js` — profile guest/security/sign-out.
- [ ] `desktop/tunnelwand-desktop/e2e/specs/05-v1-pages.spec.js` — v1 page mount smoke.
- [ ] `scripts/api-smoke-test.sh` — v1 endpoint GET/list smoke. ✅ fixed: browse uses empty root path; revoke sends a refresh_token body.
- [ ] `scripts/happy-path-e2e.sh` — API happy path. ✅ fixed: same empty-root-path + revoke-body corrections.
- [x] `scripts/api-edge-cases.sh` — **API edge cases / security** (36 cases, verified): auth failures, refresh/revoke lifecycle, path traversal, range requests, validation, rate limiting. Self-pairs via the dev pair-code endpoint.
- [x] `desktop/tunnelwand-desktop/e2e/specs/06-recovery-reset.spec.js` — recovery-key + reset-local-profile validation/guards (needs `tauri-driver` to run).
- [x] `desktop/tunnelwand-desktop/e2e/specs/07-playlists.spec.js` — playlist create/rename/delete + item add/remove validation flows via real interaction (Tauri IPC only, no HTTP surface).
- [x] `desktop/tunnelwand-desktop/e2e/specs/08-clips.spec.js` — clip create/delete + validation flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/10-watchtogether.spec.js` — watch-together session create/join/leave flows, plus the idle-room state a session starts in now that creation takes no video. (`09-transcode.spec.js` deleted along with the desktop Transcode feature; numbering intentionally left with a gap at 09.)
- [x] `desktop/tunnelwand-desktop/e2e/specs/11-chat.spec.js` — chat send/list flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/12-notifications.spec.js` — notification list/mark-read/clear flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/13-auditlog.spec.js` — audit log list/clear flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/14-fileshare.spec.js` — file share add/remove flows (Tauri IPC only, no HTTP surface).
- [x] `desktop/tunnelwand-desktop/e2e/specs/15-downloads.spec.js` — downloads list/delete flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/16-favorites.spec.js` — favorites add/remove/toggle flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/17-history.spec.js` — watch history list/clear/delete-entry flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/18-search.spec.js` — library search validation flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/19-player.spec.js` — player page interaction flows.
- [x] `desktop/tunnelwand-desktop/e2e/specs/20-settings.spec.js` — settings save/video-folder add-remove/desktop-PIN flows.
- [x] `scripts/watchtogether-e2e.sh` — watch-together session HTTP API create/join/leave/sync coverage.
- [x] `scripts/chat-e2e.sh` — chat HTTP API send/list coverage.
- [x] `scripts/notifications-audit-e2e.sh` — notifications + audit log HTTP API coverage.
- [x] `scripts/recovery-e2e.sh` — mobile-approval + recovery-key password reset HTTP API coverage.
- [x] `scripts/system-stats-e2e.sh` — system stats / dashboard HTTP API coverage.
- [x] `scripts/browse-security-e2e.sh` — browse endpoint path-traversal and allowlist security coverage.
- [x] `scripts/clips-crop-e2e.sh` — clip creation (crop/trim) HTTP API coverage.
- [x] `scripts/favorites-history-e2e.sh` — favorites + watch history HTTP API coverage.
- [x] `scripts/library-fixture-e2e.sh` — library scan/query against a fixture media set.
- [x] `scripts/concurrency-e2e.sh` — concurrent request/race-condition coverage across desktop endpoints.

### Verified findings (turned into regression assertions)

- `GET /api/v1/browse?path=/` returns **403 "Access denied"** — `/` is the
  filesystem root (outside the library). The library root is the **empty path**.
  The two existing scripts were using `path=/` and are now fixed.
- `POST /api/v1/auth/revoke` requires a `{ "refresh_token": ... }` body (415
  without it) and ends the pairing session, so its access token is refused too.
  Both are asserted in `api-edge-cases.sh`.

## Reported Regression Cases

Bugs found during device testing, each with a regression test. Two are UI-level
(Maestro); the two PiP ones can't be asserted by Maestro because PiP is a system
overlay, so they use an **adb-assisted** recipe instead. All assume the desktop
library is the `test-media/` corpus (`scripts/fetch-test-media.sh`).

**Library tab overhaul note:** the flows below that navigate `test-media`
predate the Library tab's indexed-view-by-default overhaul (see
[`android.md`](../reference/android.md)'s Files section) — the bug narratives and fixes below are still
accurate, but reaching `test-media` now requires tapping the top-bar
"Browse folders" action first; see `mobile/android/maestro/README.md`'s
"Library tab: indexed view is now the default" note for the full mechanics
(also covers `BrowseMode` persisting across tab switches but not relaunches,
and non-media files being hidden behind "Show all files").

### 1. Library: system Back inside a folder should go up one level

- **Bug:** in a nested folder, system Back popped the whole screen instead of
  going up one folder. **Fix:** `BackHandler` in `FileBrowserScreen`.
- **Test:** `mobile/android/maestro/02-library-folder-back.yaml` —
  descend into a folder, press Back, assert still on the library root.

### 2. Library: tapping an image must not open the video player

- **Bug:** images opened the (black/broken) video player. **Fix:**
  `FileEntry.isPlayableVideo` now treats a known image extension as never-video,
  even if the server reports a `video/*` mime type.
- **Test:** `mobile/android/maestro/03-library-image-not-player.yaml` — open
  the `image` folder, tap an image, assert the player did not open.

### 3. PiP should only auto-enter while a video is playing

- **Bug:** pressing Home from any screen entered PiP even with nothing playing.
  **Fix:** `VideoPipController.setEnabled` is now driven by
  `playbackState == Playing`, and pushes `autoEnter=false` params when not
  playing so Android 12+ stops auto-entering.
- **Test (adb-assisted):** PiP state isn't visible to Maestro. Verify with adb:
  ```bash
  S=192.168.0.60:5555            # your `adb devices` serial
  # On a NON-player screen (e.g. Library), background the app, then check PiP:
  adb -s $S shell input keyevent KEYCODE_HOME
  adb -s $S shell dumpsys activity com.tunnelwand | grep -i 'PictureInPicture\|mPip'
  # Expect: NOT in PiP (no active PiP / supportsPip without entering).
  # Repeat WHILE a video is playing in the player → expect it DOES enter PiP.
  ```

### 4. Closing the PiP window (X) should stop playback

- **Bug:** closing PiP via its X left the video running in the background.
  **Fix:** `MainActivity.onPictureInPictureModeChanged` detects close (activity
  stopped, not expanded) and calls `VideoPipController.notifyPipClosed()`, which
  pauses the player and pops the player screen.
- **Test (adb-assisted):**
  ```bash
  S=192.168.0.60:5555
  # With a video playing, enter PiP, then dismiss the PiP window (tap its X),
  # then confirm no audio/playback session remains:
  adb -s $S shell dumpsys media_session | grep -iA3 tunnelwand   # no active playback
  adb -s $S shell dumpsys activity com.tunnelwand | grep -i 'PictureInPicture'  # not in PiP
  ```

> The two adb recipes are candidates for a small `scripts/pip-regression.sh` if
> we want them runnable in one shot; left manual for now since they need a human
> to drive PiP enter/close gestures.

## Coverage Audit — Gaps Found Outside the Original Backlog

A final pass after all 144 planned Maestro flows and 19 instrumented tests were
implemented: walk the real `TunnelWandNavHost`/feature nav graphs and every
`@Composable fun *Screen(` in `feature/*`, cross-reference against every
existing flow/test, and separately check for systematically-missing
*interaction types* (deep links, notification/widget entry points, share-intent
receiving, config changes, error/loading states) that the original backlog
never enumerated because nobody thought to ask about them. Two real gaps were
implemented as new flows; the rest are either confirmed non-issues (documented
here so nobody re-investigates them) or recorded as gaps needing infrastructure
this repo doesn't have yet.

### Implemented

- [x] **First-run onboarding → real pairing → `AllSetScreen` was completely
  untested.** Every onboarding flow (`65`–`78`, `70`) either uses
  `clearState: true` with no live server (never actually pairs) or stops at
  "Scan QR Code" (`70-install-desktop-back-next.yaml`). The one flow that does
  pair for real, `01-pair-browse-play-clip.yaml`, uses `clearState: false`
  plus a saved "recent server" tile, which routes through `ConnectionGraph`
  straight to `FileBrowserRoute` — it never touches `WelcomeScreen`,
  `PrivacyTermsScreen`, `OnboardingSlidesScreen`, `PermissionsScreen`,
  `InstallDesktopScreen`, the onboarding graph's own `QRScannerRoute`/
  `ManualIPRoute` (a different manual-entry screen from the Connect Hub's
  "Manual Connect" section that `49`–`54` cover), or `AllSetScreen`. Verified
  via grep: "You're All Set!" / "Start Exploring" / `AllSetRoute` appeared
  nowhere else in `mobile/android/maestro/*.yaml`. This is the single most
  common day-1 real-user journey (install → wizard → first pair → library)
  and had zero E2E coverage. Implemented as
  [`166-onboarding-first-run-pair.yaml`](../../mobile/android/maestro/166-onboarding-first-run-pair.yaml).
  **Verified passing live** (API 36 emulator, real desktop pair-code
  endpoint). **Two Maestro gotchas found and documented in the flow header**:
  (1) `ManualIPScreen`'s fields have no `label`, only a `placeholder`, so they
  must be focused by placeholder text, not label text like `49`–`54` use; (2)
  a `waitForAnimationToEnd` is required between filling the first field and
  tapping the second — without it the second `tapOn` silently lands nowhere.
  **UPDATED (onboarding restructure)**: `OnboardingSlidesScreen` and
  `InstallDesktopScreen` were both dropped from the wizard and a real pairing now lands directly on
  `HomeRoute` instead of `AllSetScreen` (no longer used) — the flow (still
  named `166-onboarding-first-run-pair.yaml` for cross-reference history)
  was updated to match the new 5-screen wizard and to assert landing on the
  Home tab instead of "You're All Set!".
- [x] **`VideoInfoRoute` and the in-player `ShareRoute` were unreachable dead
  code, undocumented by any dedicated flow.** Same class of bug as
  `PlaybackSettingsRoute` (`96-player-playback-settings.yaml`) and
  `AboutRoute`/`FeedbackRoute` (`135-settings-about-privacy-feedback.yaml`),
  but neither had its own flow — the only place either was even mentioned was
  a passing reference in `ChatDraftRotationTest.kt`'s doc comment (which was
  itself wrong about a different route in the same list). **Since fixed**:
  `PlayerTopBar.kt` gained "Video info" and "Share" `MenuItem`s in the
  overflow menu, wired through new `onInfo`/`onShare` parameters on
  `VideoPlayerScreen`/`PlayerNavigation.kt` to
  `navigate(VideoInfoRoute(videoPath))` / `navigate(ShareRoute(videoPath))`.
  [`167-player-video-info-share-unreachable.yaml`](../../mobile/android/maestro/167-player-video-info-share-unreachable.yaml)
  was rewritten to open both real screens instead of asserting their
  absence. Not re-run in this session (no attached device/emulator) — needs
  a live pass before being trusted as a regression guard.

### Documented gap (not implemented — needs infrastructure this repo doesn't have)

- [ ] **Media-session notification transport controls / tap-to-reopen.**
  `AudioPlaybackService` (a `MediaSessionService`) posts a real system media
  notification with transport controls; Maestro cannot reliably inspect or
  interact with the notification shade. `43-audio-background-playback.yaml`
  already documents this limitation and covers the Maestro-observable half
  (backgrounding doesn't stop playback); the notification itself still needs
  the `adb shell dumpsys notification --noredact` manual recipe already noted
  in that flow's header. No further action taken here — recorded so the next
  audit doesn't re-discover it.

### Confirmed non-issues (audited and ruled out, not gaps)

- **Deep links**: `AndroidManifest.xml` has exactly one `intent-filter`
  (`MAIN`/`LAUNCHER` on `MainActivity`) and zero `deepLink`/`deepLinks` usage
  anywhere under `app/src`. The app registers no custom URI scheme or App
  Links domain. There is nothing to write a deep-link E2E flow against.
- **Share-intent receiving**: the app is not a share target — no
  `ACTION_SEND`/`ACTION_SEND_MULTIPLE` `intent-filter` exists anywhere in the
  manifest. (The app only *sends* shares out, via `Intent.ACTION_SEND` from
  the file-row "Share" action, already covered by `36-share-file.yaml`.)
- **Widget entry points**: no `AppWidgetProvider`/home-screen widget exists in
  this app.
- **Dark/light theme toggle mid-session**: there is no such feature, and this
  audit's premise that one might be in progress was checked against the
  working tree and found backwards. a change to `TunnelWandTheme.kt`
  *removed* `LightColorScheme`/`LightExtendedColors` and the `darkTheme: Boolean`
  parameter entirely, collapsing the theme to permanently dark-only (the
  function doc now literally says "TunnelWand is a dark-themed app"). There
  was never a runtime dark/light toggle to test — `SettingsScreen.kt` has no
  theme-related list item. Nothing to implement.

### Bug found in the existing test suite (fixed)

- **`ChatDraftRotationTest.kt`'s doc comment misidentified `ChatConversationRoute`
  as dead code.** It claimed "`ChatConversationRoute` has no real `navigate()`
  call site anywhere in the production app," but `ChatNavigation.kt`'s
  `ChatListScreen(onChatClick = { chatId -> navController.navigate(ChatConversationRoute(chatId)) })`
  wires it up correctly, and `38-chat-send.yaml` already drives this exact
  path live end-to-end (Home → Messages → open a device conversation → send).
  The dead-route pattern the comment describes is real for the *other* routes
  it lists (`AboutRoute`, `FeedbackRoute`, `PlaybackSettingsRoute`,
  `VideoInfoRoute`, the in-player `ShareRoute`) — `ChatConversationRoute` was
  just incorrectly swept into that list. Comment corrected in place; no
  behavior change.

### Dead code found, not testable (nothing to write a flow against)

- **`ConnectSecondsScreen.kt`, `CinemaPlaybackScreen.kt`, `ControlMediaScreen.kt`**
  (`feature/onboarding/src/main/java/.../presentation/`) were fully orphaned:
  a repo-wide grep for each composable's name returned only its own
  declaration file. `OnboardingSlidesScreen.kt` — the screen these looked like
  they were meant to back — instead built its three slides from an inline
  `private data class OnboardingSlide` list and never referenced any of the
  three. Unlike the dead-route findings above, these composables had no
  route at all, so there was no reachable-but-broken path to assert against;
  this was a code-cleanup item, not an E2E gap.
  **Still in the tree**: these files, `OnboardingSlidesScreen.kt`,
  `InstallDesktopScreen.kt` and `AllSetScreen.kt` are not used by the onboarding
  graph since the restructure, but have not been deleted — see `docs/reference/android.md`'s Onboarding notes).

### Suspected bug in an existing flow (not fixed — flagged for follow-up)

- **`01-pair-browse-play-clip.yaml`** declares `env: { PAIRING_CODE: "",
  RECENT_SERVER: "192.168.0.192:5697" }` and is documented to be invoked as
  `maestro test --env PAIRING_CODE=123456 ...`. That is exactly the buggy
  pattern this audit reproduced repeatedly while building `166` (see above,
  and the "`env:` block default beats `--env`" gotcha in
  `docs/skills/maestro-e2e/SKILL.md`): a flow's own `env:` default always
  wins, so `${PAIRING_CODE}` likely always resolves to the empty string
  regardless of what `--env PAIRING_CODE=...` passes on the command line.
  **Not confirmed live** in this pass (would require a device sitting at the
  Connect Hub with a saved "recent server" tile and no active pairing, which
  wasn't available without disrupting other in-progress runs) — flagged by
  strong analogy to the reproduced-and-fixed case in `166`, not by direct
  reproduction. Whoever next touches `01` should verify by dumping
  `~/.maestro/tests/<run-id>/commands-*.json` for a real run and checking
  whether the `defineVariablesCommand` order matches the bad pattern, and if
  so, drop `PAIRING_CODE`/`RECENT_SERVER` from the flow's `env:` block the
  same way `166` does.

No prompt-injection or hidden-instruction content was found in any file read
during this audit.

## Android Maestro Flow Backlog

### Onboarding and Auth

> **Numbering note:** same convention as the Connection and Pairing section
> below — the filenames here (`01`–`14`) are the catalog's original planned
> IDs, but this repo's `mobile/android/maestro/` flows are numbered strictly
> sequentially by creation order, and `01`–`64` were already claimed. All 14
> flows below were implemented continuing the sequence at `65` through `78`,
> all in `mobile/android/maestro/` (not `.maestro/`, despite being
> backend-free) to keep the batch's numbering contiguous. All 14 were run and
> verified passing on an Android 16 (API 36) emulator.

> **Onboarding restructure update**: `WelcomeScreen`'s "Sign in" CTA and
> `SkipWarningScreen` (the "Skip Sign In? → Continue Without Account" sheet)
> were both removed — an account is now fully optional, with sign-in reached
> only via Settings → Profile once already inside the app. Those two were
> the only backend-free way into the Auth graph / Connect Hub for a black-box
> UI driver like Maestro, so `03`, `06`–`14` below no longer have a
> backend-free flow to implement against and were **deleted**, with
> equivalent coverage moved to `androidTest` where possible (see
> `mobile/android/maestro/README.md`'s "backend-free coverage was removed"
> note). `01`, `02`, `05` were updated in place for the new 5-screen wizard;
> `04` (permissions-denied's final assertion) was updated the same way.

- [x] `01-welcome-entry.yaml` — launch clean app and assert Welcome, Get Started. Implemented as [`65-welcome-entry.yaml`](../../mobile/android/maestro/65-welcome-entry.yaml). Verified passing. **Updated**: now asserts NO "Sign in" (removed from `WelcomeScreen`).
- [x] `02-privacy-terms-required.yaml` — continue blocked until consent is selected. Implemented as [`66-privacy-terms-required.yaml`](../../mobile/android/maestro/66-privacy-terms-required.yaml). Verified passing. **Verified finding**: a disabled Compose `Button` still reports `enabled: true` in the accessibility tree (only `clickable` flips to `false`, which Maestro's selector can't assert on) — see the flow's header. Added `privacy_terms_checkbox`/`privacy_policy_checkbox` `testTag`s to `PrivacyTermsScreen.kt` (the checkboxes had no other selector). **Updated**: Continue now goes straight to Permissions (the feature-slides pager formerly here was removed).
- ~~`03-onboarding-slides-next.yaml`~~ — advance through all slides. Was `67-onboarding-slides-next.yaml` (deleted). **Deleted** (onboarding restructure) — the 3-slide feature pager no longer exists.
- ~~`04-onboarding-slides-skip.yaml`~~ — skip slides and continue flow. Was `68-onboarding-slides-skip.yaml` (deleted). **Deleted** (onboarding restructure) — the 3-slide feature pager no longer exists.
- ~~`05-permissions-denied.yaml`~~ — denied permissions do not crash. Was `69-permissions-denied.yaml` (deleted). **Deleted** (permissions restructure) — PermissionsScreen no longer requests Camera/Mic/Notifications, only Storage, which is never a real runtime grant on that screen (derived purely from `Build.VERSION.SDK_INT`), so there is nothing left on it for a denial to gate. See `PermissionScreenStatesTest` (androidTest) for the screen's current coverage. Camera-denial moved with the permission itself to QRScannerScreen's own contextual request, covered by [`46-qr-camera-denied.yaml`](../../mobile/android/maestro/46-qr-camera-denied.yaml). Notifications-denial at first-download-start (feature/files, feature/player) has no dedicated flow yet — tracked backlog gap.
- ~~`06-install-desktop-back-next.yaml`~~ — install desktop navigation. Was `70-install-desktop-back-next.yaml` (deleted). **Deleted** (onboarding restructure) — `InstallDesktopScreen` no longer exists; Permissions↔QRScanner back/forward is covered by `OnboardingRouteOrderTest` (androidTest) instead.
- ~~`07-sign-in-validation.yaml`~~ — invalid email/short password/blank submit. Was [`71-sign-in-validation.yaml`](../../mobile/android/maestro/disabled/71-sign-in-validation.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — reachability lost; see `SignInValidationTest` (androidTest).
- ~~`08-sign-in-skip-confirm-cancel.yaml`~~ — cancel skip dialog. Was [`72-sign-in-skip-confirm-cancel.yaml`](../../mobile/android/maestro/disabled/72-sign-in-skip-confirm-cancel.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — `SkipWarningScreen` no longer exists.
- ~~`09-sign-in-skip-confirm-continue.yaml`~~ — confirm skip dialog. Was [`73-sign-in-skip-confirm-continue.yaml`](../../mobile/android/maestro/disabled/73-sign-in-skip-confirm-continue.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — `SkipWarningScreen` no longer exists; see `ConnectionHubStateTest`/`ConnectionErrorActionsTest` (androidTest, via `OnboardingCompletedRule`) for Connect-Hub coverage.
- ~~`10-create-account-validation.yaml`~~ — invalid username/email/password/mismatch. Was [`74-create-account-validation.yaml`](../../mobile/android/maestro/disabled/74-create-account-validation.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — reachability lost; see `CreateAccountValidationTest` (androidTest).
- ~~`11-forgot-password-validation.yaml`~~ — invalid email shows and clears the field error. Was [`75-forgot-password-validation.yaml`](../../mobile/android/maestro/disabled/75-forgot-password-validation.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — reachability lost; see `ForgotPasswordStateTest` (androidTest).
- ~~`12-social-placeholders.yaml`~~ — social sign-in entry checks. Was `76-social-placeholders.yaml`. **Deleted** with social sign-in. Google sign-in has since returned (no Apple or GitHub); it has no flow, being unreachable while accounts are disabled.
- ~~`13-auth-back-navigation.yaml`~~ — back behavior across auth screens. Was [`77-auth-back-navigation.yaml`](../../mobile/android/maestro/disabled/77-auth-back-navigation.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — `SkipWarningScreen` no longer exists and Sign In's predecessor is no longer Welcome; reachability lost, no `androidTest` replacement — tracked backlog gap.
- ~~`14-large-font-auth.yaml`~~ — auth screens with large system font. Was [`78-large-font-auth.yaml`](../../mobile/android/maestro/disabled/78-large-font-auth.yaml). **Retired** (file kept, carries a `DISABLED` header) (onboarding restructure) — reachability lost, no `androidTest` replacement — tracked backlog gap.

### Connection and Pairing

> **Numbering note:** the filenames below (`20`–`40`) are the catalog's original
> planned IDs. This repo's actual `mobile/android/maestro/` flows are numbered
> **strictly sequentially by creation order**, not by catalog section, and `20`
> through `43` were already claimed by earlier library/player/feature flows (see
> the table in `mobile/android/maestro/README.md`). All 21 flows below were
> therefore implemented continuing the sequence at `44`, through `64`. The
> mapping from catalog ID to actual filename is listed after each item.

> **✅ Onboarding restructure — fixed**: `44` through `54`, `57`, and `58`
> (13 of the 21 flows below) used to `tapOn: "Sign in"` as their
> `clearState: true` entry point into a fresh, unpaired Connect Hub — that
> shortcut ("Sign in" → "Skip" → "Continue Without Account") no longer
> exists. All 13 were rewritten onto the same `clearState: false` /
> already-paired-then-Connect-Hub precondition `55`, `56`, `59`–`64` already
> used, and updated for `ConnectHubScreen.kt`'s manual-connect redesign
> (Manual Connect collapsed behind a "Connect Manually" toggle, submit button
> now "Connect"). `44` additionally needs the saved server removed after
> pairing once, to reach a genuinely empty state — see each flow's header.
>
> **Manual pairing**: both manual forms take the address, the pairing code and
> the desktop's certificate fingerprint (shown on the desktop Pair screen).
> `25`–`30` assert the specific messages; `26`, `29` and `30` need a live
> desktop and `CERT_SHA256`.

- [x] `20-connect-hub-empty.yaml` — connection hub empty state. Implemented as [`44-connect-hub-empty.yaml`](../../mobile/android/maestro/44-connect-hub-empty.yaml). **Assumption**: needs a device that completed onboarding once and then had its saved server removed.
- [x] `21-qr-scanner-entry.yaml` — QR scanner opens and manual entry is reachable. Implemented as [`45-qr-scanner-entry.yaml`](../../mobile/android/maestro/45-qr-scanner-entry.yaml). **Assumption**: same already-paired-once, currently-on-Connect-Hub precondition as `31`.
- [x] `22-qr-camera-denied.yaml` — camera denied fallback. Implemented as [`46-qr-camera-denied.yaml`](../../mobile/android/maestro/46-qr-camera-denied.yaml). **Assumption**, same precondition as `21`.
- [x] `23-qr-invalid-payload.yaml` — malformed QR error. Implemented as [`47-qr-invalid-payload.yaml`](../../mobile/android/maestro/47-qr-invalid-payload.yaml). **Assumption + best-effort**: same precondition as `21`; Maestro cannot aim the camera, so the scan itself is a manual step. An emulator's virtual-scene camera can show a QR image (see the flow's header).
- [x] `24-qr-expired-code.yaml` — expired QR code error. Implemented as [`48-qr-expired-code.yaml`](../../mobile/android/maestro/48-qr-expired-code.yaml). **Assumption + best-effort**: same camera limitation as `23`. The desktop's rejection of a stale code is covered by `30`.
- [x] `25-manual-pair-host-only.yaml` — host without port. Implemented as [`49-manual-pair-host-only.yaml`](../../mobile/android/maestro/49-manual-pair-host-only.yaml). The app dials the default port 3030; the error names `127.0.0.1:3030`. No desktop needed.
- [x] `26-manual-pair-host-port.yaml` — host with port. Implemented as [`50-manual-pair-host-port.yaml`](../../mobile/android/maestro/50-manual-pair-host-port.yaml). host:port + fresh code + certificate fingerprint pairs and lands on Home.
- [x] `27-manual-pair-invalid-host.yaml` — invalid host. Implemented as [`51-manual-pair-invalid-host.yaml`](../../mobile/android/maestro/51-manual-pair-invalid-host.yaml). "Can't find <host> on this network ..." (friendly text in place of the raw "Unable to resolve host"). No desktop needed.
- [x] `28-manual-pair-invalid-port.yaml` — invalid port. Implemented as [`52-manual-pair-invalid-port.yaml`](../../mobile/android/maestro/52-manual-pair-invalid-port.yaml). Rejected before any network call; no fallback to 3030.
- [x] `29-manual-pair-bad-code.yaml` — wrong code. Implemented as [`53-manual-pair-bad-code.yaml`](../../mobile/android/maestro/53-manual-pair-bad-code.yaml). The desktop rejects it: "Invalid or expired pairing code".
- [x] `30-manual-pair-expired-code.yaml` — expired code. Implemented as [`54-manual-pair-expired-code.yaml`](../../mobile/android/maestro/54-manual-pair-expired-code.yaml). Pass a code older than 5 minutes, or one already used (the desktop answers both the same way).
- [x] `31-saved-server-connect.yaml` — saved server reconnect. Implemented as [`55-saved-server-connect.yaml`](../../mobile/android/maestro/55-saved-server-connect.yaml). **Assumption**: needs a device already paired once (saved server row in Room) that currently resolves to the Connect Hub rather than Home — see the flow's header comment for how that state arises. An unreachable desktop no longer deactivates the server (Home shows it Offline with "Retry" and "Pair again"), so the precondition is now "Pair again", then "Disconnect" on the saved server.
- [x] `32-saved-server-offline.yaml` — saved server offline. Implemented as [`56-saved-server-offline.yaml`](../../mobile/android/maestro/56-saved-server-offline.yaml). Same precondition as `31`, with the desktop server deliberately kept off. The failure no longer deactivates the server.
- [x] `33-server-error-retry.yaml` — retry from error screen. Implemented as [`57-server-error-retry.yaml`](../../mobile/android/maestro/57-server-error-retry.yaml). Same precondition as `31` (reached via a failed manual-connect attempt). Originally caught a real `ConnectionViewModel` scope-mismatch bug (infinite bounce back to the error screen); fixed in `ConnectionNavigation.kt`, flow still passes.
- [x] `34-connect-different-server.yaml` — connect different server path. Implemented as [`58-connect-different-server.yaml`](../../mobile/android/maestro/58-connect-different-server.yaml). Same precondition as `31`, same pattern as `33`. Same scope-mismatch bug, same fix, still passes.
- [x] `35-server-options-sheet.yaml` — options sheet. Implemented as [`59-server-options-sheet.yaml`](../../mobile/android/maestro/59-server-options-sheet.yaml). Same precondition as `31`.
- [x] `36-server-rename.yaml` — rename saved server. Implemented as [`60-server-rename.yaml`](../../mobile/android/maestro/60-server-rename.yaml). Same precondition as `31`.
- [x] `37-server-delete-cancel.yaml` — cancel delete. Implemented as [`61-server-delete-cancel.yaml`](../../mobile/android/maestro/61-server-delete-cancel.yaml) (`37` was already `37-notifications-back.yaml`). Same precondition as `31`.
- [x] `38-server-delete-confirm.yaml` — confirm delete. Implemented as [`62-server-delete-confirm.yaml`](../../mobile/android/maestro/62-server-delete-confirm.yaml) (`38` was already `38-chat-send.yaml`). Same precondition as `31`; destructive (removes the saved server).
- [x] `39-server-set-default.yaml` — set default. Implemented as [`63-server-set-default.yaml`](../../mobile/android/maestro/63-server-set-default.yaml) (`39` was already `39-my-clips.yaml`). Same precondition as `31`.
- [x] `40-server-disconnect.yaml` — disconnect active server. Implemented as [`64-server-disconnect.yaml`](../../mobile/android/maestro/64-server-disconnect.yaml) (`40` was already `40-user-profile.yaml`). **Best-effort**: "Disconnect" only shows for the active server on a screen (Server Management) that's part of the pre-Home Connection graph, which normal navigation doesn't reach while actively/healthily connected — see the flow's header comment for the session-expiry precondition that reaches it.

### Library, Search, Player, and Audio

> Implemented this batch as `79`–`100` in `mobile/android/maestro/` (continuing
> the strictly-sequential numbering; `20`–`78` were already claimed by earlier
> batches). This range now overlaps the *planned* `80`–`118` IDs below under
> "Android Feature Flows" — those are unaffected (still just placeholders) but
> whoever implements that section next should continue numbering from `101`,
> not `80`.

- [x] `50-library-root-empty.yaml` — empty library. Implemented as [`79-library-root-empty.yaml`](../../mobile/android/maestro/79-library-root-empty.yaml). **Assumption**: needs a desktop paired with zero library folders configured — not verified live this batch (the shared dev setup already has `test-media/` added; would require a second desktop instance or temporarily unconfiguring the shared one).
- [x] `51-library-root-populated.yaml` — populated root. Implemented as [`80-library-root-populated.yaml`](../../mobile/android/maestro/80-library-root-populated.yaml). Verified passing.
- [x] `52-library-nested-folder.yaml` — nested folder and back. ✅ implemented as `02-library-folder-back.yaml`.
- [x] `53-library-long-unicode-names.yaml` — long/unicode names. Implemented as [`81-library-long-unicode-names.yaml`](../../mobile/android/maestro/81-library-long-unicode-names.yaml) (`other/ünïcødé_名前.txt` + `video/Nested Folder/Season 01/episode 1 (with spaces).mp4`). Written and reviewed; not re-verified live at the very end of this batch's session after the emulator became unstable (see batch report).
- [x] `54-library-many-items-scroll.yaml` — large folder scroll. Implemented as [`82-library-many-items-scroll.yaml`](../../mobile/android/maestro/82-library-many-items-scroll.yaml) (`video/Pagination Test/`, 24 clips). Verified passing.
- [x] `55-library-offline-error-retry.yaml` — offline and retry. Implemented as [`83-library-offline-error-retry.yaml`](../../mobile/android/maestro/83-library-offline-error-retry.yaml). **Assumption**: needs the desktop server stopped/frozen before app launch; see the flow's header for the exact procedure (verified conceptually via `kill -STOP` on the desktop dev process, but not captured as a clean recorded run — see batch report).
- [x] `56-search-exact-result.yaml` — exact search. Implemented as [`84-search-exact-result.yaml`](../../mobile/android/maestro/84-search-exact-result.yaml). **Bug fixed and re-verified live**: `GET /api/v1/videos/search` (what `FileApi.kt` calls) previously did not exist on the desktop server, and even `FileRepositoryImpl.searchVideos` never called it — it filtered a non-recursive `browse()` of the library root instead, which can only ever list top-level folders. Fixed both sides: the desktop now registers `GET /api/v1/videos/search?q=<term>` (`desktop/tunnelwand-desktop/src-tauri/src/features/media/handlers.rs::search_handler` — recursive, case-insensitive filename substring match over the configured library roots, registered in `features/server/router.rs`), and `FileRepositoryImpl.searchVideos` now calls `fileApi.searchVideos(query)` and maps the results to `FileEntry`. Verified via curl against the live dev server and via a full Maestro re-run — flow passes end-to-end (search → tap result → player opens).
- [x] `57-search-partial-result.yaml` — partial search. Implemented as [`85-search-partial-result.yaml`](../../mobile/android/maestro/85-search-partial-result.yaml). Same fix as `56`; verified live — a substring term correctly returns every matching file.
- [x] `58-search-no-results.yaml` — no result. ✅ satisfied by existing `14-search-edge.yaml` (already asserts the "No results found" empty state + subtitle + recent-searches surface). Re-verified live after the `56`/`57` fix — still passes.
- [x] `59-search-history-clear.yaml` — search history and clear. Implemented as [`86-search-history-clear.yaml`](../../mobile/android/maestro/86-search-history-clear.yaml). Verified passing — history recording (`saveSearchQuery`) runs unconditionally before the search API call, independent of whether the query matches anything. Updated to use a short nonsense query (`zzzqqq`) instead of `bbb_hevc`, since the latter is now a real match (`bbb_hevc_720p_2mb.mp4`) now that `56`/`57`'s bug is fixed.
- [x] `60-player-mp4-basic.yaml` — MP4 play/pause/seek. Implemented as [`87-player-mp4-basic.yaml`](../../mobile/android/maestro/87-player-mp4-basic.yaml) (pinned to `bbb_h264_720p_2mb.mp4` for determinism). Verified passing.
- [x] `61-player-resume-position.yaml` — resume position. Implemented as [`88-player-resume-position.yaml`](../../mobile/android/maestro/88-player-resume-position.yaml). Written and reviewed; not re-verified live after the emulator became unstable late in this batch's session — see batch report.
- [x] `62-player-landscape.yaml` — landscape player. Implemented as [`89-player-landscape.yaml`](../../mobile/android/maestro/89-player-landscape.yaml). Verified passing after fixing two real issues found while writing it: (1) the player's controls auto-hide race (rotating right after opening the player without an extra `waitForAnimationToEnd` between `setOrientation` and the next assertion), and (2) a file-browser rotation bug narrowed down and **fixed** under `143-rotation-core-screens.yaml` below.
- [x] `63-player-network-drop.yaml` — server stops during playback. Implemented as [`90-player-network-drop.yaml`](../../mobile/android/maestro/90-player-network-drop.yaml). **Bug found and fixed** (tracked bug #15). **Original finding**: there was no player-error UI anywhere in the app (`VideoPlayerScreen`'s `Player.Listener` had no `onPlayerError` override) — a dropped stream just stalled silently forever with no error or retry affordance. **Fix**: `PlayerViewModel.kt` gained a `playerError: StateFlow<String?>` (mirrors the existing `ClipMakerState.errorMessage`/`dismissClipError()` shape) plus `setPlayerError()`/`dismissPlayerError()`/`retryPlayback()`; `VideoPlayerScreen.kt`'s `Player.Listener` now overrides `onPlayerError`, maps `PlaybackException.errorCode` to a short message, and a new compact in-player overlay (`PlayerErrorOverlay.kt`, styled after `ConnectionErrorScreen`'s icon-in-a-circle but not full-screen) shows it with Retry/Back actions. Still a best-effort, two-phase flow (Maestro can't coordinate freezing an external process mid-flow) — the scripted body covers the deterministic open+play+back part; the header documents the manual repro (`kill -STOP` the desktop server + `adb emu network speed gsm` to prevent full buffering) used to verify live that "Playback failed" / "Connection lost. Check your network and try again." now appears with working Retry/Back after ExoPlayer's retry/backoff (~50s observed).
- [x] `64-player-corrupt-file.yaml` — corrupt file failure. Implemented as [`91-player-corrupt-file.yaml`](../../mobile/android/maestro/91-player-corrupt-file.yaml) (dedicated/focused version of the corrupt-file case already covered in `13-file-type-edge-cases.yaml`). **Bug found and fixed** (tracked bug #15, same fix as `63` above). Flow now opens `corrupt_truncated.mp4` and asserts the new error overlay appears ("Playback failed" / "This video appears to be corrupt or unsupported."), Retry re-attempts (fails again as expected — the file is genuinely corrupt), and Back returns to Desktop Library. Verified passing live.
- [x] `65-player-video-only.yaml` — video-only file. Implemented as [`92-player-video-only.yaml`](../../mobile/android/maestro/92-player-video-only.yaml) (`video/video_only_no_audio.mp4`). Verified passing.
- [x] `66-player-portrait-video.yaml` — portrait video layout. Implemented as [`93-player-portrait-video.yaml`](../../mobile/android/maestro/93-player-portrait-video.yaml) (`video/portrait_1080x1920.mp4`). Written and reviewed; not re-verified live — the local emulator became unstable (repeatedly dropped/crashed, see batch report) right as this flow was queued to run.
- [x] `67-player-long-seek.yaml` — large file seek. Implemented as [`94-player-long-seek.yaml`](../../mobile/android/maestro/94-player-long-seek.yaml) (`video/large_150mb_seektest.mp4`, the corpus's dedicated range-request fixture). Written and reviewed; not re-verified live — see batch report.
- [x] `68-player-subtitles-screen.yaml` — subtitles/audio screen. Implemented as [`95-player-subtitles-screen.yaml`](../../mobile/android/maestro/95-player-subtitles-screen.yaml) (`video/embedded_soft_subs.mkv`). Verified passing.
- [x] `69-player-playback-settings.yaml` — playback settings. Implemented as [`96-player-playback-settings.yaml`](../../mobile/android/maestro/96-player-playback-settings.yaml). **Bug found and fixed.** `PlaybackSettingsScreen` (Speed/Aspect Ratio/Auto-play/Remember position/Hardware decoding/Quality) was fully implemented and routed (`PlayerNavigation.kt`'s `composable<PlaybackSettingsRoute>`, and `onPlaybackSettings = { navController.navigate(PlaybackSettingsRoute) }` was already wired at the `VideoPlayerScreen` call site), and `VideoPlayerScreen` already accepted an `onPlaybackSettings` callback parameter — but nothing in the player UI ever called it: `PlayerTopBar`'s overflow menu had no "Playback settings" entry, and `VideoPlayerScreen` never forwarded its own `onPlaybackSettings` parameter down into `PlayerTopBar`. Verified in isolation first (`PlaybackSettingsScreen.kt` compiles cleanly against `PlayerViewModel`'s `playbackSpeed`/`aspectRatio`/`autoPlayNext`/`rememberPosition`/`hardwareDecoding` state and setters, and the designsystem `Tw*` components it uses) — not dead-for-a-reason, just unreachable. **Fix**: `PlayerTopBar.kt` gained a `Playback settings` `MenuItem` (grouped with Subtitles/Audio track/Aspect ratio) wired to a new `onPlaybackSettings` parameter, and `VideoPlayerScreen.kt` forwards its existing `onPlaybackSettings` callback to it. The new item is a plain nav-away action, not a dropdown, so it needed no changes to the `anyMenuExpanded` (`speedExpanded || overflowExpanded || volumeExpanded`) signal from the `71-player-queue.yaml` fix. Flow rewritten to open the real screen, assert its controls (Speed/Aspect Ratio/Auto-play next/Remember position/Hardware decoding/Quality), toggle a setting, and back out — verified passing live twice. `21-player-menu-subscreens.yaml` was also updated to tap through to the real screen in its "Playback settings" section (previously a stale comment with no matching tap). Regression-checked: `98-player-queue.yaml` still passes 3/3 consecutive runs (the new menu item didn't disturb the `71-player-queue.yaml` auto-hide-timing fix), the full overflow menu (all 9 items including the new one) renders correctly in one dropdown open, and `24-sleep-timer.yaml` passes clean. `21-player-menu-subscreens.yaml` and `26-equalizer.yaml` showed the same pre-existing, environment-level flakiness noted in the `71-player-queue.yaml` entry below (reproduced identically against the unmodified files, unrelated to this fix).
- [x] `70-player-chapters.yaml` — chapters. Implemented as [`97-player-chapters.yaml`](../../mobile/android/maestro/97-player-chapters.yaml) (`video/chaptered.mkv`, muxed with two chapters — "Intro" 0-3s, "Main" 3-6s — see `scripts/fetch-test-media.sh`). **Bug found, root-caused, and fixed** (tracked bug #13).
  - **Original symptom**: `ChaptersScreen` reproducibly showed the real "No Chapters" empty state ("This video does not contain chapter markers.") against `chaptered.mkv`, a file with real embedded MKV chapter atoms.
  - **Root cause (two-part, both server- and client-side)**: (1) the desktop had **no `GET /api/v1/videos/{id}` HTTP route at all** — `router.rs` only registered `/api/v1/videos/search`, never a per-video info route, even though `features/media/service.rs::get_video_info` and a Tauri command of the same name existed (used only by the desktop's own local UI, not exposed over HTTP). Android's `FileApi.getVideoById()` therefore always 404'd. (2) Independently, `PlayerViewModel.loadVideoInfo()` had `if (videoPath.startsWith("/")) { setFallbackVideoInfo(); return@launch }` — since every real desktop-library video (and every downloaded video, which reuses the original library path as its id per `DownloadsNavigation.kt`) is passed as an absolute filesystem path, this guard bypassed the video-info call entirely for essentially all real playback, so even after fixing the server route alone, the app still showed "No Chapters" (confirmed live, screenshotted, before the client fix).
  - **Fix**: added `probe_video_metadata()` to `desktop/tunnelwand-desktop/src-tauri/src/features/media/service.rs`, which shells out to `ffprobe -v quiet -print_format json -show_format -show_streams -show_chapters <path>` (ffmpeg/ffprobe is already a hard dependency for thumbnailing elsewhere in this module, so this matches the existing shell-out pattern instead of adding a Matroska-parsing crate) and parses duration/resolution/codec/subtitle-tracks/chapters out of the JSON. Wired up as `GET /api/v1/videos/:id` in `router.rs` + a new `video_info_handler` in `handlers.rs` (same root-folder path-validation as the existing stream/thumbnail handlers; `:id` is the URL-encoded absolute path, matching the `/api/v1/video/*file_path` and `/api/v1/thumbnail?path=` convention, not a database row id). Response shape matches Android's `VideoInfoResponse`/`ChapterDto` (`title`, `start_time`/`end_time` in ms, `thumbnail_url`) and `SubtitleDto` exactly. On the Android side, `PlayerViewModel.loadVideoInfo()`'s blind `startsWith("/")` bypass was replaced with a check against `downloadsRepository.completedLocalPath(videoPath)` (mirroring `loadStreamUrl()`'s own offline-download check) — so the server is queried for all real (online) playback, and only a genuinely offline completed download skips straight to the fallback.
  - **Verification**: `cargo test --lib features::media` (10/10 passing, including 3 new ffprobe-backed tests covering chapters/no-chapters/nonexistent-file). Live `curl` against the running desktop server confirmed `chaptered.mkv` returns 2 real chapters (`{"title":"Intro","start_time":0,"end_time":3000,...}`, `{"title":"Main","start_time":3000,"end_time":6000,...}`), a no-chapter fixture (`streaming_faststart.mp4`) returns `"chapters":[]` (200 OK, not an error), a nonexistent path returns 404, and a path-traversal attempt (`/etc/passwd`) returns 403. `scripts/api-smoke-test.sh` gained a "Video info" section covering both cases. Live Maestro run of the rewritten `97-player-chapters.yaml` (now asserting the real "Intro"/"00:00"/"Main" content, not the old "No Chapters" acceptance) passes, screenshotted showing the real parsed chapter list. Adjacent flows re-verified clean: `87-player-mp4-basic.yaml` (no-chapter file plays normally) and `05-player-play-pause-seek.yaml`. `21-player-menu-subscreens.yaml` showed the same pre-existing, environment-level controls-auto-hide flakiness already documented in the `71-player-queue.yaml` entry below (reproduced identically; unrelated to this fix — the touched code is only `loadVideoInfo()`, nowhere near the auto-hide/lock timer).
- [x] `71-player-queue.yaml` — queue. Implemented as [`98-player-queue.yaml`](../../mobile/android/maestro/98-player-queue.yaml). **Bug found, root-caused, and fixed.** Original symptom (reproduced in ~5 of 6 attempts, across two different video fixtures): tapping "Playlist queue" in the player's overflow `DropdownMenu` was unreliable — unlike every other item in the same menu, the tap frequently fell through to the video surface underneath and landed on the center Play/Pause button instead, pausing playback without navigating.
  - **Root cause**: `VideoPlayerScreen`'s controls auto-hide `LaunchedEffect` (5s inactivity timer) had no awareness of `PlayerTopBar`'s dropdowns (volume / speed / overflow ⋮). Opening the overflow menu did not reset or pause the timer, so it could fire *while the menu was still open*. When it fired, `controlsVisible` flipped to `false`, driving simultaneous exit-fade of both `PlayerTopBar` (which owns the still-open `DropdownMenu` Popup) and `CenterTransport` — both gated by the identical `controlsVisible && !isLocked && !isPipMode` condition with no coordination. An in-flight tap aimed at "Playlist queue" lost its target mid-transition and landed on the Play/Pause hit-target underneath instead.
  - **Evidence**: confirmed via two live repros with `maestro.log` timestamps — in both, the tap dispatched (at the verified-correct coordinate, inside "Playlist queue"'s own accessibility bounds) 5.099s and 5.313s after the player screen loaded, i.e. squarely on the 5s auto-hide boundary. A `maestro hierarchy` dump of the open menu (`Window #8 Pop-Up Window`, `dumpsys window windows`) confirmed all `DropdownMenuItem` row bounds are uniform (447×126px) and correctly positioned — ruling out a touch-target-size or selector mismatch; the failure was purely a timing race, not a geometry bug.
  - **Fix**: `PlayerTopBar.kt` now hoists an `anyMenuExpanded` signal (`speedExpanded || overflowExpanded || volumeExpanded`, including hoisting `VolumeControl`'s previously-local `expanded` state) and reports it via a new `onAnyMenuExpandedChange` callback. `VideoPlayerScreen.kt` tracks this and adds it as a 4th key + guard condition (`!anyMenuExpanded`) on the auto-hide `LaunchedEffect`, so the countdown cannot fire — and restarts fresh — while any of the top bar's dropdowns are open.
  - **Verification**: 14 total passing runs against the fixed build with zero real failures — 6 consecutive clean runs of the unmodified `98-player-queue.yaml`, 4 consecutive runs of a forced-delay stress variant that deliberately pushes the tap 7s past menu-open (well past the old 5s race window) to directly re-exercise the exact race condition, and 4 more clean runs after a final rebuild. Cross-checked against the original (unfixed) code via `git stash` on just the two changed files to confirm the fix — not incidental timing luck — closes the race. Adjacent overflow-menu flows re-verified clean on the fixed build: `96-player-playback-settings.yaml` and `24-sleep-timer.yaml` (equivalents of the originally-requested `72`/`73` names, which map to `24-sleep-timer.yaml`/`26-equalizer.yaml` in this repo's numbering). `21-player-menu-subscreens.yaml` and `26-equalizer.yaml` showed intermittent failures during this session; both were proven pre-existing/environmental (not caused by this fix) by reproducing them identically against the unmodified pre-fix code via the same `git stash` control.
- [x] `72-player-equalizer.yaml` — equalizer. ✅ satisfied by existing `26-equalizer.yaml` (enable + preset + persistence across relaunch — already covers this end-to-end).
- [x] `73-player-sleep-timer.yaml` — sleep timer. ✅ satisfied by existing `24-sleep-timer.yaml` (preset → start → cancel).
- [x] `74-player-bookmarks.yaml` — bookmarks. ✅ satisfied by existing `35-bookmark-add-delete.yaml` (add, Room-persisted, delete).
- [x] `75-audio-player-mp3.yaml` — MP3 audio route. Implemented as [`99-audio-player-mp3.yaml`](../../mobile/android/maestro/99-audio-player-mp3.yaml) (pinned to `audio/tone.mp3`). Verified passing.
- [x] `76-audio-player-unsupported.yaml` — unsupported audio behavior. Implemented as [`100-audio-player-unsupported.yaml`](../../mobile/android/maestro/100-audio-player-unsupported.yaml) (`audio/playlist.pls`). **Bug found and fixed**: `.pls` was absent from `PLAYABLE_AUDIO_EXTENSIONS`, and `isPlayableAudio` fell back to a `mimeType.startsWith("audio/")` check — the desktop reports an `audio/*` mime type for `.pls` (`audio/x-scpls` via the `mime_guess` crate), so the row was clickable and opened a permanently broken Now Playing screen ("Unknown Artist - Unknown Album", stuck at 0:00/0:00) instead of doing nothing. Fixed by adding a `NON_PLAYABLE_AUDIO_EXTENSIONS` exclusion (`.pls`/`.m3u`/`.m3u8`) checked before the mime-type fallback in `isPlayableAudio` (`core/model/FileEntry.kt`), so playlist files now join the same listed-but-not-playable bucket as other documents. Flow was rewritten to assert the fixed, safe no-op behavior — verified live.

### Android Feature Flows

> Planned IDs below started at `80`, which collided with the Library/Search/
> Player/Audio batch's real files (`79`–`100`). Implemented this batch
> continuing the actual filename sequence from `101` through `123`. All were
> run on an Android 16 (API 36) emulator (`emulator-5556`, AVD `android`)
> paired against the shared dev desktop (`10.0.2.2:5697`); see each flow's
> header comment for exact findings/assumptions. Several surfaced real app
> bugs/dead code — noted inline below and NOT silently worked around.

- [x] `80-favorite-add-from-player.yaml` — add favorite. ✅ satisfied by existing `06-favorites-add-view.yaml`.
- [x] `81-favorite-remove-from-list.yaml` — remove favorite. Implemented as [`101-favorite-remove-from-list.yaml`](../../mobile/android/maestro/101-favorite-remove-from-list.yaml). **Bug found and fixed**. **Original finding**: `FavoritesScreen`'s list items (`VideoListItem` in `HomeScreen.kt`) had no remove control at all (no long-press menu, no swipe) — unlike Recently Played's items (`HistoryListItem`/`RecentlyPlayedItem`) on the same screen, which use `combinedClickable` + a long-press `DropdownMenu` ("Remove from Recently Played"). The only real removal path was the player ⋮ menu toggle (already covered by `15-favorites-toggle.yaml`). **Fix**: `VideoListItem` gained an optional `onRemove: (() -> Unit)? = null` parameter that, when non-null, enables the same `combinedClickable` long-press + dropdown pattern (the shared `RecentItemMenu` composable now takes a `label` parameter, defaulting to "Remove from Recently Played", so the Favorites call site passes "Remove from Favorites" without duplicating the menu). `HomeViewModel` gained `removeFavorite(video: Video)`, mirroring `removeRecentlyPlayed()`'s optimistic-update-then-revert-on-failure shape, calling `VideoRepository.setFavorite(path, false)`. Flow was rewritten to drive the fixed list-level control end-to-end: long-press a favorite row → "Remove from Favorites" menu item appears → tap it → item disappears from the Favorites list. Verified passing live; also re-ran `07-recently-played.yaml` and an ad-hoc long-press-remove check on Recently Played to confirm the shared `RecentItemMenu` pattern wasn't regressed.
- [x] `82-recently-played-open.yaml` — recently played opens at position. ✅ satisfied by existing `88-player-resume-position.yaml`.
- [x] `83-continue-watching-completed.yaml` — completed item behavior. Implemented as [`102-continue-watching-completed.yaml`](../../mobile/android/maestro/102-continue-watching-completed.yaml). **BUG FIXED**: there used to be no "Continue Watching" section anywhere in the UI — `VideoRepository.getContinueWatching()`/`WatchHistoryDao.getContinueWatching()`/`HistoryApi.getContinueWatching()` were fully implemented end-to-end but `HomeViewModel` never called them, only `getWatchHistory()` (used by Recently Played). **Fix**: `HomeViewModel` gained `continueWatching: StateFlow<List<WatchHistoryItem>>` mirroring `recentlyPlayed`'s exact `combine(recentRefreshTrigger.flatMapLatest { videoRepository.getContinueWatching() }, hiddenRecentIds)` shape, and `HomeScreen.kt` gained a new "Continue Watching" section positioned above Recently Played, reusing the existing `RecentlyPlayedRow`/`RecentlyPlayedItem` composables and the same `onNavigateToPlayer(path, position) -> PlayerRoute(path, startPositionMs)` resume wiring as Recently Played; the section renders nothing at all when empty (the underlying query already filters to in-progress-only). Flow rewritten to play a long fixture partway (genuinely in-progress, not completed), confirm it surfaces under the new Continue Watching section, confirm tapping it resumes playback, then separately play the pinned 10s fixture to real completion and confirm it's excluded from Continue Watching (proving the fix's filtering) while still showing in Recently Played. **Second finding, still unfixed (separate, untracked, intentionally out of scope)**: a completed video stays in Recently Played with position≈duration and no distinct "Completed"/"watch again" treatment; reopening it seeks to near the very end, not a restart. Verified passing live.
- [x] `84-clip-maker-open-cancel.yaml` — open/cancel clip maker. Implemented as [`103-clip-maker-open-cancel.yaml`](../../mobile/android/maestro/103-clip-maker-open-cancel.yaml). **Verified finding, since fixed (dead code removed)**: `VideoPlayerScreen`'s own `onCrop: () -> Unit` parameter (which `PlayerNavigation.kt` wired to navigate to the standalone `ClipMakerRoute`/`ClipMakerScreen.kt` — a full "Trim Range" screen with different copy) was never invoked; the real ✂ button in `PlayerTopBar` calls `viewModel.enterClipMode()` (the inline `ClipMakerPanel`) instead. `ClipMakerScreen.kt` was dead code, unreachable from the running app — same class of finding as `96-player-playback-settings.yaml`. **Cleanup**: `ClipMakerScreen.kt`, the `ClipMakerRoute` nav destination, its dedicated `ClipsViewModel`, the dead `onCrop` parameter/plumbing (`PlayerNavigation.kt`, `VideoPlayerScreen.kt`), and the `ClipMakerSliderBoundariesTest` instrumented test that pinned its slider behavior have all been removed; this flow now exercises only the live in-player `ClipMakerPanel`. Verified passing.
- [x] `85-clip-maker-valid-save.yaml` — valid clip save. ✅ satisfied by existing `22-clip-cut-save.yaml`.
- [x] `86-clip-maker-invalid-range.yaml` — invalid clip range. Implemented as [`104-clip-maker-invalid-range.yaml`](../../mobile/android/maestro/104-clip-maker-invalid-range.yaml). **Verified finding**: `PlayerViewModel.saveClip()`'s null/`end<=start`/too-short/too-long validation branches are dead code — every mutation path (`markClipStart`, `markClipEnd`, RangeSlider drag) runs through `clampClipRange()`/`defaultClipEnd()` first, which unconditionally enforces a valid 1s–120s range on every update. There is no interaction that leaves the panel in an invalid state. Flow drives the adversarial inputs and asserts the self-correction instead of a validation error. Verified passing.
- [x] `87-clip-maker-crop-clear.yaml` — crop set/clear. Implemented as [`105-clip-maker-crop-clear.yaml`](../../mobile/android/maestro/105-clip-maker-crop-clear.yaml). `ClipMakerPanel` has no dedicated "clear range" control distinct from Cancel (which exits the whole panel via `exitClipMode()`); flow verifies Cancel + reopen does NOT retain the previous custom range. Verified passing.
- [x] `88-clip-maker-missing-video-ref.yaml` — missing reference error. Implemented as [`106-clip-maker-missing-video-ref.yaml`](../../mobile/android/maestro/106-clip-maker-missing-video-ref.yaml). **Best-effort**: `saveClip()`'s `videoPath.isBlank()` guard is real but unreachable through the shipping app — `PlayerRoute.videoPath` is always populated by every real navigation path (file browser, search, downloads, favorites, recently played), and there's no deep-link/intent-filter into the app beyond the plain MAIN/LAUNCHER activity (confirmed via `AndroidManifest.xml`) to inject a blank one. Documents the gap; asserts the guard never false-fires on any real navigation path instead.
- [x] `89-downloads-empty.yaml` — downloads empty state. Implemented as [`107-downloads-empty.yaml`](../../mobile/android/maestro/107-downloads-empty.yaml). Forces the state via Settings → Storage → "Clear Downloads" first, since other flows in this suite (23, 31, 33, 42, download-location-picker-entry) leave downloads behind. Verified passing.
- [x] `90-downloads-filters.yaml` — downloads filters. ✅ satisfied by existing `16-downloads-filters.yaml`.
- [x] `91-downloads-delete-success.yaml` — delete download. Implemented as [`108-downloads-delete-success.yaml`](../../mobile/android/maestro/108-downloads-delete-success.yaml). **Verified finding**: `23-download-and-delete.yaml`'s cleanup step is best-effort and actually taps the confirm dialog's "Cancel", so it never verified a real delete completing. This flow explicitly confirms "Delete" in the "Delete download?" dialog and asserts the row is actually gone afterward. Verified passing.
- [x] `92-downloads-delete-failure.yaml` — failed delete rollback/error. Implemented as [`109-downloads-delete-failure.yaml`](../../mobile/android/maestro/109-downloads-delete-failure.yaml). **Bug found and fixed** (tracked bug #19). **Original finding**: `OfflineDownloadManager.delete()` had no failure path exposed to the UI at all — the on-disk/SAF delete was wrapped in `runCatching` (swallowed any exception, discarded a `false` return) and `downloadDao.deleteById(id)` ran unconditionally afterward regardless of outcome, so a permission error, I/O error, or locked file left an orphaned file on disk while the Room row (and thus the UI item) vanished with zero feedback — matching the missing-error-UI pattern from `90`/`91` (player). **Fix**: `deleteFile`/`deleteDocumentFile` in `OfflineDownloadManager.kt` now distinguish "already gone" (fine, treated as success) from a genuine failure, returning `Result<Unit>` (`core/common/Result.kt`). `delete(id)` skips `downloadDao.deleteById(id)` on `Result.Error`, keeping the row (and the file) visible/retryable instead of orphaning it. `DownloadsRepository.delete()` now returns `Result<Unit>`, and `DownloadsViewModel` gained an `errorMessage`/`dismissError()` pair (same shape as `ClipsListViewModel`) folded into `uiState`, surfaced by `DownloadsScreen.kt` via a `SnackbarHost` + `LaunchedEffect` mirroring `ClipsListScreen.kt`. Still best-effort/two-phase (Maestro can't run adb mid-flow) — the scripted body covers the deterministic always-succeeds delete; the header documents the manual repro (replace the on-disk artifact with a non-empty directory, which `File.delete()` can never remove) used to verify live that the row stays and a "Couldn't delete the downloaded file" snackbar appears, and that deleting an already-gone artifact still succeeds silently (no false-positive error).
- [x] `100-watch-lobby-empty.yaml` — Watch lobby empty state. Implemented as [`110-watch-lobby-empty.yaml`](../../mobile/android/maestro/110-watch-lobby-empty.yaml). **Assumption**: "Active Sessions Nearby" is reliably absent with no live session (verified); "Linked Devices" is NOT reliably empty in this shared dev environment (every device that's ever paired stays listed permanently). Verified passing for the deterministic part.
- [x] `101-watch-create-session.yaml` — create Watch session. ✅ satisfied by existing `09-watch-together-create.yaml`.
- [x] `102-watch-join-valid-code.yaml` — join valid code. Implemented as [`111-watch-join-valid-code.yaml`](../../mobile/android/maestro/111-watch-join-valid-code.yaml). Single-device: rejoins a session it created (returning to the lobby via the top-bar Back arrow, NOT "Leave Session", so the session stays live server-side) by tapping its own row under "Active Sessions Nearby" — that row's `onClick` calls `joinSession(session.inviteCode)` directly, the same code path a manually-typed code would take, without needing to read/copy the dynamic invite-code text. **Bug found and fixed** (tracked bug #20). **Original finding**: using the destructive "Leave Session" button instead of Back, then tapping the same still-listed row, failed with a real "Session not found or not live" error banner — `leaveSession()` correctly ends the session server-side, but `WatchTogetherViewModel`'s "Active Sessions Nearby" list (`listSessions()`) was only fetched once, from `init {}`, and `hiltViewModel()` for the Lobby route is scoped to a `NavBackStackEntry` that survives navigating to/from the Active screen, so the same ViewModel instance (and its stale list) was reused on nav-back with nothing to trigger a re-fetch. **Fix**: `WatchTogetherLobbyScreen.kt` now calls `viewModel.refreshLobby()` from a `LaunchedEffect(Unit)`, which Navigation-Compose re-runs every time the Lobby composable re-enters composition (including on nav-back after Leave) even though the underlying ViewModel instance is unchanged; `WatchTogetherViewModel.kt`'s `init {}` no longer duplicates that fetch. Added defense in depth in `joinSession()`: if the server ever rejects a join as not-found/not-live/ended, that session is dropped from the in-memory list immediately. See `105-watch-leave-session.yaml` below for the direct stale-list regression coverage. Verified passing live with both the Back-based (still-live-session) path and the fixed Leave-then-return path.
- [x] `103-watch-join-invalid-code.yaml` — invalid code. ✅ satisfied by existing `18-watch-together-join-invalid.yaml`.
- [x] `104-watch-message-send.yaml` — session chat send. Implemented as [`112-watch-message-send.yaml`](../../mobile/android/maestro/112-watch-message-send.yaml). Verified passing (needed a `hideKeyboard` before the cleanup Leave-Session scroll, since the keyboard stays open after Send and covers the button).
- [x] `105-watch-leave-session.yaml` — leave session. Implemented as [`113-watch-leave-session.yaml`](../../mobile/android/maestro/113-watch-leave-session.yaml). **Bug found and fixed** (tracked bug #20, same root cause as `102` above). Now also asserts the core regression: after Leave, the specific session's invite code (captured live via `copyTextFrom` while the session was active) no longer appears anywhere on the lobby screen, proving "Active Sessions Nearby" was actually re-fetched rather than reusing a stale cached list. Verified failing against the pre-fix build (stale row lingered) and passing against the fixed build.
- [x] `105b-watch-session-bar.yaml` — the active room survives leaving the Watch screen. Implemented as [`121-watch-session-bar-persists.yaml`](../../mobile/android/maestro/121-watch-session-bar-persists.yaml) (number reused from the deleted transcode flows). Covers `WatchSessionBar`, the app-wide bar mounted in `TunnelWandNavHost`'s `bottomBar` and driven by `SyncPlaybackClient.activeSession`. A session is a room with people in it, not a screen: the flow creates a room, backs out to the lobby, navigates to the Library, and asserts the bar is still there reading "Waiting for a video" (the room is idle until someone opens a video), that tapping it returns to the room, and that Leave clears it. **Not yet run live** — needs a paired device.
- [x] `106-chat-list-empty.yaml` — chat empty state. Implemented as [`114-chat-list-empty.yaml`](../../mobile/android/maestro/disabled/114-chat-list-empty.yaml). **Assumption**: the chat list is never empty in this shared dev environment (`ChatRepository.listDevices()` lists every device the desktop has ever linked with, permanently). **Verified finding from source** (doesn't need live empty data): unlike Downloads/Notifications/Audit Log, `ChatListScreen.kt` has NO empty-state branch at all — a genuinely empty list would just render a blank screen under "Messages" with no explanatory copy. Verified passing for the reachable/populated part.
- [x] `107-chat-send-success.yaml` — chat send. ✅ satisfied by existing `38-chat-send.yaml`. **Bug found and fixed (tracked bug #25, duplicate #40)** — see the writeup under `109` below; this flow's own final Back step exercises the exact same fix and is verified passing again.
- [x] `108-chat-send-offline.yaml` — chat offline failure. Implemented as [`115-chat-send-offline.yaml`](../../mobile/android/maestro/disabled/115-chat-send-offline.yaml). **Best-effort, two-phase** (adb `cmd connectivity airplane-mode enable`/`disable` between scripted parts — more reliable than `svc wifi disable`, which did NOT cut the emulator's default route to `10.0.2.2`, confirmed via `ping`). **Bug found and fixed (tracked bug #21)**: `ChatViewModel.sendMessage()`'s `Result.Error` branch used to remove the optimistic bubble (`filterNot { it.id == optimistic.id }`) and set `conversationState.errorMessage`, but `ChatConversationScreen.kt` never read/rendered `errorMessage` anywhere (no banner, no snackbar) — a failed send just silently vanished with zero user feedback. Fix: `Message` gained a `status: MessageStatus` field (`SENDING`/`SENT`/`FAILED`, same shape as `DownloadStatus`); `sendMessage()`/a new `retrySendMessage(message)` share a `dispatchSend()` helper that marks the bubble `FAILED` in place instead of removing it, and `ChatConversationScreen.kt`'s `MessageBubble` renders a compact "Failed to send · Tap to retry" caption (red `TwIcons.Error`) under a `FAILED` bubble, tappable to retry. Verified live end-to-end by toggling airplane mode: send while offline → bubble stays with the failed caption; tap retry after re-enabling connectivity → send succeeds and the caption clears. Also ran a `git stash`-based control test: with the fix reverted and a never-before-sent message text (to rule out contamination from a prior run's server-persisted copy), the message vanishes entirely with no failed caption — confirming the new assertions are meaningful.
- [x] `109-chat-long-unicode-message.yaml` — long/unicode message. Implemented as [`116-chat-long-unicode-message.yaml`](../../mobile/android/maestro/disabled/116-chat-long-unicode-message.yaml). **Tool limitation, verified live**: Maestro's `inputText` rejects any non-ASCII text outright ("Unicode character input is not supported... Please use ASCII characters", matching github.com/mobile-dev-inc/maestro/issues/146) — confirmed on Maestro 2.5.1; there's no `pasteText` command in this version to route text through the clipboard instead. The unicode half of this scenario cannot be driven by Maestro at all (not an app bug — the app itself renders unicode fine, e.g. `81-library-long-unicode-names.yaml`'s `ünïcødé_名前.txt`). **BUG FIXED (tracked bug #25, independently duplicated as #40)**: tapping the top-bar "Back" button immediately after a chat Send did not navigate back, on this flow and on the pre-existing `38-chat-send.yaml`. Root cause, confirmed live (not just assumed) via `uiautomator dump` and raw `adb shell input tap` at the real Back-button coordinates (ruling out a Maestro-only artifact): the Send button cleared the input text but never released focus from the message text field or hid the soft keyboard, so the IME stayed logically open after Send. The app's root `Scaffold` (`TunnelWandNavHost`) uses Compose Material3's default `contentWindowInsets` (`WindowInsets.safeDrawing`, which includes the IME inset) to pad its nested `NavHost`; with the keyboard still open, that padding kept reserving the keyboard's height, and `ChatConversationScreen`'s own `TwTopAppBar` — holding the Back button — was measured down to zero size (`uiautomator dump` showed the Back node's bounds collapsed to `[0,0][0,0]`) for as long as the IME stayed up. A Back tap landed on a degenerate zero-size hit target and could not register — not a timing coincidence, a real dead zone. Explains all three symptoms in the original report: tapping Back before ever focusing the input works (keyboard never opened, app bar never collapsed); tapping immediately after Send fails (keyboard still logically focused/open right after the synchronous input-clear); waiting a few seconds "fixes" it only incidentally, if something else in the interim closes the keyboard. Fix: `ChatConversationScreen.kt`'s Send `IconButton` now calls `LocalFocusManager.current.clearFocus()` and `LocalSoftwareKeyboardController.current?.hide()` alongside `viewModel.sendMessage()`, so the keyboard closes synchronously with the send instead of lingering — the outer Scaffold's `safeDrawing` inset immediately returns to its normal size and the Back button is tappable right away. Verified live: a `git stash` control test on `ChatConversationScreen.kt` alone reproduces the failure 100% of the time pre-fix (both via Maestro and raw `adb shell input tap` + `uiautomator dump` confirming `[0,0][0,0]` Back bounds) and passes reliably post-fix (`uiautomator dump` shows normal `[43,179][106,242]` Back bounds immediately after Send). `38-chat-send.yaml` and `116-chat-long-unicode-message.yaml` both now pass their final Back assertion.
- [x] `110-notifications-empty.yaml` — notifications empty state. Implemented as [`117-notifications-empty.yaml`](../../mobile/android/maestro/disabled/117-notifications-empty.yaml). Verified passing (notifications are purely server-driven — `NotificationsRepository.listNotifications()` has no client-generated entries — and empty by default in this environment).
- [x] `111-notifications-mark-all-read.yaml` — mark all read. Implemented as [`118-notifications-mark-all-read.yaml`](../../mobile/android/maestro/disabled/118-notifications-mark-all-read.yaml). **Assumption**: no unread notifications exist in this shared environment to fully exercise the visual unread→read change (notifications are server-driven, outside Android's control to seed). Verifies the reachable/no-crash/no-error part. Verified passing.
- [x] `112-notifications-clear.yaml` — clear notifications. Implemented as [`119-notifications-clear.yaml`](../../mobile/android/maestro/disabled/119-notifications-clear.yaml). **Bug found and fixed (tracked bug #22)**: `NotificationsViewModel.clearAll()` (optimistic clear + rollback-on-error, fully implemented) was dead code — never called from `NotificationsScreen.kt`; the top bar only wired "Mark all read". Fix: `NotificationsScreen.kt` switched its top bar to `TwTopAppBar`'s `actions` overload and added a second icon button (`TwIcons.Delete`, contentDescription "Clear all", `Modifier.testTag("notifications_clear_all")`) calling `viewModel::clearAll`, `enabled = uiState.notifications.isNotEmpty()` — no confirmation dialog, matching `StorageScreen`'s `TwDestructiveButton("Clear Downloads")` precedent (fires immediately, disabled when nothing to clear). The flow now asserts "Clear all" is visible, is disabled while the list is empty (asserted via the testTag — the contentDescription-bearing `Icon` node Maestro's text selector matches always reports `enabled=true`; the real `enabled=false` lives on its clickable `IconButton` ancestor, a known Maestro/Compose-semantics quirk), and that tapping it is a safe no-op (no crash, no error banner). Verified live: a `git stash` control test shows the flow's "Clear all is visible" assertion fails against the pre-fix code and passes post-fix.
- [x] [`124-notifications-load-error.yaml`](../../mobile/android/maestro/disabled/124-notifications-load-error.yaml) — a failed load shows an error with Retry, not the empty state.
- [x] `113-auditlog-list.yaml` — audit row rendering. Implemented as [`120-auditlog-list.yaml`](../../mobile/android/maestro/120-auditlog-list.yaml). **Bug found and fixed (tracked bug #23)**: `AuditLogRoute` was registered in the nav graph (`auditLogGraph(navController)` in `TunnelWandNavHost.kt`) and `AuditLogScreen.kt`/`AuditLogViewModel.kt` were fully implemented (list rendering, severity dots, a working clear-confirm dialog) — but a repo-wide search for `AuditLogRoute` found zero call sites that ever navigated to it, not even a partial wiring like `PlaybackSettingsScreen`'s orphaned callback (bigger than the usual dead-code cases — no button, menu item, or link anywhere referenced it). Fix: added an "Audit Log" row to `SettingsScreen.kt`'s SECURITY section (next to "Desktop recovery approvals"), a new `onNavigateToAuditLog: () -> Unit` parameter, and wired it in `SettingsNavigation.kt` (`onNavigateToAuditLog = { navController.navigate(AuditLogRoute) }`) — the same pattern as every other `onNavigateTo*` row. The flow now navigates Settings → Audit Log, asserts the screen renders (title, list rows or the empty state), presses back, and confirms the return to Settings. **Verified live**: a `git stash` control test shows the flow's `scrollUntilVisible`/`tapOn: "Audit Log"` steps fail to find the row against the pre-fix code and pass post-fix. Note: `AuditLogScreen.kt`'s `TwTopAppBar` has no `showBackButton`/`onBack` wired (only the "Clear audit log" action), so there's no visible "Back" control to tap — the flow uses `back` (system gesture) instead, which Compose Navigation pops by default.
- [x] `114-auditlog-clear.yaml` — removed: phones can no longer clear the audit log (security audit, 2026-12); only the desktop can.
- [~] `115-transcode-empty.yaml` — transcode empty queue. Implemented as `121-transcode-empty.yaml` (since deleted). Clears pre-existing jobs (left behind by `29-transcode-reachable.yaml`, which creates one every run, plus this batch's own test jobs) via a bounded Cancel/Delete loop before asserting the empty state. Verified passing. **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [~] `116-transcode-create-valid.yaml` — create transcode job. ✅ satisfied by existing `29-transcode-reachable.yaml` — **though note its own "happy path" input (`video/sample.mkv`) doesn't actually exist in the test-media corpus, so that flow's "successful create" is really exercising the same missing-file failure path as `117` below, not a truly successful transcode.** **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [~] `117-transcode-create-invalid.yaml` — invalid transcode input. Implemented as `122-transcode-create-invalid.yaml` (since deleted). Uses a real, existing-but-corrupt fixture (`video/corrupt_truncated.mp4`) for a genuinely distinct "invalid" case beyond blank-path/nonexistent-path (already covered by `29`). **Bug fixed (tracked bug #24)**: relative `input_path` values used to be handed to `ffmpeg -i` unresolved — `tokio::process::Command` resolves relative paths against the server process's cwd, not any configured library root — so a genuinely-existing relative path failed with ffmpeg's own "No such file or directory" regardless of whether the file existed. Fixed in `desktop/tunnelwand-desktop/src-tauri/src/features/transcode/service.rs` via `resolve_input_path` (tries each configured `video_folders` root in turn for relative paths, mirroring `search`/`browse`'s multi-root walk) plus the same `is_path_allowed` allowlist check media streaming/browsing already use, closing a path-traversal gap as a side effect. **Verified live**: this flow's fixture now resolves correctly and the job still ends "failed", but for the right reason (ffmpeg genuinely opens the corrupt file and fails during decode) instead of a bogus path-lookup failure — the flow now retries tapping the "Refresh" action until the terminal status shows, since `TranscodeViewModel` doesn't auto-poll and the fixed job takes a beat to fail instead of failing near-instantly. A missing relative path now returns `404 File not found` and a traversal attempt returns `403 Access denied` (see `scripts/api-smoke-test.sh`'s Transcode section for live confirmation). **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [~] `118-transcode-cancel.yaml` — cancel transcode job. Implemented as `123-transcode-cancel.yaml` (since deleted). Verified passing. **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**

### Android Settings, Lifecycle, and Multi-Device

- [~] `130-settings-toggles-persist.yaml` — toggles persist. Implemented. **Verified passing** (relaunch is a real process restart — confirmed via `pidof` PID change). **Bug found**: `SettingsViewModel.setAutoPlay()`/`setHardwareDecoding()`/`setWifiOnly()` only update in-memory state, never `settingsRepository` — all three silently reset to their hardcoded defaults after every relaunch, unlike Push Notifications/Notification Sound which are genuinely DataStore-backed. **RETIRED in the v1 cleanup — the feature it covered was removed (transcode backend deleted in fde2f2b; Settings toggles/pickers were persisted-but-never-read and cut).**
- [x] `131-settings-storage.yaml` — storage screen. Implemented (genuinely new: Back-navigation round trip, which `10-settings-storage.yaml`/`32-storage-clear.yaml` don't cover). **Verified passing.**
- [x] `132-settings-clear-cache.yaml` — clear cache. Implemented (genuinely new: the separate inline "Clear Cache" row on the main Settings list, not the Storage subscreen's button already covered by `32-storage-clear.yaml`). **Verified passing.** **Bug found**: this path (`SettingsViewModel.clearCache()`) gives zero user feedback — no snackbar/toast, unlike the Storage screen's equivalent action.
- [x] `133-settings-recovery-no-requests.yaml` — no recovery requests. Implemented. **Verified passing.**
- [x] `134-settings-recovery-approve.yaml` — approve desktop recovery. Implemented, but **NOT independently live-verified** — creating a real recovery challenge requires driving the desktop Tauri UI's "Forgot PIN?" flow (a plain `#[tauri::command]`, no HTTP shortcut, no DB-persisted state), which is outside this Maestro/Android session's tooling. Written correctly against source; see the flow's header for the two-phase manual procedure.
- [x] `135-settings-about-privacy-feedback.yaml` — about/privacy/feedback. Implemented. **Bug found, since fixed**: `AboutRoute`/`FeedbackRoute` were fully implemented and registered in the nav graph but had ZERO UI entry point anywhere (Settings' "Version" row was a no-op display row; no "Feedback" list item existed at all) — same class of dead-code finding as `120-auditlog-list.yaml`'s `AuditLogRoute` used to be before it was fixed (tracked bug #23). **Fix**: `SettingsScreen.kt` gained dedicated "About" and "Feedback" rows (About after the "Version" row, which stays a plain display; Feedback at the end of the ABOUT section), wired to `navigate(AboutRoute)`/`navigate(FeedbackRoute)` in `SettingsNavigation.kt`. The flow was rewritten to open both real screens instead of asserting their absence. Privacy Policy remains reachable and working. Not re-run in this session (no attached device/emulator) — needs a live pass before being trusted as a regression guard.
- [x] `140-background-foreground-library.yaml` — background from Library. Implemented. **Verified passing**, but the original assumption ("Home + relaunch resumes the same instance") was disproven live and the flow was rewritten around the real behavior — see the finding below.
- [x] `141-background-foreground-player.yaml` — background during playback. Implemented. **Verified passing**, same finding as `140`.
- [x] `142-process-death-relaunch.yaml` — process death/relaunch. Implemented. **Verified passing.**
- [x] `143-rotation-core-screens.yaml` — rotate core screens. Implemented. **Verified passing.** Previously reproduced a real bug: rotating to landscape while inside a Library **subfolder** (not the root) blanked the folder contents; recovered on rotating back to portrait (contradicting `89-player-landscape.yaml`'s older claim that it didn't self-recover — that discrepancy is now resolved, see below). **Bug fixed** (`FileBrowserScreen.kt`): the filter/breadcrumb/sort header rows lived in a plain non-scrolling `Column` stacked above a separately-scrolling file `LazyColumn`. A `Column` gives an unweighted trailing child only whatever height its earlier siblings leave over; in a short landscape viewport — worse inside a subfolder, which adds an extra Filter row not shown at the library root — those header rows could consume nearly all available height, leaving the file `LazyColumn` a sliver too small to render even one row, with `files` never actually empty (no loading/error/empty state fired either). Verified via a live `uiautomator` bounds dump: the reserved list region shrank from ~510px (portrait) to well under one item row's height (landscape) while the file data was fully intact. Fix: folded the header rows into the *same* `LazyColumn` as the file rows (new `FileBrowserContent` composable) so the header scrolls with the content instead of permanently starving the list of space; file rows stay reachable by scrolling even when the header eats most of a short landscape viewport. Re-verified live end-to-end (device `emulator-5556`): `143-rotation-core-screens.yaml` and `89-player-landscape.yaml` both pass; adjacent library flows `02-library-folder-back.yaml`, `80-library-root-populated.yaml`, `20-library-filters-sort-view.yaml`, and `82-library-many-items-scroll.yaml` (heaviest users of the touched filter/sort/scroll code) all still pass. Also flags a separate, non-rotation finding (unfixed, out of scope): the Library breadcrumb leaks the desktop's full host filesystem path instead of anchoring at the scanned folder.
- [x] `144-large-font-core-screens.yaml` — large font core screens. Implemented. **Verified passing** at both default scale and `font_scale 1.3`.
- [x] `145-talkback-label-smoke.yaml` — accessibility labels. Implemented. **Verified passing** (asserts real, non-null contentDescriptions on nav/top-bar/player controls; does not enable the actual TalkBack service — see the flow's header for why).
- [x] `146-slow-network-loading.yaml` — slow network loading/error. Implemented. **Verified passing** under real `adb emu network speed gsm` throttling (~14.4kbps) — the app still reaches the Library without freezing.
- [x] `147-revoked-token-navigation.yaml` — revoked token route. Implemented, but **NOT independently live-verified** — direct DB mutation to simulate a desktop-side revoke was attempted and explicitly blocked by this environment's permission system as an inappropriate mutation of shared application state (immediately reverted; see the batch report). Written correctly against source, and documents a traced-from-source finding: single-device revoke (`remove_paired_device`) doesn't revoke refresh tokens, so it likely does NOT trigger the Connect-Hub navigation this scenario expects — only "Revoke all devices" should.
- [x] `160-two-devices-browse.yaml` — two devices browse. Implemented. **Verified passing** on two real, independently-paired emulators (phone `emulator-5556` + tablet AVD `tw_tablet`/`emulator-5558`), run sequentially (see batch report for a Maestro CLI concurrency limitation found while trying true-simultaneous runs).
- [x] `161-two-devices-play.yaml` — two devices play. Implemented and **verified passing** on both real devices with two different pinned fixture files. Originally written with a list `index:` parameter; **rewrote to a filename parameter** after finding live that `index:` against this ~30-item list genuinely fails ("Element not found") — a `LazyColumn` only composes near-viewport items.
- [x] `162-revoke-one-device.yaml` — revoke one device only. Implemented; the deterministic "surviving device keeps working" half is **verified passing**. The "device A actually gets revoked" half needs the same manual desktop-UI step as `147` (not scripted, not live-verified, for the same DB-mutation-blocked reason).
- [x] `168-watch-two-devices-playback-sync.yaml` — two-device Watch Together **playback sync** (distinct from `163`, which covers session create/join/chat/leave only). Implemented and **fully verified live end-to-end** on two emulators: the creator opens the session's video, the joiner joins a session that is *already playing* and opens the same video, landing at 02:30 against a server position of 153.4s. Caught two regressions that unit tests missed — `join_by_code` and `send_message` were gated on `status == "live"` (so a session became unjoinable and its chat closed once anyone pressed play), and the player adopted a fresh session's `"live"` status as "pause at 0". Both fixed with regression tests.
- [x] `163-watch-two-devices.yaml` — two-device Watch Together. Implemented and **fully verified live end-to-end** on two real devices: phone creates a session and sends a message, tablet joins via the invite code, sees the creator's message, replies, and leaves cleanly.
- [x] `164-chat-two-devices.yaml` — two-device chat. Implemented and **fully verified live end-to-end**: phone sends a uniquely-tagged message, tablet finds and opens the matching conversation by message content (not by row identity — see the flow's header for why row-identity selection isn't reliable in this shared dev DB) and confirms delivery.
- [x] `165-desktop-restart-reconnect.yaml` — desktop restart reconnect. Implemented; the pre-restart reachability half is **verified passing on both devices**. The actual desktop-restart half was deliberately NOT performed live — the shared desktop dev server is a long-running process other flows in this suite depend on staying up, and taking it down was judged not worth the risk without explicit sign-off (same caution as the blocked DB-mutation attempt for `147`/`162`). Written correctly against source; see the flow's header for the manual restart procedure. Post-restart now expects Home with the server shown Offline (a failed health check no longer deactivates it), not the Connect Hub.

Cross-cutting finding from this batch, not scoped to one flow: this Maestro CLI install applies a flow's own `env:` block AFTER `--env` on the command line, so a declared file default silently overwrites a CLI override — the opposite of expected precedence (verified by inspecting the exact `defineVariablesCommand` order in Maestro's `commands-*.json` run log). Every role/parameter-based flow above (`161`, `163`, `164`, `165`) omits its `env:` block for that reason; each file's header explains it.

## Android Instrumented Test Backlog

All items below are implemented as real Kotlin JUnit/Compose UI tests under
`mobile/android/tunnelwand-stream/app/src/androidTest/java/com/tunnelwand/` (real Hilt
DI, no fakes — see the class kdoc in each file for exact selectors, gotchas, and any real
app bugs the test documents). Verified passing twice in a row via
`adb shell am instrument -w com.tunnelwand.test/androidx.test.runner.AndroidJUnitRunner`
on a connected emulator (63/63 tests, including the pre-existing `OnboardingSmokeTest`).

- [x] Onboarding route order. — `OnboardingRouteOrderTest.kt`
- [x] Consent gating. — `ConsentGatingTest.kt`
- [x] Permission screen states. — `PermissionScreenStatesTest.kt`
- [ ] Sign-in validation. — `SignInValidationTest.kt` (`@Ignore`d: accounts disabled)
- [ ] Create-account validation. — `CreateAccountValidationTest.kt` (`@Ignore`d: accounts disabled)
- [ ] Forgot-password state. — `ForgotPasswordStateTest.kt` (`@Ignore`d: accounts disabled)
- [ ] Skip sign-in dialog. — `SkipSignInDialogTest.kt` (`@Ignore`d: accounts disabled)
- [x] Connection Hub empty/saved states. — `ConnectionHubStateTest.kt`
- [x] Connection error retry/different server actions. — `ConnectionErrorActionsTest.kt`
  (originally found two real bugs: the error screen always showed the generic fallback
  message instead of the actual failure reason, and "Try Again"/"Connect to Different
  Server" both bounced back to the same error screen instead of returning to ConnectHub
  (infinite loop) — both traced to a `ConnectionViewModel` scope mismatch between
  `ConnectHubRoute` and `ConnectionErrorRoute` in `ConnectionNavigation.kt`. **Fixed**
  (batch F1): `ConnectHubRoute` now shares the graph-scoped `ConnectionViewModel` with
  `ConnectionErrorRoute`/`ServerManagementRoute`. Verified via this test (3/3 pass) and
  Maestro flows `57-server-error-retry.yaml`/`58-connect-different-server.yaml`, both
  now passing.)
- [x] Bottom navigation selected state. — `BottomNavigationSelectedStateTest.kt`
- ~~Settings toggles through recomposition.~~ Settings has no toggles; the test was deleted.
- [x] Settings subroutes. — `SettingsSubroutesTest.kt` (My Clips, Storage Management,
  Privacy policy row listed, Profile row hidden; `About`/`Feedback` are not covered by this test;
  their Settings rows were added later, see `135-settings-about-privacy-feedback.yaml`.)
- [x] Downloads filter state. — `DownloadsFilterStateTest.kt`
- [x] Notifications empty/read/clear state. — `NotificationsStateTest.kt` (only the
  empty state and the safe no-op of "Mark all read" are covered: there's no local
  seed/mock data source to reach a "read" state or a populated list to clear.
  `NotificationsViewModel.clearAll()`'s missing UI entry point was tracked bug #22 —
  **fixed**, see `112-notifications-clear.yaml` above; not re-covered in this
  instrumented test for the same no-seed-data reason.)
- [x] Chat draft through rotation. — `ChatDraftRotationTest.kt` (The real
  screen is composed directly via `MainActivity.setContent {}` against the real Hilt
  graph rather than reached through app navigation.)
- [x] Clip Maker slider boundaries. — was covered by `ClipMakerSliderBoundariesTest.kt`
  via the same direct-compose approach, since the standalone `ClipMakerRoute` it
  instrumented was likewise unreachable in production. That whole nav destination
  (`ClipMakerScreen.kt`/`ClipMakerRoute`/`ClipsViewModel`) has since been removed as
  dead code (see `84-clip-maker-open-cancel.yaml` above), and the test was deleted
  with it. The equivalent clamping behavior in the live `ClipMakerPanel`/
  `PlayerViewModel.clampClipRange()` is covered by Maestro flows `103`–`106`.
- [x] Player sub-screen navigation. — `PlayerSubScreenNavigationTest.kt` (hosts
  `feature/player`'s own real nav graph directly, since reaching it through the full app
  would need a paired server unrelated to what the test verifies.)
- [x] Large font layout smoke. — `LargeFontLayoutSmokeTest.kt`
- [x] Landscape layout smoke. — `LandscapeLayoutSmokeTest.kt`

## Desktop WebdriverIO Flow Backlog

### Desktop Auth, Shell, Server, Pairing

- [ ] `06-server-settings.spec.js` — server start/stop, port, settings save/reload.
- [ ] `07-pairing-devices.spec.js` — QR/code, regenerate, devices, revoke.
- [ ] `auth-first-launch-create-view` — clean profile auth entry.
- [ ] `auth-switch-login-create` — auth view switching.
- [ ] `auth-login-validation` — login validation.
- [ ] `auth-create-validation` — create validation.
- [ ] `auth-guest-cancel` — guest cancel.
- [ ] `auth-guest-confirm` — guest confirm.
- [ ] `auth-backend-unavailable` — backend unavailable.
- [ ] `profile-guest-state` — guest profile.
- [ ] `profile-account-state` — account profile.
- [ ] `profile-security-link` — security link.
- [ ] `profile-sign-out` — sign out.
- [ ] `nav-all-primary-links` — all nav links.
- [ ] `nav-active-state` — active state.
- [ ] `nav-history-back-forward` — browser history.
- [ ] `nav-route-reload` — route reload.
- [ ] `nav-unknown-route` — unknown route.
- [ ] `nav-collapse-expand` — sidebar collapse.
- [ ] `nav-narrow-window` — narrow window.
- [ ] `nav-keyboard-tab-order` — keyboard focus.
- [ ] `server-start-stop` — start and stop server.
- [ ] `server-rapid-toggle` — rapid toggle.
- [ ] `server-invalid-port` — invalid port.
- [ ] `server-occupied-port` — occupied port.
- [ ] `server-port-change` — changed port.
- [ ] `pair-code-renders` — QR/code.
- [ ] `pair-regenerate-code` — regenerate code.
- [ ] `pair-device-appears-after-api-pair` — API pair updates UI.
- [ ] `pair-remove-one-device` — remove one device.
- [ ] `pair-revoke-all-confirm` — revoke all.

### Desktop Library and Feature Pages

- [ ] `08-library-scan-browser.spec.js` — add folder, scan, browse.
- [ ] `09-search-thumbnails.spec.js` — thumbnails still open; search coverage satisfied by `18-search.spec.js` below.
- [x] `10-favorites-history.spec.js` — satisfied by `16-favorites.spec.js` + `17-history.spec.js` (favorites add/remove/toggle, history list/clear/delete-entry).
- [x] `11-playlists.spec.js` — implemented as [`07-playlists.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/07-playlists.spec.js). Real create/rename/delete + item add/remove flows against new `data-testid`s on `src/routes/playlists/+page.svelte`.
- [x] `12-chat.spec.js` — implemented as [`11-chat.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/11-chat.spec.js).
- [x] `13-fileshare.spec.js` — implemented as [`14-fileshare.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/14-fileshare.spec.js). Tauri IPC only, no HTTP surface.
- [x] `14-clips.spec.js` — implemented as [`08-clips.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/08-clips.spec.js).
- [x] `15-downloads.spec.js` — implemented as [`15-downloads.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/15-downloads.spec.js).
- ~~`16-transcode.spec.js` — transcode.~~ N/A — the desktop Transcode feature was fully removed (`09-transcode.spec.js` was deleted along with it; numbering gap at 09 is intentional).
- [x] `17-watch-together.spec.js` — implemented as [`10-watchtogether.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/10-watchtogether.spec.js).
- [x] `18-audit-notifications.spec.js` — implemented as [`12-notifications.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/12-notifications.spec.js) + [`13-auditlog.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/13-auditlog.spec.js).
- [ ] `19-desktop-password-recovery.spec.js` — recovery/reset guards covered by `06-recovery-reset.spec.js`; PIN set/verify covered by `20-settings.spec.js` below. Dedicated recovery-flow spec still open.
- [ ] `20-responsive-accessibility.spec.js` — responsive/accessibility.
- [ ] `library-empty-state` — empty library.
- [ ] `library-scan-test-media` — scan fixtures.
- [ ] `library-rescan-idempotent` — rescan no duplicates.
- [ ] `browser-root` — browse root.
- [ ] `browser-nested` — nested folder.
- [ ] `browser-many-items` — large list.
- [x] `search-exact` — search validation flows implemented in [`18-search.spec.js`](../../desktop/tunnelwand-desktop/e2e/specs/18-search.spec.js).
- [x] `search-partial` — see `18-search.spec.js`.
- [x] `search-no-results` — see `18-search.spec.js`.
- [ ] `thumbnail-video` — video thumbnail.
- [ ] `thumbnail-image` — image thumbnail.
- [ ] `thumbnail-document` — doc thumbnail.
- [ ] `thumbnail-corrupt` — corrupt fallback.
- [x] `favorites-add` — see `16-favorites.spec.js`.
- [x] `favorites-remove` — see `16-favorites.spec.js`.
- [x] `history-progress` — see `17-history.spec.js`.
- [x] `continue-watching` — see `17-history.spec.js`.
- [x] `playlist-create` — see `07-playlists.spec.js`.
- [x] `playlist-rename` — see `07-playlists.spec.js`.
- [x] `playlist-delete` — see `07-playlists.spec.js`.
- [x] `playlist-add-remove-video` — see `07-playlists.spec.js`.
- [x] `playlist-reorder` — see `07-playlists.spec.js`.
- [x] `chat-send` — see `11-chat.spec.js`.
- [x] `fileshare-share-remove` — see `14-fileshare.spec.js`.
- [x] `clips-create-valid` — see `08-clips.spec.js`.
- [x] `clips-create-crop` — see `08-clips.spec.js`.
- ~~`transcode-create-valid` — valid transcode.~~ N/A — desktop Transcode feature removed.
- [x] `watch-create` — see `10-watchtogether.spec.js`.
- [x] `audit-list-clear` — see `13-auditlog.spec.js`.
- [x] `notifications-list-read-clear` — see `12-notifications.spec.js`.

## Desktop API Script Backlog

- [ ] `auth-negative-e2e.sh` — auth negative matrix.
- [x] `browse-security-e2e.sh` — implemented. Browse endpoint path-traversal and allowlist security coverage.
- [ ] `video-range-e2e.sh` — range seek and headers.
- [x] `library-fixture-e2e.sh` — implemented. Library scan/query against a fixture media set.
- [x] `favorites-history-e2e.sh` — implemented. Favorites/history HTTP API edge cases.
- [ ] `playlist-e2e.sh` — **intentionally not written as an HTTP script**: playlists are Tauri-IPC-command-only (no HTTP surface). Covered instead by `07-playlists.spec.js`.
- [x] `clips-crop-e2e.sh` — implemented. Clip creation (crop/trim) API coverage.
- ~~`transcode-e2e.sh` — transcode jobs.~~ N/A — desktop Transcode feature removed; script deleted.
- [x] `watchtogether-e2e.sh` — implemented. Watch Together session API coverage.
- [x] `chat-e2e.sh` — implemented. Chat API coverage.
- [x] `notifications-audit-e2e.sh` — implemented. Notifications + audit log API coverage.
- [x] `recovery-e2e.sh` — implemented. Mobile-approval + recovery-key password reset API coverage.
- [ ] `fileshare-e2e.sh` — **intentionally not written as an HTTP script**: fileshare is Tauri-IPC-command-only (no HTTP surface). Covered instead by `14-fileshare.spec.js`.
- [x] `system-stats-e2e.sh` — implemented. Health/system stats API coverage.
- [x] `concurrency-e2e.sh` — implemented. Multiple-client / race-condition coverage.
- [ ] `desktop-reset-e2e.sh` — **intentionally not written as an HTTP script**: reset-local-profile is Tauri-IPC-command-only (no HTTP surface). Covered instead by `06-recovery-reset.spec.js`'s reset-profile tests.

## Cross-App Release Journeys

- [ ] Desktop UI creates pairing code → Android pairs → desktop device list updates.
- [ ] Android pairs → API token works → desktop revoke → Android loses access.
- [ ] Desktop library scan → Android browse → Android player → desktop history updates.
- [ ] Android creates favorite → desktop favorites UI updates.
- [ ] Desktop creates Watch session → Android joins by code.
- [ ] Android creates Watch session → desktop UI shows it.
- [ ] API creates clip → desktop clips UI shows it → Android sees it after refresh.
- [ ] Android creates clip → desktop clips UI shows it.
- ~~Desktop creates transcode job → Android transcode queue shows it.~~ N/A — desktop Transcode feature removed; no desktop-side transcode job to create.
- ~~Android creates transcode job → desktop transcode page shows it.~~ N/A — Transcode removed from both apps.
- [ ] Android sends chat → desktop Chat UI shows message.
- [ ] API sends chat → Android conversation shows message.
- [ ] Desktop recovery challenge → Android approves → desktop reset succeeds.
- [ ] Desktop restart while Android is browsing → Android error/retry → reconnect.
- [ ] Desktop restart while Android is playing → player error/recovery.
- [ ] Two Android devices browse at the same time.
- [ ] Two Android devices play different videos.
- [ ] Two Android devices join same Watch Together session.
- [ ] Revoke one Android device while another remains paired.
- [ ] Revoke all devices and verify all protected calls fail.

## Go Backend E2E Backlog

These flows target `web/backend/`. They should run against a real local
database started through `web/backend/docker-compose.yml`.

Items checked below are covered by the Go integration tests in
`web/backend/internal/` (real router over HTTP against Postgres, run with
`TEST_DATABASE_URL`), not by the shell scripts named.

### Backend Startup and Health

- [ ] `backend-health-e2e.sh` — start dependencies, start backend, assert `/health`.
- [ ] `backend-ping-e2e.sh` — assert `/ping` returns `pong`.
- [ ] `backend-db-down-health-e2e.sh` — stop DB, assert `/health` becomes unhealthy.
- [ ] `backend-missing-config-e2e.sh` — start with missing required env/config and assert clear failure.
- [ ] `backend-restart-e2e.sh` — restart backend while keeping DB and assert existing users still work.
- [ ] `backend-cors-preflight-e2e.sh` — OPTIONS request includes expected CORS headers.
- [ ] `backend-timeout-e2e.sh` — slow/unreachable DB path fails with controlled status.
- [x] `backend-log-redaction-e2e.sh` — signup/login failures do not log passwords or tokens.

### Backend Auth

- [x] `backend-signup-success-e2e.sh` — valid signup returns user and token.
- [x] `backend-signup-duplicate-email-e2e.sh` — duplicate email fails.
- [x] `backend-signup-duplicate-username-e2e.sh` — duplicate username behavior.
- [x] `backend-signup-invalid-email-e2e.sh` — invalid email fails.
- [x] `backend-signup-short-password-e2e.sh` — short password fails.
- [ ] `backend-signup-missing-fields-e2e.sh` — missing email/username/password fail.
- [x] `backend-signup-invalid-json-e2e.sh` — invalid JSON fails.
- [ ] `backend-signup-extra-fields-e2e.sh` — unknown fields are ignored or rejected consistently.
- [x] `backend-signup-case-email-e2e.sh` — uppercase/lowercase email normalization behavior.
- [x] `backend-login-success-e2e.sh` — valid credentials return token.
- [x] `backend-login-wrong-password-e2e.sh` — wrong password fails.
- [x] `backend-login-unknown-email-e2e.sh` — unknown email fails.
- [ ] `backend-login-missing-fields-e2e.sh` — missing email/password fail.
- [ ] `backend-login-invalid-json-e2e.sh` — invalid JSON fails.
- [x] `backend-me-valid-token-e2e.sh` — `/api/v1/me` returns current user.
- [x] `backend-me-no-token-e2e.sh` — `/api/v1/me` without token fails.
- [x] `backend-me-malformed-token-e2e.sh` — malformed token fails.
- [x] `backend-me-expired-token-e2e.sh` — expired token fails if fixtures support it.
- [x] `backend-refresh-success-e2e.sh` — refresh endpoint works if configured.
- [x] `backend-refresh-invalid-e2e.sh` — invalid refresh fails.
- [x] `backend-social-provider-invalid-e2e.sh` — providers other than Google fail clearly.
- [x] `backend-oauth-config-e2e.sh` — OAuth config endpoint answers "not supported".
- [x] Google sign-in against a fake Google (`web/backend/internal/app/google_test.go`): token checks, linking, squatted accounts, deletion, outages.
- [x] Connecting Google, reset warnings, account notices and unverified third-party addresses (`web/backend/internal/app/google_connect_test.go`).
- [x] Desktop account flow: cancel at each step, leaving Profile mid sign-in, connect (`desktop/tunnelwand-desktop/tests/account.test.mjs`; the page checked once by hand in headless Chrome with a stubbed server).
- [ ] Google sign-in against real Google, desktop and Android.
- [x] `backend-sessions-e2e.sh` — sessions endpoint returns expected shape or auth failure.
- [x] Logout, session revoke and refresh-token reuse stop access at once.
- [x] Email verification and password reset: single use, expiry, no account enumeration. (Pages checked once by hand in headless Chrome; not automated.)
- [x] Account deletion requires the password and removes every session.
- [x] Rate limits per IP and per email; `X-Forwarded-For` only from trusted proxies.
- [x] Beta waiting list: validation, repeat sign-up, rate limits, body cap, CORS (`web/backend/internal/app/waitlist_test.go`). Website form and its email fallback checked once by hand in headless Chrome.

### Backend Security and Abuse

- [x] `backend-auth-bruteforce-e2e.sh` — repeated failed logins behave acceptably.
- [ ] `backend-sql-injection-e2e.sh` — auth fields with SQL-like strings do not break DB.
- [ ] `backend-xss-payload-e2e.sh` — username/email payloads are escaped/sanitized downstream.
- [x] `backend-large-body-e2e.sh` — oversized auth request body is rejected safely.
- [x] `backend-long-fields-e2e.sh` — very long email/username/password fail or are clamped safely.
- [ ] `backend-unicode-fields-e2e.sh` — unicode usernames/emails behave as designed.
- [ ] `backend-parallel-signup-e2e.sh` — concurrent duplicate signup creates only one account.
- [ ] `backend-parallel-login-e2e.sh` — parallel login does not corrupt sessions.
- [ ] `backend-response-shape-e2e.sh` — auth responses never include password hashes/secrets.

## Marketing Site E2E Backlog

These can be Playwright tests against `web/tunnelwand.com/frontend/` served by a
static server.

- [ ] `marketing-home-desktop.spec.ts` — desktop viewport renders hero/header/CTA.
- [ ] `marketing-home-mobile.spec.ts` — mobile viewport renders without horizontal overflow.
- [ ] `marketing-navigation.spec.ts` — nav links and mobile menu open/close.
- [ ] `marketing-cta-links.spec.ts` — primary/secondary CTA destinations are correct.
- [ ] `marketing-assets.spec.ts` — CSS/JS/images/favicons load successfully.
- [ ] `marketing-no-console-errors.spec.ts` — no console errors on load.
- [ ] `marketing-keyboard.spec.ts` — keyboard tab order reaches interactive elements.
- [ ] `marketing-focus-visible.spec.ts` — focus indicators are visible.
- [ ] `marketing-seo.spec.ts` — title, description, canonical/OpenGraph where expected.
- [ ] `marketing-accessibility.spec.ts` — no release-blocking accessibility violations.
- [ ] `marketing-performance.spec.ts` — page loads within threshold on slow network profile.
- [ ] `marketing-404.spec.ts` — unknown route/path behavior is acceptable.
- [ ] `marketing-js-disabled.spec.ts` — page remains readable with JS disabled if intended.
- [ ] `marketing-reduced-motion.spec.ts` — reduced motion preference does not break content.
- [ ] `marketing-long-text.spec.ts` — long localized/text-expanded content does not overlap.

## Install, Upgrade, and Packaging E2E Backlog

These are release-candidate flows. They should run on clean VMs/devices where
possible.

### Desktop Packages

- [ ] `desktop-appimage-clean-install-e2e` — AppImage executable launches on clean Linux.
- [ ] `desktop-appimage-upgrade-e2e` — newer AppImage opens existing data.
- [ ] `desktop-deb-clean-install-e2e` — DEB installs and app launches.
- [ ] `desktop-deb-upgrade-e2e` — DEB upgrade preserves settings/library.
- [ ] `desktop-deb-uninstall-e2e` — uninstall removes package but not user media.
- [ ] `desktop-rpm-clean-install-e2e` — RPM installs and app launches.
- [ ] `desktop-rpm-upgrade-e2e` — RPM upgrade preserves data.
- [ ] `desktop-rpm-uninstall-e2e` — uninstall behavior is documented and safe.
- [ ] `desktop-ffmpeg-missing-e2e` — missing `ffmpeg` shows actionable clip error. (Transcode dropped: desktop Transcode feature removed.)
- [ ] `desktop-ffmpeg-installed-e2e` — installed `ffmpeg` enables clips. (Transcode dropped: desktop Transcode feature removed.)
- [ ] `desktop-first-run-config-e2e` — config/data dirs are created on first launch.
- [ ] `desktop-readonly-config-e2e` — read-only config/data path fails clearly.
- [ ] `desktop-corrupt-config-e2e` — corrupt settings file recovers safely.
- [ ] `desktop-corrupt-db-e2e` — corrupt local DB fails/rebuilds according to policy.
- [ ] `desktop-multiple-instance-e2e` — second app instance is prevented or safe.
- [ ] `desktop-os-reboot-e2e` — app starts after OS reboot.

### Android APK

- [ ] `android-debug-install-e2e` — debug APK installs and launches.
- [ ] `android-release-install-e2e` — release APK installs and launches.
- [ ] `android-upgrade-preserve-state-e2e` — install over old APK preserves server/onboarding state.
- [ ] `android-upgrade-db-migration-e2e` — Room/DataStore migrations preserve data.
- [ ] `android-downgrade-blocked-e2e` — downgrade behavior is safe or explicitly unsupported.
- [ ] `android-uninstall-data-e2e` — uninstall removes app data.
- [ ] `android-clear-storage-e2e` — clear storage resets onboarding and saved servers.
- [ ] `android-device-reboot-e2e` — saved server state survives device reboot.
- [ ] `android-no-camera-e2e` — emulator/no camera handles QR scanner fallback.
- [ ] `android-permission-deny-e2e` — denied permissions do not block unrelated flows.
- [ ] `android-notification-permission-e2e` — Android 13+ notification permission behavior.
- [ ] `android-battery-saver-e2e` — battery saver does not crash playback/navigation.
- [ ] `android-low-storage-e2e` — low storage clip/download behavior is safe.

## Platform Matrix E2E Backlog

### Desktop OS Matrix

- [ ] Linux AppImage + Android real device.
- [ ] Linux AppImage + Android emulator.
- [ ] Linux DEB + Android real device.
- [ ] Linux RPM + Android real device.
- [ ] Windows desktop package/dev build + Android real device, if in scope.
- [ ] Windows desktop package/dev build + Android emulator, if in scope.
- [ ] macOS desktop package/dev build + Android real device, if in scope.
- [ ] Desktop on wired Ethernet + Android on WiFi.
- [ ] Desktop on WiFi + Android on same WiFi.
- [ ] Desktop on mobile hotspot + Android hotspot client.
- [ ] Desktop behind VPN enabled/disabled.
- [ ] Desktop with firewall blocked/unblocked.
- [ ] Desktop sleep/wake idle.
- [ ] Desktop sleep/wake during playback.
- [ ] Desktop IP changes while Android is paired.
- [ ] Desktop port changes while Android has saved server.

### Android Device Matrix

- [ ] Lowest supported Android API level.
- [ ] Current stable Android version.
- [ ] Small phone.
- [ ] Large phone.
- [ ] Tablet/foldable if supported.
- [ ] Emulator with x86 image.
- [ ] Real ARM device.
- [ ] Device with notch/cutout.
- [ ] Gesture navigation.
- [ ] 3-button navigation.
- [ ] Portrait orientation.
- [ ] Landscape orientation.
- [ ] Large font.
- [ ] Large display size.
- [ ] TalkBack enabled smoke.
- [ ] Dark mode.
- [ ] Light mode if supported.
- [ ] Battery saver.
- [ ] Background restrictions enabled.

## Network and Chaos E2E Backlog

- [ ] `network-server-off-before-pair-e2e` — manual pair while server is off.
- [ ] `network-server-stop-after-pair-e2e` — stop server after Android pairs.
- [ ] `network-server-stop-during-browse-e2e` — stop server while browsing.
- [ ] `network-server-stop-during-playback-e2e` — stop server while playing.
- [ ] `network-server-stop-during-clip-e2e` — stop server during clip save.
- ~~`network-server-stop-during-transcode-e2e` — stop server during transcode create/list.~~ N/A — desktop Transcode feature removed.
- [ ] `network-server-restart-retry-e2e` — restart server and retry succeeds.
- [ ] `network-wifi-off-e2e` — Android WiFi off during browse/playback.
- [ ] `network-wifi-on-retry-e2e` — Android WiFi restored and retry works.
- [ ] `network-airplane-mode-e2e` — airplane mode shows clear offline state.
- [ ] `network-mobile-data-only-e2e` — mobile data cannot reach LAN server unless hotspot/tunnel exists.
- [ ] `network-guest-isolation-e2e` — client isolation fails with clear message.
- [ ] `network-slow-link-e2e` — slow link shows loading, no UI freeze.
- [ ] `network-high-latency-e2e` — high latency keeps retry/cancel possible.
- [ ] `network-packet-loss-e2e` — packet loss during playback recovers or errors cleanly.
- [ ] `network-dns-failure-e2e` — hostname server failure if hostnames are supported.
- [ ] `network-ip-change-e2e` — desktop IP change invalidates old saved server gracefully.
- [ ] `network-port-change-e2e` — desktop port change requires reconnect or updates saved server.
- [ ] `network-concurrent-streams-e2e` — two streams simultaneously.
- [ ] `network-aborted-download-e2e` — client aborts streaming request without server leak.

## Security and Adversarial E2E Backlog

### Desktop HTTP API Security

- [ ] `security-no-auth-all-protected-e2e` — every protected endpoint rejects no token.
- [ ] `security-malformed-token-e2e` — malformed token rejected.
- [ ] `security-revoked-token-e2e` — revoked token rejected.
- [ ] `security-wrong-scheme-e2e` — non-Bearer auth rejected.
- [ ] `security-path-traversal-dotdot-e2e` — `../` rejected.
- [ ] `security-path-traversal-encoded-e2e` — encoded dot-dot rejected.
- [ ] `security-path-traversal-absolute-e2e` — absolute outside-root path rejected.
- [ ] `security-path-traversal-mixed-separator-e2e` — mixed slash/backslash rejected.
- [ ] `security-null-byte-e2e` — encoded null byte rejected.
- [ ] `security-symlink-escape-e2e` — symlink outside library rejected/ignored.
- [ ] `security-x-forwarded-for-e2e` — spoofed IP header does not bypass auth/rate behavior.
- [ ] `security-cors-origin-e2e` — CORS behavior matches policy.
- [ ] `security-invalid-json-e2e` — invalid JSON fails consistently.
- [ ] `security-oversized-json-e2e` — oversized JSON body rejected safely.
- [ ] `security-long-query-e2e` — very long query/path rejected or handled safely.
- [ ] `security-html-in-device-name-e2e` — script/html device name is sanitized in UI.
- [ ] `security-html-in-chat-e2e` — script/html chat message is not executed.
- [ ] `security-secret-redaction-e2e` — errors/logs do not include tokens/secrets.

### Android Security and Privacy

- [ ] `android-token-storage-e2e` — token is not displayed in UI/logs.
- [ ] `android-session-expired-e2e` — expired/revoked session routes safely.
- [ ] `android-screenshot-sensitive-e2e` — sensitive screens screenshot policy if implemented.
- [ ] `android-log-redaction-e2e` — logs do not include tokens/passwords.
- [ ] `android-private-mode-e2e` — no watch-history/progress when implemented.
- [ ] `android-permission-minimal-e2e` — app does not request unrelated dangerous permissions.
- [ ] `android-untrusted-qr-e2e` — QR to untrusted/non-LAN host fails or warns as designed.

## Data Persistence, Migration, and Recovery E2E Backlog

- [ ] `persist-desktop-settings-e2e` — settings survive restart.
- [ ] `persist-desktop-library-e2e` — library DB survives restart.
- [ ] `persist-desktop-paired-devices-e2e` — devices survive restart if expected.
- [ ] `persist-desktop-favorites-e2e` — favorites survive restart.
- [ ] `persist-desktop-history-e2e` — history survives restart.
- [ ] `persist-desktop-playlists-e2e` — playlists survive restart.
- [ ] `persist-desktop-clips-e2e` — clips survive restart.
- [ ] `persist-android-saved-server-e2e` — saved server survives app restart.
- [ ] `persist-android-settings-e2e` — settings survive app restart.
- [ ] `persist-android-search-history-e2e` — search history survives app restart.
- [ ] `persist-android-local-watch-history-e2e` — local history fallback survives offline/restart.
- [ ] `recovery-reset-profile-e2e` — reset profile clears only expected app state.
- [ ] `recovery-reset-app-data-e2e` — reset app data clears local DB/settings/devices.
- [ ] `recovery-media-not-deleted-e2e` — resets never delete original media files.
- [ ] `recovery-corrupt-settings-e2e` — corrupt settings recover/fail clearly.
- [ ] `recovery-corrupt-room-db-e2e` — Android DB migration/corrupt DB behavior.
- [ ] `migration-desktop-old-schema-e2e` — old desktop DB migrates to current schema.
- [ ] `migration-android-old-schema-e2e` — old Android Room DB migrates to current schema.
- [ ] `migration-settings-alias-e2e` — legacy settings fields load correctly.

## Media Corpus E2E Backlog

Run these against `test-media/`. Where Android cannot decode a format, the test
should assert a graceful unsupported/error state instead of a crash.

### Video Containers and Codecs

- [ ] H.264 MP4 browse, thumbnail, stream, Android playback.
- [ ] H.264 MKV browse, thumbnail, stream, Android playback/error.
- [ ] MOV browse, thumbnail, stream, Android playback/error.
- [ ] WebM browse, thumbnail, stream, Android playback/error.
- [ ] AVI browse, thumbnail, stream, Android playback/error.
- [ ] TS browse, thumbnail, stream, Android playback/error.
- [ ] HEVC browse, thumbnail, stream, Android playback/error.
- [ ] AV1 browse, thumbnail, stream, Android playback/error.
- [ ] VP9 browse, thumbnail, stream, Android playback/error.
- [ ] VP8 browse, thumbnail, stream, Android playback/error.
- [ ] MPEG-4/legacy codec browse, thumbnail, stream, playback/error.
- [ ] Portrait video layout.
- [ ] Rotated metadata video layout.
- [ ] 60 fps video playback/seek.
- [ ] 4K video playback/error.
- [ ] HDR/10-bit video playback/error.
- [ ] Video-only file playback/error.
- [ ] Multi-audio-track file behavior.
- [ ] Embedded subtitle file behavior.
- [ ] Sidecar SRT behavior.
- [ ] Sidecar VTT behavior.
- [ ] Sidecar ASS behavior.
- [ ] Chapters behavior.
- [ ] Moov-at-end progressive file behavior.
- [ ] Large seek file range requests.
- [ ] Corrupt/truncated MP4 error.
- [ ] Zero-byte video/file error.

### Audio, Images, Documents, Archives

- [ ] MP3 browse, thumbnail/fallback, Android audio playback.
- [ ] M4A/AAC playback.
- [ ] FLAC playback/error.
- [ ] WAV playback.
- [ ] OGG/Vorbis playback/error.
- [ ] Opus playback/error.
- [ ] Mono audio playback.
- [ ] 5.1 audio playback/downmix/error.
- [ ] Embedded cover art thumbnail.
- [ ] JPG thumbnail.
- [ ] PNG thumbnail.
- [ ] BMP thumbnail/fallback.
- [ ] TIFF thumbnail/fallback.
- [ ] WebP thumbnail.
- [ ] Animated GIF behavior.
- [ ] Animated WebP behavior.
- [ ] SVG thumbnail/fallback.
- [ ] Alpha-transparency image behavior.
- [ ] PDF thumbnail/fallback.
- [ ] Word/docx thumbnail/fallback.
- [ ] ODT/RTF/doc thumbnail/fallback.
- [ ] XLS/XLSX/ODS thumbnail/fallback.
- [ ] PPT/PPTX/ODP thumbnail/fallback.
- [ ] EPUB behavior.
- [ ] TXT/CSV/MD/JSON generic file behavior.
- [ ] ZIP/TAR/7z generic file behavior.
- [ ] No-extension file behavior.
- [ ] Spaces and special characters in names.
- [ ] Unicode filenames.
- [ ] Deep nested folders.
- [ ] Pagination folder.

## Concurrency and Race E2E Backlog

- [ ] Two devices pair at the same time.
- [ ] Same device pairs twice.
- [ ] Two devices browse same folder.
- [ ] Two devices stream same video.
- [ ] Two devices stream different videos.
- [ ] One device revoked while another keeps streaming.
- [ ] Revoke device during browse.
- [ ] Revoke device during playback.
- [ ] Revoke device during Watch Together.
- [ ] Favorite add/remove from two clients.
- [ ] History progress update from two clients.
- [ ] Chat messages sent concurrently preserve order or use documented ordering.
- [ ] Watch Together messages sent concurrently preserve order or use documented ordering.
- [ ] Create two clips concurrently.
- ~~Create clip while transcode is running.~~ N/A — desktop Transcode feature removed.
- ~~Create multiple transcode jobs.~~ N/A — desktop Transcode feature removed.
- ~~Cancel transcode while list refreshes.~~ N/A — desktop Transcode feature removed.
- [ ] Scan library while Android browses.
- [ ] Scan library while Android streams.
- [ ] Remove library folder while Android browses.
- [ ] Reset app data while server is running.
- [ ] Server stop while API requests are in flight.

## Performance, Soak, and Reliability E2E Backlog

- [ ] Desktop cold start threshold.
- [ ] Android cold start threshold.
- [ ] Desktop server start threshold.
- [ ] Pairing response threshold.
- [ ] Library scan threshold for `test-media/`.
- [ ] Browse root response threshold.
- [ ] Search response threshold.
- [ ] Thumbnail first-paint threshold.
- [ ] Android player start threshold.
- [ ] Seek resume threshold.
- [ ] Clip creation threshold.
- ~~Transcode progress appears threshold.~~ N/A — desktop Transcode feature removed.
- [ ] Large library scroll jank threshold.
- [ ] Desktop memory after scan.
- [ ] Desktop memory after repeated streams.
- [ ] Android memory after repeated open/close player.
- [ ] CPU idle usage threshold.
- ~~CPU usage during transcode does not freeze UI.~~ N/A — desktop Transcode feature removed.
- [ ] 30-minute playback soak.
- [ ] 30-minute idle paired session soak.
- [ ] Overnight desktop server idle soak if practical.
- [ ] Repeated P0 flow 5 times.
- [ ] Repeated pairing/revoke 20 times.
- [ ] Repeated scan/rescan 5 times.
- [ ] Repeated Android rotation during playback.
- [ ] Repeated background/foreground during playback.
- [ ] Logs do not grow without bound.
- [ ] Temp files cleaned after failed clip. (Transcode dropped: desktop Transcode feature removed.)

## Observability, Crash, and Debuggability E2E Backlog

- [ ] Android crash produces useful `logcat` context.
- [ ] Desktop server error produces useful log.
- [ ] `ffmpeg` failure captures command/status/error safely.
- [ ] Backend auth failure logs request ID or useful context without secrets.
- [ ] API errors include stable error shape.
- [ ] UI errors include actionable copy.
- [ ] Maestro failure artifacts are documented and retained.
- [ ] WebdriverIO failure screenshots/logs are retained.
- [ ] Shell API script failures print status and response body.
- [ ] Test reports are stored in CI artifacts.
- [ ] Version/build hash is visible in logs or About page.
- [ ] Device/server host/port are printed by E2E scripts.
- [ ] Pairing-code expiration failures are easy to distinguish from network failures.

## CI and Release Gate Backlog

### Pull Request Gate

- [ ] Rust unit tests.
- [ ] Desktop frontend build.
- [ ] Desktop WebdriverIO smoke specs.
- [ ] Go backend tests.
- [ ] Android unit tests.
- [ ] Android lint/build.
- [ ] Android component Maestro smokes on emulator if CI supports it.
- [ ] Static marketing site link/asset smoke.
- [ ] Docs link check for v1 docs.

### Nightly Gate

- [ ] Full desktop WebdriverIO suite.
- [ ] API smoke test against dev desktop server.
- [ ] Happy-path API journey.
- [ ] Android canonical Maestro flows.
- [ ] Android expanded Maestro smoke subset.
- [ ] Media corpus fixture generation.
- [ ] Library scan of fixture corpus.
- [ ] Security API negative scripts.
- [ ] Concurrency API script subset.
- [ ] Slow-network Android flow if supported.

### Release Candidate Gate

- [ ] Full manual P0 flow on target desktop OS.
- [ ] Full manual P0 flow on at least one real Android device.
- [ ] AppImage install/upgrade pass.
- [ ] DEB install/upgrade pass if in scope.
- [ ] RPM install/upgrade pass if in scope.
- [ ] Windows install/pass if in scope.
- [ ] macOS install/pass if in scope.
- [ ] Android release APK install/upgrade pass.
- [ ] Web/backend auth smoke.
- [ ] Marketing site smoke.
- [ ] Accessibility smoke.
- [ ] Performance thresholds recorded.
- [ ] Known out-of-scope items reviewed and not blocking.

## E2E Scenario Prioritization

When choosing what to automate next, prioritize in this order:

- [ ] P0: flows that prove pairing, browse, playback, history, favorites, clip, and revoke.
- [ ] P0: flows that protect known regressions.
- [ ] P0: flows that catch data-loss/security issues.
- [ ] P1: feature screens with server state: Watch Together, Chat, Notifications, Audit, Downloads. (Transcode has been removed from both apps.)
- [ ] P1: offline/reconnect and token expiry.
- [ ] P1: install/upgrade and persistence.
- [ ] P2: broad media-format matrix.
- [ ] P2: accessibility/large-font/rotation.
- [ ] P2: performance and soak.
- [ ] P3: optional/deferred scope and platform-specific polish.
