# Android E2E Testing

End-to-end tests for the **Android** client (`mobile/android/tunnelwand-stream/`).
For the desktop app + HTTP API see [`e2e-desktop.md`](e2e-desktop.md). For the
broad manual release checklist see [`manual-testing.md`](manual-testing.md).

There are two complementary mechanisms:

| Mechanism | Tooling | Lives in | Runs on |
|---|---|---|---|
| **Instrumented test** | Compose UI Test + JUnit (`androidTest`) | `app/src/androidTest/` | Gradle, on an emulator/device |
| **Maestro UI flows** | [Maestro](https://maestro.mobile.dev/) YAML | `maestro/` + `.maestro/` + `.maestro-optional/` | `maestro test`, on an emulator/device |

Both drive a **real emulator or connected device** — there's no headless
shortcut. Selectors prefer **visible text** over Compose `testTag`s, because the
v1.0 codebase doesn't widely use test tags yet.

> **Switched-off features.** Flows for them live in `maestro/disabled/` (a
> whole-folder run skips it) and move back when the feature does:
> - Chat and Notifications (`FeatureFlags.CHAT_ENABLED` / `NOTIFICATIONS_ENABLED`
>   = `false`): Maestro `28`, `37`, `38`, `114`–`119`, `124`, `164`;
>   `NotificationsStateTest` is `@Ignore`d.
> - Accounts (`ACCOUNTS_ENABLED = false`): Maestro `71`–`75`, `77`, `78`, the
>   `.maestro/disabled/` account smokes, and four `@Ignore`d test classes.
>
> "Verified passing" notes below are history. The instrumented tests were
> compiled but not run after their latest update.

## Last run: 2027-01-01

Phone emulator, debug build of the redesigned UI (Home, Saved and Settings tabs),
a separate debug desktop server with generated test media.

Of the flows in `maestro/`, these 45 ran on the redesigned UI and passed, some
after the flow was fixed: `01`-`11`, `14`-`16`, `18`-`20`, `22`, `23`, `31`-`33`,
`39`, `40`, `42`, `55`, `59`, `60`, `63`, `64`, `84`-`86`, `103`, `107`-`109`, `111`-`113`,
`121`, `131`, `132`, `135`, `143`, `144`. The other flows were not run on this
UI, and `.maestro/` component smokes were not rerun on it.

Pairing a second server (Settings > Your computers > Add server) was checked by
hand: the Connect Hub stays open and both servers are listed afterwards.

All 13 API scripts have passed. `happy-path-e2e.sh` skipped its play and clip
steps.

---

## Prerequisites

- An Android emulator running, or a device connected (`adb devices` shows it).
- The app built/installed:
  ```bash
  cd mobile/android/tunnelwand-stream
  ./gradlew installDebug
  ```
- For Maestro: install once —
  ```bash
  curl -Ls "https://get.maestro.mobile.dev" | bash   # adds ~/.maestro/bin to PATH
  ```
- For the **full happy path** (`01-…`): a running desktop server + a fresh 6-digit
  pairing code, and a populated library (see [Test media](#test-media)).

### Installing the app

The normal path is:

```bash
cd mobile/android/tunnelwand-stream
./gradlew installDebug
# or, against a built APK:
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

If `adb devices` shows the device as **`unauthorized`**, unlock the phone and
accept the **"Allow USB debugging?"** prompt (tick "Always allow from this
computer"), then re-run.

#### OPPO / OnePlus / realme (ColorOS) — streamed install fails

On ColorOS devices, both `./gradlew installDebug` and `adb install` fail with a
truncated error and the install never completes:

```
adb: failed to install …app-debug.apk: Performing Streamed Install
# or, with --no-streaming:
adb: error: failed to read copy response
```

ColorOS blocks adb's *streamed* install path behind an on-device "Install via
USB" permission that it won't reliably grant over USB. The reliable workaround is
to push the APK and install it with the package manager directly:

```bash
adb -s <serial> push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/tw.apk
adb -s <serial> shell pm install -r -t /data/local/tmp/tw.apk   # prints "Success"
adb -s <serial> shell rm /data/local/tmp/tw.apk                 # cleanup
```

(`-t` allows the test/debug APK; `-r` reinstalls keeping data.) Find `<serial>`
with `adb devices`. Verify with
`adb shell pm list packages | grep tunnelwand`.

---

## 1. Instrumented test (`androidTest`)

`app/src/androidTest/java/com/tunnelwand/` — **19 Compose-UI instrumented classes,
59 test methods**, real Hilt DI throughout (no fakes; there's no custom `HiltTestRunner`
in this module, plain `androidx.test.runner.AndroidJUnitRunner`). Covers onboarding
route order/consent/permissions, auth validation (sign-in/create-account/forgot-password/
skip — the four auth classes are `@Ignore`d while accounts are disabled), Connect Hub + connection error states, bottom-nav selection, Settings (toggles +
subroutes), Downloads filters, Notifications, Chat draft retention, Player sub-screen
navigation, and large-font/landscape layout smokes. See
each class's kdoc for exact selectors and any real app bugs the test documents. Note:
`ConnectionErrorActionsTest` originally documented a `ConnectionViewModel` scope
mismatch between `ConnectHubRoute` and `ConnectionErrorRoute` that made the
connection-error screen always show a generic message and made its "Try Again"/
"Connect to Different Server" buttons non-functional (infinite bounce back to the
error screen) — this was fixed (`ConnectHubRoute` now shares the graph-scoped
`ConnectionViewModel` with the other connection routes) and the test now asserts the
correct behavior.

Two test-support additions live in `main` (not `androidTest`), disclosed here since
they're non-test-code changes made to support this suite:
- `app/src/main/java/com/tunnelwand/testsupport/ServerDaoEntryPoint.kt` — a narrow
  `@EntryPoint` interface exposing the real `ServerDao` singleton to instrumented tests.
  `@EntryPoint`s are only woven into the Dagger component of the build variant they're
  compiled against, so one declared in `androidTest` can't reach the real app's
  `SingletonComponent` — it has to live in `main`. Zero effect on runtime app behavior;
  only ever used via `EntryPointAccessors` from `app/src/androidTest`.
- `androidx.test.uiautomator` was added as an `androidTestImplementation` dependency
  (`gradle/libs.versions.toml` + `app/build.gradle.kts`) to drive device orientation and
  system font scale from the large-font/landscape smoke tests.

Screens with no real UI entry point today (`ChatConversationRoute`) are tested by
composing the real screen directly via `MainActivity.setContent {}` against the
already-running Hilt graph, rather than navigating to them through the app. (The
standalone `ClipMakerRoute`/`ClipMakerScreen.kt` nav destination — the player's crop
button always opened the in-player `ClipMakerPanel` overlay instead — was the same
class of finding but has since been removed as dead code; see
`docs/testing/e2e-flow-catalog.md`.)

### Run it

```bash
cd mobile/android/tunnelwand-stream
./gradlew connectedAndroidTest          # all instrumented tests on the connected device
# results: app/build/reports/androidTests/connected/index.html
```

---

## 2. Maestro UI flows

Maestro scripts drive the installed app through real user journeys, asserting
along the way. They're split into three groups by purpose.

### a. Canonical end-to-end flows — `mobile/android/maestro/`

The flows are numbered sequentially for easy reference, with their own
[`README`](../../mobile/android/maestro/README.md): `00`/`01` smokes, `02`/`03`
regressions for reported bugs, `04`–`11` core connected-state journeys.

**Library tab:** the Library tab's default landing view is now the
desktop's indexed media library (flat list, thumbnails/duration/resume
progress via `GET /api/v1/videos`), not raw folder browsing — flows below
that navigate `test-media` tap a "Browse folders" top-bar action first. See
the Maestro README's "Library tab: indexed view is now the default" note for
the full mechanics (mode persistence across tab switches vs. relaunches, and
non-media files hidden behind "Show all files").

| File | Server? | Pairing code? | What it does |
|---|---|---|---|
| `00-onboarding-smoke.yaml` | no | no | App cold-starts and lands on a recognisable entry screen. Cheapest sanity check. |
| `01-pair-browse-play-clip.yaml` | yes | yes | Full happy path: onboarding → pair → library → open video → make a clip → assert "Saved". |
| `02-library-folder-back.yaml` | yes | yes | Regression: system Back inside a folder returns to the library root. |
| `03-library-image-not-player.yaml` | yes | yes | Regression: tapping an image does not open the video player. |
| `04-library-search-open.yaml` | yes | yes | Search the library and open the first video result. |
| `05-player-play-pause-seek.yaml` | yes | yes | Player transport: play / pause / seek. |
| `06-favorites-add-view.yaml` | yes | yes | Favorite from the player ⋮ menu, then open the Favorites screen. |
| `07-recently-played.yaml` | yes | yes | Played video appears under Home → Recently Played. |
| `08-downloads-screen.yaml` | yes | yes | Downloads opens from the Home shortcut (empty state passes). |
| `09-watch-together-create.yaml` | yes | yes | Watch tab → create a Watch Together session. |
| `10-settings-storage.yaml` | yes | yes | Settings tab → Storage Management → Storage screen. |
| `11-home-shortcuts.yaml` | yes | yes | Home shortcuts (Library/Downloads) + Recently Played/Favorites sections. |
| `12-video-codecs.yaml` | yes | yes | Codec/container coverage — AV1/H.264/HEVC/VP9/MKV each mount the player. |
| `13-file-type-edge-cases.yaml` | yes | yes | Corrupt video graceful; PDF/archive/zero-byte/unicode-named files are handed to another app. |
| `14-search-edge.yaml` | yes | yes | Search no-results + clear + recent searches. |
| `15-favorites-toggle.yaml` | yes | yes | Favorite toggles both ways (add/remove) from the player menu. |
| `16-downloads-filters.yaml` | yes | yes | Downloads filter chips + empty state. |
| `18-watch-together-join-invalid.yaml` | yes | yes | Invalid Watch Together session-code join is handled. |
| `19-nav-tabs.yaml` | yes | yes | Bottom-nav switching across Home/Library/Watch/Settings. |
| `20-library-filters-sort-view.yaml` | yes | yes | Library filter chips + sort dropdown (one row) + filter persistence across navigation + list/grid toggle. |
| `21-player-menu-subscreens.yaml` | yes | yes | Player ⋮ menu sub-screens (Subtitles/Chapters/Equalizer/…). |
| `22-clip-cut-save.yaml` | yes | yes | Inline Clip Maker → cut → Save. |
| `23-download-and-delete.yaml` | yes | yes | On-device offline download from library → Downloads → delete (Tier 2.1). |
| `24-sleep-timer.yaml` | yes | yes | Player sleep-timer subscreen. |
| `25-playback-speed.yaml` | yes | yes | Player playback-speed change. |
| `26-equalizer.yaml` | yes | yes | EQ enable + preset applied to audio session, persists across relaunch (Tier 2.4). |
| `27-aspect-ratio.yaml` | yes | yes | Player aspect-ratio cycling. |
| `28-chat-reachable.yaml` | yes | yes | Home → Messages → Chat list → Back. Fails while Chat is hidden. |
| `31-download-duplicate.yaml` | yes | yes | Unhappy: duplicate download de-duplicated ("already…" snackbar) (Tier 2.1). |
| `32-storage-clear.yaml` | yes | yes | Storage real-usage breakdown + Clear Cache (Tier 1.8). |
| `33-download-play-offline.yaml` | yes | yes | Download → wait Completed → Play offline from the local file (Tier 2.1). |
| `34-audio-play.yaml` | yes | yes | Audio file → Now Playing (real ExoPlayer playback) (Tier 2.2). |
| `35-bookmark-add-delete.yaml` | yes | yes | Add a bookmark (Room-persisted) at the current position, then delete (Tier 2.3). |
| `36-share-file.yaml` | yes | yes | File ⋮ → Share → system chooser with the shared-folder path; cancel returns (Tier 3.1). |
| `41-player-controls-auto-hide.yaml` | yes | yes | **Regression**: player overlay controls auto-hide ~5s into playback when untouched. |
| `42-player-download.yaml` | yes | yes | Player ⋮ → Download enqueues the offline download; menu reflects Downloading…/Downloaded. |
| `43-audio-background-playback.yaml` | yes | yes | **Regression**: audio survives Home → return (foreground MediaSessionService); media notification verified via adb. |

The Connect Hub's connection-error paths have no backend-free smoke: a clean
install goes through onboarding, which never reaches the Hub. `49`–`58` in
`mobile/android/maestro/` cover them with a previously paired device.

The **Download Location** SAF picker opens external system UI, so its flow lives
in `tunnelwand-stream/.maestro-optional/download-location-picker-entry.yaml`
(needs pairing): tap the row → system folder picker → cancel back to Settings.

The two reported PiP regressions can't be asserted by Maestro (PiP is a system
overlay) — see the **adb-assisted** recipes in
[`e2e-flow-catalog.md`](e2e-flow-catalog.md#reported-regression-cases).

> **ColorOS / WiFi-adb caveat.** On first run Maestro auto-installs its on-device
> driver (`dev.mobile.maestro`) via a *streamed* install — which ColorOS
> (OPPO/OnePlus/realme) blocks the same way it blocks app installs (you'll see
> `io.grpc.StatusRuntimeException: UNAVAILABLE` / `tcp:7001 closed` and the
> driver package missing from `pm list packages`). Run Maestro against an
> **emulator**, or a ColorOS device connected over **USB with "Install via USB"
> enabled** in Developer Options, so the driver installs. See the
> [Installing the app](#installing-the-app) ColorOS note for the same root cause.

```bash
# Cheapest smoke (no backend, no pairing):
maestro test mobile/android/maestro/00-onboarding-smoke.yaml

# Full happy path — generate a pairing code in the desktop Pair screen first:
maestro test \
  --env PAIRING_CODE=123456 \
  --env RECENT_SERVER=192.168.0.192:3030 \
  mobile/android/maestro/01-pair-browse-play-clip.yaml
```

`01-…` uses `runFlow … when: visible:` as soft conditionals so the same script
works whether the app starts on Onboarding or the Connect Hub. `RECENT_SERVER`
must point at your actual desktop host:port (the desktop default port is
**`3030`** — see [`e2e-desktop.md`](e2e-desktop.md#ports--read-this)).

#### Running across devices (device matrix)

Flows select by `nav_*` `testTag`s (exposed via `testTagsAsResourceId` in
`MainActivity`) and visible text — **no screen coordinates** — so they pass
regardless of resolution. Verified on a **1080×2400 phone** AVD and a
**2560×1600 tablet** AVD. To run a matrix, create AVDs of different sizes/API
levels and pass `--device`:

```bash
# create a tablet AVD from an installed system image (no download if present)
avdmanager create avd -n tw_tablet -d medium_tablet \
  -k "system-images;android-36;google_apis_playstore;x86_64"

emulator -avd tw_tablet -no-window -gpu swiftshader_indirect -port 5556 &
maestro --device emulator-5556 test mobile/android/maestro/00-onboarding-smoke.yaml
```

Notes:
- **Per-device pairing**: each device pairs separately, so server-backed flows
  (`01`–`13`) need a fresh pairing code per device. The no-backend flows (`00` +
  the `.maestro/` component smokes) run on any device with no pairing.
- **Autonomous pairing** (no human reading the Pair screen): a debug build
  exposes a loopback-only `GET /api/v1/auth/pair-code` that mints a code and
  returns the certificate fingerprint, so `scripts/maestro-pair.sh <serial>
  [device-server]` pairs a device end-to-end by running `166` (clears the
  app's data first):
  ```bash
  scripts/maestro-pair.sh emulator-5554                  # emulator → host (10.0.2.2:5697)
  scripts/maestro-pair.sh emulator-5556 10.0.2.2:5697    # a second AVD
  # then run the server-backed suite (already paired, no code):
  for f in 02 03 04 05 06 07 08 09 10 11 12 13; do
    maestro --device emulator-5554 test mobile/android/maestro/$f-*.yaml
  done
  ```
  Verified on a 1080×2400 phone AVD and a 2560×1600 tablet AVD — full `02`–`13`
  pass on both. See [`e2e-desktop.md`](e2e-desktop.md#dev-only-pair-code-endpoint)
  for the endpoint's guards.
- **Other API levels** need their system image downloaded first
  (`sdkmanager "system-images;android-33;google_apis;x86_64"`).
- **ColorOS phones** can't run Maestro over WiFi-adb (driver-install block above);
  use emulators or USB + "Install via USB".

### b. Component smokes — `tunnelwand-stream/.maestro/`

Fast, backend-free screen checks (each `clearState: true`, asserts visible copy).
Good for catching onboarding UI regressions without an emulator round-trip
through pairing:

`onboarding-smoke` · `qr-scanner-entry-smoke`

```bash
maestro test mobile/android/tunnelwand-stream/.maestro/qr-scanner-entry-smoke.yaml
# or run the whole folder:
maestro test mobile/android/tunnelwand-stream/.maestro/
```

> **Accounts disabled** (`ACCOUNTS_ENABLED = false`): sign-in is unreachable.
> The account flows (Maestro `71`–`78` and the account smokes below)
> carry `DISABLED` headers, and `SignInValidationTest`,
> `CreateAccountValidationTest`, `ForgotPasswordStateTest` and
> `SkipSignInDialogTest` are `@Ignore`d, so mentions of them as replacement
> coverage do not currently apply.
>
> **Onboarding restructure**: the account smokes moved to
> `.maestro/disabled/`, and `connect-smoke` and the `manual-connect-*` smokes
> were deleted — they reached their screens through a "Sign in" button that is
> gone, and there is no other backend-free way there.
> `qr-scanner-entry-smoke` still works — it was rerouted through onboarding's
> own QR scanner, which renders the same `QRScannerScreen` composable the
> Connect Hub's re-scan route does. See `mobile/android/maestro/README.md`'s
> "backend-free coverage was removed" note for the full explanation and
> where the equivalent `androidTest` coverage moved to.

### c. Optional flows — `tunnelwand-stream/.maestro-optional/`

`download-location-picker-entry` — exercises the SAF folder picker for the
Download Location setting. Kept separate because it opens a real system
picker and isn't deterministic in CI.

> Social sign-in was removed, and with it `76-social-placeholders`,
> `social-placeholders-smoke`, `google-sign-in-entry` and `google-sign-up-entry`.
> Google sign-in has since returned without a flow: it is unreachable while
> accounts are disabled.

### Debugging a failed flow

Maestro saves a screenshot of the failing step to `~/.maestro/tests/<run-id>/`,
showing exactly which selector didn't match.

---

## Test media

The `01-pair-browse-play-clip` flow needs the desktop library to contain a
video. The fixtures aren't committed (~150 MB, gitignored) — regenerate per
machine and point the desktop at them:

```bash
./scripts/fetch-test-media.sh
```

Then add `…/tunnelwand/test-media` as a library folder on the desktop and scan.
See [`scripts/README-test-media.md`](../../scripts/README-test-media.md).

---

## What Android E2E does NOT cover yet

- **Instrumented suite covers onboarding, auth, connection, bottom nav, Settings
  (see the stale note at the top for the toggle test; Storage, Privacy row, hidden
  Profile row and My Clips subroutes), Downloads, Notifications (empty state only), Chat draft,
  Player sub-screen navigation, and large-font/landscape smokes of
  the Welcome screen** (see [§1](#1-instrumented-test-androidtest) for the full class
  list). Still missing: the My Clips screen's own internal state (only
  its entry point from Settings is covered), About and Feedback, Audit Log's own instrumented round-trip
  (its UI entry point was fixed — tracked bug #23 — but `AuditLogScreen.kt` has no
  visible "Back" control for `SettingsSubroutesTest.kt`'s pattern to reuse; covered by
  Maestro's `120-auditlog-list.yaml` instead, which uses the system back gesture),
  Notifications "read"/"clear" states (the "Clear all" control itself was fixed
  and is wired up — see `NotificationsStateTest.kt`'s kdoc — but this instrumented
  test still can't seed a populated list without a real backend, so it isn't
  exercised here), Watch Together, and large-font/landscape smokes for any screen
  besides Welcome.
- **Maestro covers cold-start + the pair→clip happy path**, plus the
  surviving backend-free onboarding component smokes (auth-graph and
  Connect-Hub component smokes were removed by the onboarding restructure —
  see §b above), and — as of the `65`–`167` batches — Chat send (`38`,
  `115`–`116`), Notifications including mark-all-read/clear (`37`, `117`–`119`,
  `124`), Watch Together (`09`, `18`, `110`–`113`, `163`), and Settings (`10`,
  `32`, `131`–`135`). See `mobile/android/maestro/README.md` and
  [`e2e-flow-catalog.md`](e2e-flow-catalog.md) for the full numbered list.
- **No decoded-frame assertion** — the happy path waits for the player to mount,
  not for decoded frames.

## Missing Android E2E Scenario Backlog

This is the automation backlog for Android E2E. It is intentionally broader
than the scripts that exist today; use it to add Maestro YAMLs and
`androidTest` classes until the Android app has route, state, error, and
happy-path coverage.

### P0 Maestro Flows

The first backlog of P0 flows (`02-manual-pairing-success` to
`18-large-library-scroll`, planned names) has been written under the numbered
files in `mobile/android/maestro/`; see the catalog below. Transcode coverage was
dropped with the feature. Maestro cannot scan a QR code by itself, so the QR
error cases (`47`, `48`) keep a manual step.

### Expanded Maestro Flow Catalog

These flows are intentionally granular. Keep each YAML focused so a failure says
which workflow broke.

#### Onboarding and Auth Component Flows

> **Implemented** (see `mobile/android/maestro/README.md` and
> `docs/testing/e2e-flow-catalog.md`). The "Proposed file" column below is this
> section's original planned name under `.maestro/`; per the task that
> implemented them, all 14 were placed in `mobile/android/maestro/` instead
> (continuing the batch-1 renumbering convention) and are renumbered `65`–`78`
> because `00`–`64` were already claimed by earlier flows in this repo's
> strictly-sequential numbering. All 14 were run and verified passing on an
> Android 16 (API 36) emulator.

> **Onboarding restructure update**: `WelcomeScreen` no longer has a "Sign
> in" CTA, `SkipWarningScreen`/the feature-slides pager/the standalone
> Install Desktop screen are no longer in the app flow, and a successful pairing lands on
> `HomeRoute` instead of a terminal "All Set" screen (see
> `docs/reference/android.md`'s Onboarding/Auth notes). `65`/`66`/`69` were updated
> in place; every other row below was **removed** — reaching the Auth graph
> or Connect Hub backend-free (no live server, no prior pairing) is no
> longer possible via the UI at all now that Sign In only lives behind
> Settings → Profile. See `mobile/android/maestro/README.md`'s "backend-free
> coverage was removed" note for the full explanation and the equivalent
> `androidTest` coverage that replaced it (`SignInValidationTest`,
> `CreateAccountValidationTest`, `ForgotPasswordStateTest`,
> `ConnectionHubStateTest`, `ConnectionErrorActionsTest` — using
> `FakePairedServerRule`/`OnboardingCompletedRule`, Hilt test entry points
> Maestro has no equivalent of).

| Proposed file | Actual file | Scenario |
|---|---|---|
| `.maestro/01-welcome-entry.yaml` | [`65-welcome-entry.yaml`](../../mobile/android/maestro/65-welcome-entry.yaml) | Launch clean app and assert Welcome, Get Started, and NO Sign in (onboarding no longer offers sign-in). |
| `.maestro/02-privacy-terms-required.yaml` | [`66-privacy-terms-required.yaml`](../../mobile/android/maestro/66-privacy-terms-required.yaml) | Get Started → Privacy & Terms → continue blocked until both consent controls are selected; Continue now goes straight to Permissions. **Note**: the two Checkboxes had no selectable text/id, so `privacy_terms_checkbox`/`privacy_policy_checkbox` `testTag`s were added to `PrivacyTermsScreen.kt`. |
| `.maestro/03-onboarding-slides-next.yaml` | — removed (onboarding restructure) | Was: advance through every onboarding slide with Next. The 3-slide feature pager no longer exists. |
| `.maestro/04-onboarding-slides-skip.yaml` | — removed (onboarding restructure) | Was: skip slides and land on Permissions. The 3-slide feature pager no longer exists. |
| `.maestro/05-permissions-denied.yaml` | — removed (permissions restructure) | Was: permission screen with denied toggles still allows safe navigation. Permissions no longer requests Camera/Mic/Notifications, only Storage (never a real runtime grant on this screen), so there is nothing left on it for a denial to gate — see `PermissionScreenStatesTest` (androidTest). Camera-denial is now a QRScannerScreen concern, covered by [`46-qr-camera-denied.yaml`](../../mobile/android/maestro/46-qr-camera-denied.yaml). Notifications-denial at first-download-start has no dedicated flow yet — tracked gap. |
| `.maestro/06-install-desktop-back-next.yaml` | — removed (onboarding restructure) | Was: Install Desktop screen back/next navigation. That screen no longer exists — its guidance is now an expandable section on `QRScannerScreen` (see `qr-scanner-entry-smoke.yaml`); Permissions↔QRScanner back/forward is covered by `OnboardingRouteOrderTest` instead. |
| `.maestro/07-sign-in-validation.yaml` | — removed (onboarding restructure) | Was: Sign in blank submit, invalid email, short password. Reachability lost; see `SignInValidationTest` (androidTest). |
| `.maestro/08-sign-in-skip-confirm-cancel.yaml` | — removed (onboarding restructure) | Was: cancelling the skip-sign-in dialog. `SkipWarningScreen` no longer exists — Skip is now instant with no confirmation step. |
| `.maestro/09-sign-in-skip-confirm-continue.yaml` | — removed (onboarding restructure) | Was: confirming skip-sign-in routes to Connect Hub. `SkipWarningScreen` no longer exists — Skip is now instant with no confirmation step; see `ConnectionErrorActionsTest`/`ConnectionHubStateTest` (androidTest) for Connect-Hub coverage via `OnboardingCompletedRule`. |
| `.maestro/10-create-account-validation.yaml` | — removed (onboarding restructure) | Was: Create account field validation. Reachability lost; see `CreateAccountValidationTest` (androidTest). |
| `.maestro/11-forgot-password-validation.yaml` | — removed (onboarding restructure) | Was: Forgot password validation. Reachability lost; see `ForgotPasswordStateTest` (androidTest). |
| `.maestro/12-social-placeholders.yaml` | — deleted | Was: social sign-in checks on Sign In and Create Account. Social sign-in was removed. |
| `.maestro/13-auth-back-navigation.yaml` | — removed (onboarding restructure) | Was: back-navigation across Sign In/Create Account/Forgot Password/skip-sheet. `SkipWarningScreen` no longer exists and Sign In's predecessor is no longer Welcome; reachability lost, no androidTest replacement — tracked gap. |
| `.maestro/14-large-font-auth.yaml` | — removed (onboarding restructure) | Was: auth screens under a large system font. Reachability lost, no androidTest replacement — tracked gap. |

#### Connection and Pairing Flows

> **Implemented** (see `mobile/android/maestro/README.md` and
> `docs/testing/e2e-flow-catalog.md`). The "Proposed file" column below is this
> section's original planned name; the actual filename is renumbered `44`–`64`
> because `20`–`43` were already claimed by earlier library/player/feature
> flows in this repo's strictly-sequential numbering.
>
> **✅ Onboarding restructure — fixed**: `44`–`54`, `57`, and `58` used to
> `tapOn: "Sign in"` as their entry point into a fresh, unpaired Connect Hub;
> that shortcut is gone for good. All 13 were rewritten onto the same
> `clearState: false` / already-paired-then-Connect-Hub precondition
> `55`/`56`/`59`–`64` use, and updated for `ConnectHubScreen.kt`'s manual-
> connect redesign (collapsed behind a "Connect Manually" toggle, submit
> button now "Connect"); see `mobile/android/maestro/README.md`'s note for
> the full write-up.
>
> **Manual pairing**: both manual forms take the address, the pairing code and
> the desktop's certificate fingerprint. `49`–`54` assert the specific
> messages; `50`, `53` and `54` need a live desktop and `CERT_SHA256`.
>
> **Reaching the Connect Hub**: a failed health check no longer deactivates
> the paired server. Home shows it as Offline with "Retry" and "Pair again",
> and later launches still open Home. To get the "no active server"
> precondition, tap "Pair again", then on the Connect Hub tap the saved server
> and choose "Disconnect" (see each flow's header).

| Proposed file | Actual file | Scenario |
|---|---|---|
| `20-connect-hub-empty.yaml` | [`44-connect-hub-empty.yaml`](../../mobile/android/maestro/44-connect-hub-empty.yaml) | Connect Hub empty state (no saved/active servers) shows Scan QR Code and the Manual Connect entry point. **Assumption** — needs a device that completed onboarding once and then had its saved server removed; see the flow's header. |
| `21-qr-scanner-entry.yaml` | [`45-qr-scanner-entry.yaml`](../../mobile/android/maestro/45-qr-scanner-entry.yaml) | Connect Hub → QR scanner → manual entry link visible. **Assumption** — same already-paired-once precondition as `31` below. |
| `22-qr-camera-denied.yaml` | [`46-qr-camera-denied.yaml`](../../mobile/android/maestro/46-qr-camera-denied.yaml) | QR scanner with camera permission denied shows fallback. **Assumption**, same precondition as `21`. |
| `23-qr-invalid-payload.yaml` | [`47-qr-invalid-payload.yaml`](../../mobile/android/maestro/47-qr-invalid-payload.yaml) | Feed/scan malformed QR and assert invalid QR error. **Best-effort** — Maestro cannot aim the camera, so the scan is a manual step (an emulator's virtual-scene camera can show a QR image; see the flow's header). |
| `24-qr-expired-code.yaml` | [`48-qr-expired-code.yaml`](../../mobile/android/maestro/48-qr-expired-code.yaml) | Scan expired desktop QR and assert pairing failure. **Best-effort**, same camera limitation as above; the desktop's rejection of a stale code is covered by `30`. |
| `25-manual-pair-host-only.yaml` | [`49-manual-pair-host-only.yaml`](../../mobile/android/maestro/49-manual-pair-host-only.yaml) | Manual Connect host without port uses default port 3030 (the error names `127.0.0.1:3030`). |
| `26-manual-pair-host-port.yaml` | [`50-manual-pair-host-port.yaml`](../../mobile/android/maestro/50-manual-pair-host-port.yaml) | Manual Connect host:port + fresh code + certificate fingerprint pairs and lands on Home. Needs `RECENT_SERVER`, `PAIRING_CODE`, `CERT_SHA256`. |
| `27-manual-pair-invalid-host.yaml` | [`51-manual-pair-invalid-host.yaml`](../../mobile/android/maestro/51-manual-pair-invalid-host.yaml) | Unresolvable host shows "Can't find <host> on this network ..." (not the raw "Unable to resolve host" text). No desktop needed. |
| `28-manual-pair-invalid-port.yaml` | [`52-manual-pair-invalid-port.yaml`](../../mobile/android/maestro/52-manual-pair-invalid-port.yaml) | Non-numeric port is rejected before any network call. No desktop needed. |
| `29-manual-pair-bad-code.yaml` | [`53-manual-pair-bad-code.yaml`](../../mobile/android/maestro/53-manual-pair-bad-code.yaml) | The desktop rejects a well-formed wrong code ("Invalid or expired pairing code"). Needs `RECENT_SERVER`, `CERT_SHA256`. |
| `30-manual-pair-expired-code.yaml` | [`54-manual-pair-expired-code.yaml`](../../mobile/android/maestro/54-manual-pair-expired-code.yaml) | The desktop rejects a code older than 5 minutes or already used. Needs `RECENT_SERVER`, a stale `PAIRING_CODE`, `CERT_SHA256`. |
| `31-saved-server-connect.yaml` | [`55-saved-server-connect.yaml`](../../mobile/android/maestro/55-saved-server-connect.yaml) | Saved server tile connects with fresh pairing code if needed. **Assumption** — see the flow's header comment for the precondition. |
| `32-saved-server-offline.yaml` | [`56-saved-server-offline.yaml`](../../mobile/android/maestro/56-saved-server-offline.yaml) | Saved offline server opens error screen ("Can't reach <host>:<port> ..."); the server stays saved and is not deactivated. **Assumption**, same precondition as `31`. |
| `33-server-error-retry.yaml` | [`57-server-error-retry.yaml`](../../mobile/android/maestro/57-server-error-retry.yaml) | Connection error Retry returns to connection attempt. **Assumption**, same precondition as `31`. |
| `34-connect-different-server.yaml` | [`58-connect-different-server.yaml`](../../mobile/android/maestro/58-connect-different-server.yaml) | Connection error Connect Different returns to Connect Hub. **Assumption**, same precondition as `31`; same note as `33`. |
| `35-server-options-sheet.yaml` | [`59-server-options-sheet.yaml`](../../mobile/android/maestro/59-server-options-sheet.yaml) | Saved server row opens options sheet and dismisses. **Assumption**, same precondition as `31`. |
| `36-server-rename.yaml` | [`60-server-rename.yaml`](../../mobile/android/maestro/60-server-rename.yaml) | Rename saved server and assert new name. **Assumption**, same precondition as `31`. |
| `37-server-delete-cancel.yaml` | [`61-server-delete-cancel.yaml`](../../mobile/android/maestro/61-server-delete-cancel.yaml) | Delete server dialog cancel keeps row. **Assumption**, same precondition as `31`. |
| `38-server-delete-confirm.yaml` | [`62-server-delete-confirm.yaml`](../../mobile/android/maestro/62-server-delete-confirm.yaml) | Delete server dialog confirm removes row. **Assumption**, same precondition as `31`; destructive. |
| `39-server-set-default.yaml` | [`63-server-set-default.yaml`](../../mobile/android/maestro/63-server-set-default.yaml) | Set default server and assert active state. **Assumption**, same precondition as `31`. |
| `40-server-disconnect.yaml` | [`64-server-disconnect.yaml`](../../mobile/android/maestro/64-server-disconnect.yaml) | Disconnect active server and assert Connection Hub state. **Best-effort** — needs the Connect Hub reachable while still actively connected; see the flow's header comment. |

#### Library, Search, and Player Flows

> **Implemented** (see `mobile/android/maestro/README.md` and
> `docs/testing/e2e-flow-catalog.md`). Actual filenames are renumbered `79`–`100`
> continuing this repo's strictly-sequential numbering; `72`–`74` (equalizer,
> sleep timer, bookmarks) are satisfied by earlier flows that already cover
> the scenario end-to-end, so no new file was added for those. Several flows
> below surfaced real, previously-undocumented app bugs — see each linked
> flow's header comment for full repro details; the summary column here only
> flags that one exists.

| Proposed file | Actual file | Scenario |
|---|---|---|
| `50-library-root-empty.yaml` | [`79-library-root-empty.yaml`](../../mobile/android/maestro/79-library-root-empty.yaml) | Empty library root renders empty state. **Assumption** — needs a desktop paired with zero library folders configured (the shared dev setup used by the rest of this suite already has `test-media/` added). |
| `51-library-root-populated.yaml` | [`80-library-root-populated.yaml`](../../mobile/android/maestro/80-library-root-populated.yaml) | Populated root shows folders/files (verified). |
| `52-library-nested-folder.yaml` | [`02-library-folder-back.yaml`](../../mobile/android/maestro/02-library-folder-back.yaml) | Open nested folder and back/breadcrumb works — already implemented in an earlier batch. |
| `53-library-long-unicode-names.yaml` | [`81-library-long-unicode-names.yaml`](../../mobile/android/maestro/81-library-long-unicode-names.yaml) | Long/unicode/spaced names render and stay tappable. |
| `54-library-many-items-scroll.yaml` | [`82-library-many-items-scroll.yaml`](../../mobile/android/maestro/82-library-many-items-scroll.yaml) | Scroll a 24-item folder and open the last item (verified). |
| `55-library-offline-error-retry.yaml` | [`83-library-offline-error-retry.yaml`](../../mobile/android/maestro/83-library-offline-error-retry.yaml) | Library shows an error + Retry when the desktop is unreachable. **Assumption** — needs the desktop server stopped/frozen before launch; see the flow's header. |
| `56-search-exact-result.yaml` | [`84-search-exact-result.yaml`](../../mobile/android/maestro/84-search-exact-result.yaml) | Search exact video name and open result (verified). **Fixed**: `GET /api/v1/videos/search` is now registered on the desktop (`features/media/handlers.rs::search_handler`, recursive case-insensitive filename match over the configured library roots) and `FileRepositoryImpl.searchVideos` now calls it instead of filtering a non-recursive root `browse()`. See the flow's header. |
| `57-search-partial-result.yaml` | [`85-search-partial-result.yaml`](../../mobile/android/maestro/85-search-partial-result.yaml) | Search partial name and open result (verified). Same fix as `84`. |
| `58-search-no-results.yaml` | [`14-search-edge.yaml`](../../mobile/android/maestro/14-search-edge.yaml) | Search nonsense term and assert empty state — already implemented in an earlier batch. |
| `59-search-history-clear.yaml` | [`86-search-history-clear.yaml`](../../mobile/android/maestro/86-search-history-clear.yaml) | Search history records a query and Clear removes it (verified). Uses a short nonsense query (`zzzqqq`) guaranteed not to match a real fixture, now that search actually returns real results for real terms. |
| `60-player-mp4-basic.yaml` | [`87-player-mp4-basic.yaml`](../../mobile/android/maestro/87-player-mp4-basic.yaml) | MP4 open, play, pause, seek, back against a pinned fixture (verified). |
| `61-player-resume-position.yaml` | [`88-player-resume-position.yaml`](../../mobile/android/maestro/88-player-resume-position.yaml) | Play video, exit, Recently Played shows position, reopen resumes. |
| `62-player-landscape.yaml` | [`89-player-landscape.yaml`](../../mobile/android/maestro/89-player-landscape.yaml) | Rotate during playback and controls remain usable (verified after fixing a real timing race — see header). **Bug found and fixed**: rotating on the file browser (not the player) used to blank the file list; root cause and fix documented in `143-rotation-core-screens.yaml`'s header. Verified passing. |
| `63-player-network-drop.yaml` | [`90-player-network-drop.yaml`](../../mobile/android/maestro/90-player-network-drop.yaml) | Drop/stop server during playback and assert error. **Bug found and fixed** (tracked bug #15): there was no player-error UI in the app at all (no `onPlayerError` handler) — playback used to silently stall forever with no error/retry affordance. `PlayerViewModel` now exposes a `playerError` state (+ `retryPlayback()`/`dismissPlayerError()`) and `VideoPlayerScreen` renders a compact in-player overlay ("Playback failed" + message + Retry/Back) on `onPlayerError`. Still best-effort/two-phase (Maestro can't freeze the desktop server mid-flow); see header for the manual repro that verified the fix live (error surfaced ~50s after freezing the server with the network throttled). |
| `64-player-corrupt-file.yaml` | [`91-player-corrupt-file.yaml`](../../mobile/android/maestro/91-player-corrupt-file.yaml) | Open corrupt file and assert the new error overlay + Retry/Back (verified passing live) — same fix as `63`. |
| `65-player-video-only.yaml` | [`92-player-video-only.yaml`](../../mobile/android/maestro/92-player-video-only.yaml) | Open video-only file, verify transport + Subtitles/Audio screen don't crash (verified). |
| `66-player-portrait-video.yaml` | [`93-player-portrait-video.yaml`](../../mobile/android/maestro/93-player-portrait-video.yaml) | Open portrait video, cycle aspect ratio. |
| `67-player-long-seek.yaml` | [`94-player-long-seek.yaml`](../../mobile/android/maestro/94-player-long-seek.yaml) | Repeated forward/back seeks on the corpus's range-request fixture. |
| `68-player-subtitles-screen.yaml` | [`95-player-subtitles-screen.yaml`](../../mobile/android/maestro/95-player-subtitles-screen.yaml) | Subtitles & Audio screen against a file with embedded soft subs (verified). |
| `69-player-playback-settings.yaml` | [`96-player-playback-settings.yaml`](../../mobile/android/maestro/96-player-playback-settings.yaml) | **Bug found and fixed**: `PlaybackSettingsScreen` was fully implemented and wired into the nav graph, but no menu/button anywhere in the player actually called its `onPlaybackSettings` callback — the screen was unreachable dead code. Fixed by adding a "Playback settings" `MenuItem` to `PlayerTopBar`'s overflow menu and forwarding `VideoPlayerScreen`'s existing `onPlaybackSettings` parameter to it. Flow rewritten to open the real screen, assert its controls, toggle a setting, and back out — verified passing live. |
| `70-player-chapters.yaml` | [`97-player-chapters.yaml`](../../mobile/android/maestro/97-player-chapters.yaml) | Chapters screen against a file with real MKV chapter markers. **Bug found and fixed**: the desktop had no `GET /api/v1/videos/{id}` route at all, and Android's `PlayerViewModel.loadVideoInfo()` unconditionally skipped calling it for any absolute-path `videoPath` (i.e. every real desktop-library video), so Chapters/Subtitles/duration always fell back to nothing. Fixed by adding the route (ffprobe `-show_format -show_streams -show_chapters`, mapped to Android's `VideoInfoResponse`/`ChapterDto`/`SubtitleDto` shapes) and removing the Android-side bypass (it now only skips the call for a completed offline download, mirroring `loadStreamUrl()`'s own offline check). Verified passing live — the screen shows the real "Intro"/"Main" chapter list. |
| `71-player-queue.yaml` | [`98-player-queue.yaml`](../../mobile/android/maestro/98-player-queue.yaml) | Open playlist queue screen and back. **Bug found and fixed**: tapping "Playlist queue" in the overflow menu was unreliable (~5/6 repro rate) because the player's 5s controls auto-hide timer wasn't paused while the overflow `DropdownMenu` was open — a race that could fire mid-tap and drop the touch through to the Play/Pause hit-target underneath. Fixed by hoisting an `anyMenuExpanded` signal from `PlayerTopBar` (covers the volume/speed/overflow dropdowns) and gating the auto-hide `LaunchedEffect` on it in `VideoPlayerScreen.kt`. Re-verified with 14 passing runs, including a forced-delay stress variant that deliberately re-exercises the exact race window. |
| `72-player-equalizer.yaml` | [`26-equalizer.yaml`](../../mobile/android/maestro/26-equalizer.yaml) | Enable + preset + persistence — already implemented in an earlier batch; covers this scenario end-to-end. |
| `73-player-sleep-timer.yaml` | [`24-sleep-timer.yaml`](../../mobile/android/maestro/24-sleep-timer.yaml) | Preset → start → cancel — already implemented in an earlier batch. |
| `74-player-bookmarks.yaml` | [`35-bookmark-add-delete.yaml`](../../mobile/android/maestro/35-bookmark-add-delete.yaml) | Add/persist/delete a bookmark — already implemented in an earlier batch. |
| `75-audio-player-mp3.yaml` | [`99-audio-player-mp3.yaml`](../../mobile/android/maestro/99-audio-player-mp3.yaml) | Open a pinned MP3 fixture and play/pause (verified). |
| `76-audio-player-unsupported.yaml` | [`100-audio-player-unsupported.yaml`](../../mobile/android/maestro/100-audio-player-unsupported.yaml) | **Bug found and fixed**: `.pls` playlist files were misidentified as playable audio via a mime-type fallback in `isPlayableAudio` (`FileEntry.kt`) and opened a permanently broken Now Playing screen ("Unknown Artist - Unknown Album", stuck at 0:00). Fixed by excluding `.pls`/`.m3u`/`.m3u8` from the mime-type fallback. Flow now asserts the fixed, safe no-op behavior. |

#### Favorites, History, Clips, and Downloads Flows

> Implemented this batch (continuing the actual filename sequence at `101`,
> since `79`–`100` were already claimed by the Library/Search/Player/Audio
> batch). All flows below were run on an Android 16 (API 36) emulator
> against the shared dev desktop; see each flow's header for the exact
> assumptions/findings.

| Proposed file | Scenario | Implemented as |
|---|---|---|
| `80-favorite-add-from-player.yaml` | Add favorite from player and assert Favorites list. | ✅ satisfied by existing [`06-favorites-add-view.yaml`](../../mobile/android/maestro/06-favorites-add-view.yaml). |
| `81-favorite-remove-from-list.yaml` | Remove favorite and assert it disappears. | [`101-favorite-remove-from-list.yaml`](../../mobile/android/maestro/101-favorite-remove-from-list.yaml). **Bug found and fixed**: `FavoritesScreen`'s `VideoListItem` had no long-press/swipe remove control at all (unlike Recently Played's items on the same Home screen), so the only removal path was the player ⋮ menu toggle. Fixed by adding an optional `onRemove` callback to `VideoListItem` that wires the same `combinedClickable` long-press + `RecentItemMenu`-style dropdown pattern as Recently Played (now showing "Remove from Favorites"), backed by a new `HomeViewModel.removeFavorite()` calling `VideoRepository.setFavorite(path, false)`. Flow now drives the fixed list-level control end-to-end: long-press → "Remove from Favorites" → item disappears from the list. Verified passing live. |
| `82-recently-played-open.yaml` | Recently Played item opens player at saved position. | ✅ satisfied by existing [`88-player-resume-position.yaml`](../../mobile/android/maestro/88-player-resume-position.yaml). |
| `83-continue-watching-completed.yaml` | Completed video no longer appears in Continue Watching if expected. | [`102-continue-watching-completed.yaml`](../../mobile/android/maestro/102-continue-watching-completed.yaml). **BUG FIXED**: there used to be no "Continue Watching" section in the UI at all — `VideoRepository.getContinueWatching()`/`WatchHistoryDao.getContinueWatching()` were fully implemented but `HomeViewModel` never called them. Fixed by adding `HomeViewModel.continueWatching` (mirroring `recentlyPlayed`'s shape) and a new "Continue Watching" section in `HomeScreen.kt` above Recently Played, reusing `RecentlyPlayedRow`/`RecentlyPlayedItem` and the same resume-to-position navigation; renders nothing when empty. Flow now plays a video partway, confirms it surfaces under Continue Watching, confirms tapping it resumes, then plays a second video to completion and confirms it's excluded from Continue Watching while still showing under Recently Played. Completed items stay in Recently Played; reopening one now starts from 0 (`PlaybackResume.kt`). Verified passing live. |
| `84-clip-maker-open-cancel.yaml` | Player → Clip Maker → cancel returns to player. | [`103-clip-maker-open-cancel.yaml`](../../mobile/android/maestro/103-clip-maker-open-cancel.yaml). **Verified finding, since fixed**: `VideoPlayerScreen`'s own `onCrop` parameter (wired by `PlayerNavigation.kt` to the standalone `ClipMakerRoute`/`ClipMakerScreen.kt`) was dead code — the real ✂ button uses the inline `ClipMakerPanel` instead. The dead `ClipMakerScreen.kt`/`ClipMakerRoute`/`ClipsViewModel` and the unused `onCrop` parameter have since been removed; this flow now exercises only the live in-player panel. Verified passing. |
| `85-clip-maker-valid-save.yaml` | Mark start/end and save clip successfully. | ✅ satisfied by existing [`22-clip-cut-save.yaml`](../../mobile/android/maestro/22-clip-cut-save.yaml). |
| `86-clip-maker-invalid-range.yaml` | Invalid range is blocked or shows error. | [`104-clip-maker-invalid-range.yaml`](../../mobile/android/maestro/104-clip-maker-invalid-range.yaml). **Verified finding**: `saveClip()`'s range-validation error branches are unreachable dead code — every mutation path (`markClipStart`/`markClipEnd`/slider drag) runs through `clampClipRange()`, which unconditionally enforces a valid 1s–120s range, so the UI can never actually reach an invalid state. Verified passing (asserts the self-correction, not an error). |
| `87-clip-maker-crop-clear.yaml` | Set crop, clear crop, save/no-save behavior. | [`105-clip-maker-crop-clear.yaml`](../../mobile/android/maestro/105-clip-maker-crop-clear.yaml). There is no dedicated "clear range" control distinct from Cancel (which exits the panel entirely); flow verifies Cancel+reopen doesn't retain the previous custom range. Verified passing. |
| `88-clip-maker-missing-video-ref.yaml` | Missing video reference shows error. | [`106-clip-maker-missing-video-ref.yaml`](../../mobile/android/maestro/106-clip-maker-missing-video-ref.yaml). **Best-effort**: `saveClip()`'s `videoPath.isBlank()` guard is real but unreachable — `PlayerRoute.videoPath` is always populated by every real navigation path, and there's no deep-link into the app to inject a blank one. Documents the gap; asserts the guard never false-fires on real navigation instead. |
| `89-downloads-empty.yaml` | Empty downloads state. | [`107-downloads-empty.yaml`](../../mobile/android/maestro/107-downloads-empty.yaml). Forces the state via Settings → Storage → "Clear Downloads" first (other flows in the suite leave downloads behind). Verified passing. |
| `90-downloads-filters.yaml` | All/Downloading/Completed/Failed filters. | ✅ satisfied by existing [`16-downloads-filters.yaml`](../../mobile/android/maestro/16-downloads-filters.yaml). |
| `91-downloads-delete-success.yaml` | Delete download removes row. | [`108-downloads-delete-success.yaml`](../../mobile/android/maestro/108-downloads-delete-success.yaml). `23-download-and-delete.yaml`'s cleanup step actually taps the confirm dialog's Cancel, so it never verified a real delete — this flow explicitly confirms "Delete" and asserts the row is gone. Verified passing. |
| `92-downloads-delete-failure.yaml` | Failed delete restores row or shows error. | [`109-downloads-delete-failure.yaml`](../../mobile/android/maestro/109-downloads-delete-failure.yaml). **Bug found and fixed** (tracked bug #19): `OfflineDownloadManager.delete()` used to have no failure path at all — the on-disk delete was wrapped in `runCatching` and the Room row was removed unconditionally regardless of outcome, so a genuine delete failure (permission/I-O error/locked file) orphaned the file on disk while the UI silently reported success. Fixed: the artifact-delete now returns `Result<Unit>` distinguishing "already gone" (success) from a genuine failure; `delete()` keeps the DB row on `Result.Error` instead of removing it, and `DownloadsViewModel`/`DownloadsScreen.kt` surface the failure via a snackbar (same `errorMessage`/`dismissError()` shape as `ClipsListViewModel`). Still best-effort/two-phase (Maestro can't run adb mid-flow) — the scripted body covers the deterministic always-succeeds delete; the header documents the manual repro (swap the artifact for a non-empty directory) that verified live the row stays and an error snackbar appears, and that an already-gone artifact still deletes cleanly with no false-positive error. |

#### Watch Together, Chat, Notifications, Audit, Transcode Flows

> Implemented this batch, continuing the actual filename sequence at `110`
> (planned IDs below start at `100`, which collides with the Library/Search/
> Player/Audio batch's real files). All flows below were run on an Android 16
> (API 36) emulator against the shared dev desktop.

| Proposed file | Scenario | Implemented as |
|---|---|---|
| `100-watch-lobby-empty.yaml` | Watch lobby empty state and linked devices section. | [`110-watch-lobby-empty.yaml`](../../mobile/android/maestro/110-watch-lobby-empty.yaml). **Assumption**: "Active Sessions Nearby" is reliably absent with no live session; "Linked Devices" is not reliably empty in this shared dev environment (every device that ever paired stays listed). Verified passing. |
| `101-watch-create-session.yaml` | Create session and assert active session screen. | ✅ satisfied by existing [`09-watch-together-create.yaml`](../../mobile/android/maestro/09-watch-together-create.yaml). |
| `102-watch-join-valid-code.yaml` | Join valid code from lobby. | [`111-watch-join-valid-code.yaml`](../../mobile/android/maestro/111-watch-join-valid-code.yaml). Single-device: rejoins a session it created (via Back, not Leave Session, to keep it live) by tapping its own "Active Sessions Nearby" row. **Bug found and fixed** (tracked bug #20): using "Leave Session" then tapping the same still-listed row instead used to fail with "Session not found or not live" — `WatchTogetherViewModel`'s lobby session list was only fetched once from `init {}`, and the Lobby route's `hiltViewModel()` instance survives navigating to/from the Active screen, so it never refreshed on return. Fixed by re-triggering `refreshLobby()` from a `LaunchedEffect(Unit)` in `WatchTogetherLobbyScreen.kt`, which reruns on every nav-back visit; `joinSession()` also now drops a session from the list immediately if the server rejects it as not-found/not-live. Verified passing live for both the Back-based (still-live) path and the fixed Leave-then-rejoin-attempt path; see `105-watch-leave-session.yaml` for direct stale-list regression coverage. |
| `103-watch-join-invalid-code.yaml` | Invalid/blank code error. | ✅ satisfied by existing [`18-watch-together-join-invalid.yaml`](../../mobile/android/maestro/18-watch-together-join-invalid.yaml). |
| `104-watch-message-send.yaml` | Send session message and assert it appears. | [`112-watch-message-send.yaml`](../../mobile/android/maestro/112-watch-message-send.yaml). Verified passing. |
| `105-watch-leave-session.yaml` | Leave session and return to lobby. | [`113-watch-leave-session.yaml`](../../mobile/android/maestro/113-watch-leave-session.yaml). **Bug found and fixed** (tracked bug #20, same fix as `102` above). Now also asserts the left session's invite code (captured live via `copyTextFrom`) no longer appears anywhere on the lobby screen after returning — the core stale-list regression check. Verified failing pre-fix, passing post-fix. |
| `105b-watch-session-bar.yaml` | The active room stays visible after leaving the Watch screen. | [`121-watch-session-bar-persists.yaml`](../../mobile/android/maestro/121-watch-session-bar-persists.yaml). Covers the app-wide `WatchSessionBar` added alongside the desktop session pill: a session is a room with people in it, not a screen, so navigating to the Library must not look like leaving the room. Asserts the bar persists across a top-level navigation, reads "Waiting for a video" while the room is idle, returns to the room when tapped, and disappears on Leave. **Not yet run live** (needs a paired device). |
| `106-chat-list-empty.yaml` | Chat list empty state. | [`114-chat-list-empty.yaml`](../../mobile/android/maestro/disabled/114-chat-list-empty.yaml). **Assumption**: the chat list is never empty in this shared dev environment (every ever-linked device stays listed). **Verified finding from source**: unlike Downloads/Notifications/Audit Log, `ChatListScreen.kt` has no empty-state branch at all — a genuinely empty list would just be a blank screen with no explanatory copy. Verified passing (reachability part only). |
| `107-chat-send-success.yaml` | Open conversation and send message. | ✅ satisfied by existing [`38-chat-send.yaml`](../../mobile/android/maestro/disabled/38-chat-send.yaml). **BUG FIXED (tracked bug #25, duplicate #40)** — see the writeup under `109` below; this flow's final Back step exercises the same fix and is verified passing. |
| `108-chat-send-offline.yaml` | Offline send restores draft and shows error. | [`115-chat-send-offline.yaml`](../../mobile/android/maestro/disabled/115-chat-send-offline.yaml). **Best-effort, two-phase** (adb `cmd connectivity airplane-mode enable/disable` between scripted parts). **Bug found and fixed** (tracked bug #21): `ChatViewModel.sendMessage()`'s error path used to remove the optimistic bubble and set `errorMessage`, but `ChatConversationScreen.kt` never rendered it anywhere — a failed send just silently vanished with zero user feedback. Fixed by adding a `MessageStatus` (`SENDING`/`SENT`/`FAILED`) to `Message`; a failed send now marks the bubble `FAILED` in place (kept visible, not removed) and the bubble shows an inline "Failed to send · Tap to retry" caption wired to a new `retrySendMessage()`. Verified live both ways (airplane-mode toggle + a `git stash` control test showing the pre-fix code fails the new assertions). |
| `109-chat-long-unicode-message.yaml` | Long/unicode chat message wraps. | [`116-chat-long-unicode-message.yaml`](../../mobile/android/maestro/disabled/116-chat-long-unicode-message.yaml). **Tool limitation**: Maestro's `inputText` rejects non-ASCII text outright (confirmed against Maestro 2.5.1; no `pasteText` command in this version) — the unicode half of this scenario can't be driven by Maestro at all. **BUG FIXED (tracked bug #25, independently duplicated as #40)**: tapping the top-bar Back button immediately after a chat Send did not navigate back, on this flow and on `38-chat-send.yaml`. Root cause, confirmed live via `uiautomator dump` and raw `adb shell input tap` (not a Maestro artifact): Send cleared the input but never released focus/hid the keyboard, so the IME stayed open. The app's root `Scaffold` (`TunnelWandNavHost`) pads its `NavHost` with `WindowInsets.safeDrawing`, which includes the IME inset — while the keyboard stayed open that padding kept reserving the keyboard's height, squeezing `ChatConversationScreen`'s `TwTopAppBar` (holding Back) down to a measured `[0,0][0,0]` bounds, an unhittable dead zone. Tapping Back before any Send, or a delayed tap after the keyboard happened to close, both worked — only the immediately-after-Send window (IME still logically focused) failed. Fix: the Send button now calls `LocalFocusManager.current.clearFocus()` and `LocalSoftwareKeyboardController.current?.hide()` alongside `viewModel.sendMessage()` in `ChatConversationScreen.kt`, closing the keyboard synchronously with the send so the app bar never collapses. Verified live with a `git stash` control test: pre-fix fails the final Back assertion 100% of the time (Maestro and raw adb tap + `uiautomator dump` both confirm `[0,0][0,0]` Back bounds right after Send); post-fix passes reliably (`[43,179][106,242]` bounds, normal). |
| `110-notifications-empty.yaml` | Notifications empty state. | [`117-notifications-empty.yaml`](../../mobile/android/maestro/disabled/117-notifications-empty.yaml). Verified passing (notifications are purely server-driven and empty by default in this environment). |
| `111-notifications-mark-all-read.yaml` | Mark all read updates state. | [`118-notifications-mark-all-read.yaml`](../../mobile/android/maestro/disabled/118-notifications-mark-all-read.yaml). **Assumption**: no unread notifications exist in this shared environment (server-driven, out of Android's control) to fully exercise the visual unread→read change; verifies the reachable/no-crash part. Verified passing. |
| `112-notifications-clear.yaml` | Clear all updates empty state. | [`119-notifications-clear.yaml`](../../mobile/android/maestro/disabled/119-notifications-clear.yaml). **Bug found and fixed** (tracked bug #22): `NotificationsViewModel.clearAll()` was fully implemented (optimistic clear + repository call + rollback-on-error) but nothing in `NotificationsScreen.kt` ever called it (only "Mark all read" was wired). Fixed by adding a second top-bar action icon (`TwIcons.Delete`, contentDescription "Clear all", `testTag("notifications_clear_all")`) calling `viewModel::clearAll`, disabled when the list is already empty — no confirmation dialog, matching `StorageScreen`'s "Clear Downloads" precedent. Verified live: flow fails pre-fix (`git stash` control test — "Clear all" is not visible) and passes post-fix (control visible, disabled while the list is empty, tap is a safe no-op with no crash/error banner in this notification-free shared environment). |
| `113-auditlog-list.yaml` | Audit log rows render event/action/severity. | [`120-auditlog-list.yaml`](../../mobile/android/maestro/120-auditlog-list.yaml). **Bug found and fixed** (tracked bug #23): `AuditLogRoute` was registered in the nav graph and fully implemented, but had zero UI entry point anywhere in the app (not even a partial one) — a repo-wide search found no call site that ever navigated to it. Fixed by adding an "Audit Log" row to `SettingsScreen.kt`'s SECURITY section, a new `onNavigateToAuditLog` param, and wiring it in `SettingsNavigation.kt` to `navController.navigate(AuditLogRoute)`, matching every other `onNavigateTo*` row. This one flow covers both `113` and `114` (same root cause). Verified live: navigates Settings → Audit Log → asserts the screen renders (title + rows/empty state) → back → confirms return to Settings; `git stash` control test shows the row-lookup step fails pre-fix and passes post-fix. |
| `114-auditlog-clear.yaml` | Clear log and assert empty state. | Documented by [`120-auditlog-list.yaml`](../../mobile/android/maestro/120-auditlog-list.yaml) above rather than a separate file — the clear-confirm dialog itself was always fully implemented; only the entry point was missing, and is now fixed. |

#### Settings, Recovery, Lifecycle, and Accessibility Flows

> Implemented this batch. All flows below were run on the same Android 16
> (API 36) phone emulator against the shared dev desktop unless noted.

| Proposed file | Scenario | Implemented as |
|---|---|---|
| `131-settings-storage.yaml` | Storage Management opens and back works. | [`131-settings-storage.yaml`](../../mobile/android/maestro/131-settings-storage.yaml). Genuinely new vs. `10-settings-storage.yaml`/`32-storage-clear.yaml` (neither asserts the Back round trip). **Verified passing.** |
| `132-settings-clear-cache.yaml` | Clear Cache updates state/feedback. | [`132-settings-clear-cache.yaml`](../../mobile/android/maestro/132-settings-clear-cache.yaml). Genuinely new: exercises the separate inline "Clear Cache" row on the main Settings list (`SettingsViewModel.clearCache()`), not the Storage subscreen's button already covered by `32-storage-clear.yaml`. **Verified passing.** **Bug found**: this path gives zero user feedback — no snackbar/toast, unlike the Storage screen's equivalent. |
| `133-settings-recovery-no-requests.yaml` | Recovery approvals empty/no active server state. | [`133-settings-recovery-no-requests.yaml`](../../mobile/android/maestro/133-settings-recovery-no-requests.yaml). **Verified passing.** |
| `134-settings-recovery-approve.yaml` | Desktop creates challenge, Android refreshes and approves. | [`134-settings-recovery-approve.yaml`](../../mobile/android/maestro/134-settings-recovery-approve.yaml). **NOT independently live-verified** — `start_mobile_recovery_challenge` is a plain `#[tauri::command]` with no HTTP shortcut and no DB-persisted state (in-memory `RwLock<Vec<...>>`), so seeding a live challenge requires driving the desktop Tauri UI directly, outside this session's tooling. Written correctly against source; two-phase manual procedure documented in the flow's header. |
| `135-settings-about-privacy-feedback.yaml` | About, Privacy Policy, Feedback route smoke. | [`135-settings-about-privacy-feedback.yaml`](../../mobile/android/maestro/135-settings-about-privacy-feedback.yaml). **Bug found, since fixed**: `AboutRoute`/`FeedbackRoute` were fully implemented and registered but had ZERO UI entry point anywhere — Settings' "Version" row was a no-op display row and there was no "Feedback" list item at all (same class of finding as `120-auditlog-list.yaml`'s `AuditLogRoute` used to be before it was fixed — tracked bug #23). **Fix**: dedicated "About" and "Feedback" rows added to `SettingsScreen.kt`, wired to `navigate(AboutRoute)`/`navigate(FeedbackRoute)`. Flow rewritten to open both real screens. Privacy Policy remains reachable and working. Not re-run in this session (no attached device/emulator). |
| `140-background-foreground-library.yaml` | Background app from Library, foreground returns to Library. | [`140-background-foreground-library.yaml`](../../mobile/android/maestro/140-background-foreground-library.yaml). **Verified passing**, but rewritten around a real finding (see below) rather than the originally-assumed behavior. |
| `141-background-foreground-player.yaml` | Background app during playback and foreground state is acceptable. | [`141-background-foreground-player.yaml`](../../mobile/android/maestro/141-background-foreground-player.yaml). **Verified passing.** **Bug/finding, batch-wide** (also reproduces on the pre-existing `43-audio-background-playback.yaml`, now failing in this environment): `MainActivity` declares no `android:launchMode` (defaults to `standard`), so re-delivering the launcher intent — which is exactly what Maestro's `launchApp` does, and what a real user tapping the home-screen icon again (instead of using Recents) does — creates a fresh Activity instance instead of resuming the existing one, losing all in-app navigation/player state even though the OS process never died. `43` needs re-verification/a fix in a future batch. |
| `142-process-death-relaunch.yaml` | Kill app process and relaunch expected destination. | [`142-process-death-relaunch.yaml`](../../mobile/android/maestro/142-process-death-relaunch.yaml). **Verified passing.** |
| `143-rotation-core-screens.yaml` | Rotate Home, Library, Watch, Settings. | [`143-rotation-core-screens.yaml`](../../mobile/android/maestro/143-rotation-core-screens.yaml). **Verified passing.** Previously reproduced a real bug narrowed down from `89-player-landscape.yaml`: rotating to landscape while inside a Library **subfolder** (not the root) blanked the folder contents. **Fixed**: `FileBrowserScreen.kt`'s filter/breadcrumb/sort header rows lived in a plain non-scrolling `Column` stacked above a separately-scrolling file `LazyColumn`; in a short landscape viewport (worse inside a subfolder, which adds an extra Filter row) the header could consume nearly all available height, starving the list of room for even one row. Fix folds the header rows into the *same* `LazyColumn` as the file rows (`FileBrowserContent`), so the header scrolls with the content and file rows stay reachable by scrolling instead of vanishing. The flow now scrolls to the first file row after rotating into a subfolder and asserts it's reachable, and confirms immediate (no-scroll) recovery back in portrait. This also resolves the `89`/`143` self-recovery discrepancy flagged in an earlier pass. Also flags, incidentally (unfixed, out of scope for this bug): the Library breadcrumb renders the desktop's full host filesystem path as separate segments instead of anchoring at the scanned library folder. |
| `144-large-font-core-screens.yaml` | Large font on Home, Library, Player, Settings. | [`144-large-font-core-screens.yaml`](../../mobile/android/maestro/144-large-font-core-screens.yaml). **Verified passing** at both default scale and `adb shell settings put system font_scale 1.3`. |
| `145-talkback-label-smoke.yaml` | Accessibility labels for primary icon buttons, where testable. | [`145-talkback-label-smoke.yaml`](../../mobile/android/maestro/145-talkback-label-smoke.yaml). **Verified passing** — asserts real contentDescriptions exist on nav/top-bar/player controls; does not enable the actual TalkBack service (would break every coordinate-free selector in this suite). |
| `146-slow-network-loading.yaml` | Slow network shows loading/error states without freezing. | [`146-slow-network-loading.yaml`](../../mobile/android/maestro/146-slow-network-loading.yaml). **Verified passing** under real `adb emu network speed gsm` throttling (~14.4kbps download) — app still reaches the Library without freezing. |
| `147-revoked-token-navigation.yaml` | Revoke device from desktop, Android routes to connection on protected call. | [`147-revoked-token-navigation.yaml`](../../mobile/android/maestro/147-revoked-token-navigation.yaml). **NOT independently live-verified** — a direct DB mutation to simulate the desktop-side revoke (mirroring exactly what the real Tauri revoke command does) was attempted and explicitly blocked by this environment's permission system as an inappropriate mutation of shared application state; immediately reverted. **Bug found from source** (traced, not live-confirmed): single-device revoke (`remove_paired_device`) only sets `paired_devices.is_revoked`, never touches `refresh_tokens` — combined with `TokenRefreshInterceptor`'s retry-once logic, this likely means a single-device revoke does NOT trigger the Connect-Hub navigation this scenario expects (only "Revoke all devices", which also revokes refresh tokens, should). See the flow's header for the full trace. **Since fixed** on the desktop: `revoke_device` now revokes the device's refresh tokens too; not re-run. |

#### Multi-Device and Cross-App Flows

> Implemented and run this batch on two real, independently-paired Android
> emulators against the same shared dev desktop: a phone AVD (`emulator-5556`)
> and the `tw_tablet` AVD (`emulator-5558`).

| Proposed file | Scenario | Implemented as |
|---|---|---|
| `160-two-devices-browse.yaml` | Two Android devices pair and browse simultaneously. | [`160-two-devices-browse.yaml`](../../mobile/android/maestro/160-two-devices-browse.yaml). **Verified passing on both devices**, run sequentially — a genuinely simultaneous `maestro test` invocation against two devices from this one workstation hit a Maestro CLI-level race (see the batch report); each device's own session against the shared server was independently confirmed correct. **Fixed a real flow bug found while verifying**: tapping an already-selected bottom-nav tab is a no-op (`TunnelWandNavHost.kt`), so the flow now uses system Back (not a `nav_library` re-tap) to return to the Library root. |
| `161-two-devices-play.yaml` | Two devices play different videos simultaneously. | [`161-two-devices-play.yaml`](../../mobile/android/maestro/161-two-devices-play.yaml). **Verified passing on both devices** with two different pinned fixture files. Originally parameterized by list `index:`; **rewrote to a filename parameter** after finding live that `index:` against this ~30-item list genuinely fails ("Element not found") — a `LazyColumn` only composes near-viewport items, it doesn't auto-resolve arbitrary indices. |
| `162-revoke-one-device.yaml` | Revoke device A; device B remains paired. | [`162-revoke-one-device.yaml`](../../mobile/android/maestro/162-revoke-one-device.yaml). The deterministic "surviving device keeps working" half is **verified passing**; the "device A actually gets revoked" half needs the same manual desktop-UI step as `147` (not scripted or live-verified, for the same reason). |
| `163-watch-two-devices.yaml` | Device A creates Watch session, device B joins, messages visible. | [`163-watch-two-devices.yaml`](../../mobile/android/maestro/163-watch-two-devices.yaml). **Fully verified live end-to-end**: phone creates a session and sends a chat message, tablet joins via the invite code read off the phone's screen, sees the phone's message, replies, and leaves cleanly. Uses manual code entry rather than "Active Sessions Nearby" discovery — see the flow's header for why (this shared dev server has accumulated many stale, indistinguishable "active" sessions from prior batches). |
| `164-chat-two-devices.yaml` | Device A sends chat message, device B sees it. | [`164-chat-two-devices.yaml`](../../mobile/android/maestro/disabled/164-chat-two-devices.yaml). **Fully verified live end-to-end**: phone sends a uniquely-tagged message, tablet finds and opens the matching conversation by CONTENT (not row identity — this dev server has 24 non-revoked paired-device rows, several sharing the exact display name, with no distinguishing UI at all) and confirms delivery. Also found: `list_chat_devices()` has no filter excluding the calling device's own row, so a device can see itself in its own Messages list. Fixed a real timing issue found live: right after Send, the message can be rendered but hidden behind the still-open keyboard — `hideKeyboard` before asserting. |
| `165-desktop-restart-reconnect.yaml` | Both devices survive desktop restart with expected reconnect behavior. | [`165-desktop-restart-reconnect.yaml`](../../mobile/android/maestro/165-desktop-restart-reconnect.yaml). The pre-restart reachability half is **verified passing on both devices**. The actual desktop restart was deliberately NOT performed live — the shared desktop dev server is a long-running process other flows in this suite depend on, and taking it down wasn't worth the risk without explicit sign-off (same caution as the blocked DB-mutation attempt for `147`/`162`). Written correctly against source (`StartupViewModel.kt`); manual procedure documented in the flow's header. Post-restart now expects Home with the server shown Offline, not the Connect Hub. |

**Cross-cutting Maestro tooling finding from this batch** (not scoped to one flow): this Maestro CLI install applies a flow's own `env:` block AFTER `--env` on the command line, so a declared file default silently overwrites a CLI override — backwards from expected CLI-beats-file-default precedence (verified by inspecting the exact `defineVariablesCommand` order in Maestro's own `commands-*.json` run log for a minimal repro). Every role/parameter-based flow above (`161`, `163`, `164`, `165`) omits its `env:` block for exactly this reason and documents it in the file's header — always pass those variables via `--env` explicitly, there is no safe default.

#### Final Coverage Audit Flows

> After all 144 planned flows above were implemented, a final pass walked the
> real `TunnelWandNavHost`/feature nav graphs and every `feature/*`
> `@Composable fun *Screen(` against all existing flows + instrumented tests
> to find screens/interactions the original catalog backlog never enumerated.
> Full writeup (including confirmed non-issues — no deep links, no share
> target, no widget, no dark/light toggle — and a suspected-but-unconfirmed
> instance of the `env:`-default gotcha above in the pre-existing
> `01-pair-browse-play-clip.yaml`) is in `docs/testing/e2e-flow-catalog.md` §
> "Coverage Audit — Gaps Found Outside the Original Backlog".

| Proposed file | Scenario | Implemented as |
|---|---|---|
| `166-onboarding-first-run-pair.yaml` | First-run onboarding wizard, real pairing, all the way into the app. | [`166-onboarding-first-run-pair.yaml`](../../mobile/android/maestro/166-onboarding-first-run-pair.yaml) (filename kept for history — see the flow's header). **Updated for the onboarding restructure**: the wizard is now `WelcomeScreen` → `PrivacyTermsScreen` → `PermissionsScreen` → `QRScannerScreen` → onboarding's `ManualIPRoute` (distinct from the Connect Hub's "Manual Connect") — the 3-slide feature pager and the standalone `InstallDesktopScreen` were removed, and a real pairing code now lands directly on `HomeRoute` (no more terminal "You're All Set!" / "Start Exploring" screen; the flow instead asserts the Home tab is the landing destination, doubling as regression coverage for the landing-screen fix). `01` uses a saved recent-server tile instead, which skips the entire onboarding graph. |
| `167-player-video-info-share-unreachable.yaml` | `VideoInfoRoute` and the in-player `ShareRoute`/`ShareScreen` entry points (filename kept for history — both are now reachable, see the flow's header). | [`167-player-video-info-share-unreachable.yaml`](../../mobile/android/maestro/167-player-video-info-share-unreachable.yaml). Same class of bug as `96-player-playback-settings.yaml`/`135-settings-about-privacy-feedback.yaml`; previously only mentioned in passing (and, for one of the routes in that comment's list, incorrectly) in `ChatDraftRotationTest.kt`. **Since fixed**: `PlayerTopBar.kt` gained "Video info"/"Share" overflow-menu entries wired to the existing routes. Flow rewritten to open both real screens instead of asserting their absence. Not re-run in this session (no attached device/emulator). |
| `168-watch-two-devices-playback-sync.yaml` | Two-device Watch Together playback sync (session video, tap-to-play, joiner lands on the session's position). | [`168-watch-two-devices-playback-sync.yaml`](../../mobile/android/maestro/168-watch-two-devices-playback-sync.yaml). **Verified passing live end-to-end on two emulators.** Caught two regressions live that the unit tests missed: `join_by_code`/`send_message` were gated on `status == "live"`, so a session became unjoinable and its chat closed the moment anyone pressed play; and the player adopted a fresh session's `"live"` state as "pause at 0", pausing the video the instant it opened. |

### P0 Instrumented Tests To Add

These are better as Compose UI tests because they can validate state and layout
without requiring a live desktop server.

All items below are now implemented (see `docs/testing/e2e-flow-catalog.md`'s "Android
Instrumented Test Backlog" for the exact class per item). A few landed with narrower
scope than originally envisioned here — noted inline — and are tracked as follow-ups
rather than re-opened as P0s.

- [x] Onboarding full route order: Welcome → Privacy & Terms → Permissions → QR/Manual. (`OnboardingRouteOrderTest`; stops at QRScanner — going further needs a real successful pairing.)
- [x] Privacy/terms continue button blocked until required consent is selected. (`ConsentGatingTest`)
- [x] Permission screen renders all permission rows and denied states. (`PermissionScreenStatesTest`; the "not yet granted → real OS dialog" path is out of scope, same rationale as excluding the Google account picker from Maestro — only the pre-granted/already-granted path is deterministic.)
- [x] Sign-in validation: invalid email, short password, blank submit. (`SignInValidationTest`)
- [x] Create-account validation: invalid username, invalid email, short password, password mismatch. (`CreateAccountValidationTest`)
- [x] Forgot-password form validation (`ForgotPasswordStateTest`, `@Ignore`d while accounts are disabled); sent and error states (`AuthViewModelStateTest`).
- [x] Skip sign-in confirmation dialog opens, cancels, and confirms. (`SkipSignInDialogTest`)
- [x] Connection Hub renders empty state, Scan QR Code, Manual Connect, saved server rows. (`ConnectionHubStateTest`)
- [x] Connection error screen renders retry and connect-different actions. (`ConnectionErrorActionsTest`; originally found both buttons non-functional due to a `ConnectionViewModel` scope mismatch — fixed, see §1.)
- [x] Bottom navigation selected-state and root navigation for Home, Library, Watch, Settings. (`BottomNavigationSelectedStateTest`)
- [x] Settings Storage/About/Privacy/Feedback routes open and back works. (`SettingsSubroutesTest` covers Storage, the Privacy row, the hidden Profile row and My Clips. `About`/`Feedback` now have rows in `SettingsScreen.kt` but are not covered by it; its kdoc is out of date.)
- [x] Downloads filter state changes correctly. (`DownloadsFilterStateTest`)
- [x] Notifications mark-read/clear empty-state behavior. (`NotificationsStateTest`; only the empty state + safe no-op "Mark all read" — no seed data source to reach "read". `clearAll()`'s missing UI control was tracked bug #22, **fixed** — see `112-notifications-clear.yaml`'s row above; not re-covered in this instrumented test since it also has no seed data source to reach a populated list.)
- [x] Chat conversation draft survives rotation/recomposition. (`ChatDraftRotationTest`; `ChatConversationRoute` is unreachable via real navigation, so the screen is composed directly.)
- [x] Clip Maker start/end range cannot cross. Previously covered by `ClipMakerSliderBoundariesTest`, which instrumented the standalone `ClipMakerRoute`/`ClipMakerScreen.kt` — an unreachable nav destination that has since been removed as dead code (see `docs/testing/e2e-flow-catalog.md`). The test was deleted along with it; the same clamping behavior in the live `ClipMakerPanel`/`PlayerViewModel.clampClipRange()` is covered by Maestro flows `103-clip-maker-open-cancel.yaml`–`106-clip-maker-missing-video-ref.yaml`.
- [x] Player sub-screen navigation: subtitles, playback settings, chapters, queue, equalizer, sleep timer, bookmarks. (`PlayerSubScreenNavigationTest` covers Chapters/Bookmarks/Equalizer/Sleep Timer/Subtitles & Audio. Playback Settings was a dead entry point — now fixed and covered live by `96-player-playback-settings.yaml`/`21-player-menu-subscreens.yaml`, see this doc's `69-player-playback-settings.yaml` row. Playlist Queue remains a separately-tracked flaky entry point per this doc's other notes.)
- [x] Large font layout smoke for Home, Library, Player, Settings. (`LargeFontLayoutSmokeTest` covers only the Welcome screen, the simplest backend-free real screen. Home/Library/Player/Settings large-font smokes remain open follow-ups.)
- [x] Landscape layout smoke for Player, Clip Maker, Library. (`LandscapeLayoutSmokeTest` covers only the Welcome screen, same reasoning. Player/Clip Maker/Library landscape smokes remain open follow-ups.)

### Android E2E Assertions Missing From Existing Flows

- [ ] Assert decoded video frame or player progress changes, not only that the player screen mounted.
- [ ] Assert stream request uses authenticated URL and handles 401.
- [ ] Assert watch-progress API/local DB update after playback.
- [ ] Assert favorite state changes persist after leaving and returning.
- [ ] Assert Android saved server is persisted after process death.
- [ ] Assert token refresh path after 401.
- [ ] Assert revoked device cannot browse.
- [ ] Assert error text for offline desktop is visible and actionable.
- [ ] Assert long filenames and unicode filenames are visible without clipped action buttons.
- [ ] Assert destructive actions require confirmation where UI provides confirmation.
- [ ] Assert loading, empty, success, and error states for every feature screen.

### Android E2E Media Coverage To Add

Use the `test-media/` corpus from `scripts/fetch-test-media.sh`.

- [ ] H.264 MP4 playback.
- [ ] MKV playback or graceful unsupported state.
- [ ] WebM playback or graceful unsupported state.
- [ ] MOV playback.
- [ ] HEVC playback or graceful unsupported state.
- [ ] AV1 playback or graceful unsupported state.
- [ ] Portrait video playback.
- [ ] Rotated-metadata video playback.
- [ ] Video-only file playback.
- [ ] Multi-audio-track file behavior.
- [ ] Sidecar subtitles behavior.
- [ ] Embedded subtitles behavior.
- [ ] Large seek/range file seek near start, middle, and end.
- [ ] Corrupt/truncated video failure state.
- [ ] MP3 audio route.
- [ ] FLAC/WAV/OGG/Opus behavior.
- [ ] Unsupported document/archive tap behavior from Library.

### Android E2E Non-Functional Coverage To Add

- [ ] App cold start does not crash on supported Android API levels.
- [ ] App upgrade over previous APK preserves saved server/onboarding state.
- [ ] Clear app data resets onboarding.
- [ ] Device rotation keeps state on Home, Library, Player, Clip Maker, Settings.
- [ ] Large system font does not clip bottom nav, buttons, list rows, or dialogs.
- [ ] TalkBack labels exist for icon-only player and toolbar actions.
- [ ] Background/foreground during playback behaves as designed.
- [ ] Android process death/relaunch restores expected destination.
- [ ] Slow network shows loading/error state instead of frozen UI.
- [ ] Desktop server restart is handled without app crash.

---

## See also

- [`mobile/android/maestro/README.md`](../../mobile/android/maestro/README.md) —
  deep reference for the canonical Maestro flows.
- [`e2e-flow-catalog.md`](e2e-flow-catalog.md) — central backlog of all Android,
  desktop, API, and cross-device E2E flows.
- [`e2e-desktop.md`](e2e-desktop.md) — desktop UI suite + API journey scripts.
- [`manual-testing.md`](manual-testing.md) — full manual release matrix.
