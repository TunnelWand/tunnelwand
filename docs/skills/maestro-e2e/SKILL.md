---
name: maestro-e2e
description: Create, review, run, and debug Maestro E2E flows for TunnelWand Android. Use when adding Android UI flows, validating pairing/library/player scenarios, triaging Maestro failures, or updating the Android E2E flow catalog.
---

# Maestro E2E Skill

Use this skill for TunnelWand Android E2E work involving Maestro YAML flows.

## Project Context

- Android app: `mobile/android/tunnelwand-stream/`
- Canonical Maestro flows: `mobile/android/maestro/`
- Backend-free component flows: `mobile/android/tunnelwand-stream/.maestro/`
- Optional nondeterministic flows: `mobile/android/tunnelwand-stream/.maestro-optional/`
- Android E2E docs: `docs/testing/e2e-android.md`
- Central E2E backlog: `docs/testing/e2e-flow-catalog.md`
- Manual release matrix: `docs/testing/manual-testing.md`
- Test media docs: `scripts/README-test-media.md`

## When To Use

Use this skill when asked to:

- Add a new Maestro flow.
- Improve an existing Maestro YAML.
- Run Android E2E tests.
- Debug a failed Maestro test.
- Add regression coverage for Android UI bugs.
- Convert manual Android scenarios into automated flows.
- Update E2E docs after adding/removing Maestro flows.

## Workflow

1. Inspect the current flow inventory:
   ```bash
   find mobile/android/maestro mobile/android/tunnelwand-stream/.maestro mobile/android/tunnelwand-stream/.maestro-optional -maxdepth 1 -type f -name '*.yaml' | sort
   ```
2. Read the related target screen/navigation code before writing selectors.
3. Prefer visible text selectors first because the app has limited test tags.
4. Use `runFlow` with `when: visible:` for flows that can start from multiple app states.
5. Keep flows focused. A failing YAML should identify one broken workflow.
6. For flows requiring desktop:
   - Desktop server must be running (note: the port is user-configurable; this
     code default is `3030`; `scripts/maestro-pair.sh` assumes this dev setup's
     **5697** — pass the real one).
   - `test-media/` should be added as a desktop library folder and scanned.
   - Pairing: either read a code off the desktop Pair screen, OR (debug builds)
     pair autonomously with `scripts/maestro-pair.sh <serial> [device-server]`,
     which fetches a code and certificate fingerprint from the loopback-only
     `GET /api/v1/auth/pair-code` endpoint and runs flow `166` (this clears the
     app's data). Once paired, server-backed flows relaunch into the library with
     `clearState: false` — no code needed per run.
7. After adding a flow, update:
   - `mobile/android/maestro/README.md`
   - `docs/testing/e2e-android.md`
   - `docs/testing/e2e-flow-catalog.md`

## Flow Placement

Use `mobile/android/maestro/` for flows that need a real desktop server or a paired app state.

Use `mobile/android/tunnelwand-stream/.maestro/` for backend-free UI smokes, such as onboarding. The auth graph and Connect Hub cannot be reached from a fresh install any more.

Use `mobile/android/tunnelwand-stream/.maestro-optional/` for flows that launch nondeterministic external UI, such as the system folder picker.

## Naming

Flows in `mobile/android/maestro/` use numeric prefixes (there are gaps):

- `00`–`43`: smokes, regressions and core library/player journeys.
- `44`–`64`: connection/pairing.
- `65`–`78`: onboarding and auth (`67`–`75`, `77`, `78` are stale).
- `79`–`100`: library/search/player/audio.
- `101`–`124`: favorites, clips, downloads, Watch Together, chat, notifications, audit log.
- `131`–`147`: settings/lifecycle/accessibility.
- `160`–`168`: multi-device and coverage-audit flows.

Number a new flow after the highest one in its group. The planned names in
`docs/testing/e2e-flow-catalog.md` do not match the file numbers.

Chat and Notifications flows cannot pass while `FeatureFlags.CHAT_ENABLED` /
`NOTIFICATIONS_ENABLED` are `false`; see the stale list in
`mobile/android/maestro/README.md`.

Keep the filename action-oriented, for example:

- `12-settings-recovery-storage.yaml`
- `55-library-offline-error-retry.yaml`
- `107-chat-send-success.yaml`

## Maestro Style Rules

- Start with `appId: com.tunnelwand`.
- Include `env:` keys for required values, such as `PAIRING_CODE` and `RECENT_SERVER`.
- Use `launchApp` with `clearState: true` only for flows that require a fresh install state.
- Use `clearState: false` when the flow depends on previous pairing or saved server state.
- Always wait for animations after major navigation:
  ```yaml
  - waitForAnimationToEnd
  ```
- Prefer `extendedWaitUntil` for server-backed screens:
  ```yaml
  - extendedWaitUntil:
      visible: "Desktop Library"
      timeout: 15000
  ```
- Use soft conditionals for variable starts:
  ```yaml
  - runFlow:
      when:
        visible: "Get Started"
      commands:
        - tapOn: "Get Started"
  ```
- Prefer visible text. Use IDs only when reliable test tags/content descriptions exist.
- Avoid brittle row-index taps when a stable visible label exists.
- If row-index taps are unavoidable, leave a short comment explaining the list structure.
- Assert success and failure states explicitly.
- For destructive flows, test both cancel and confirm in separate YAMLs.

## Verified gotchas (this codebase)

Hard rules confirmed by running the suite on real emulators — ignore at your peril:

- **Text is a FULL-string regex match.** `tapOn: "Home"` only matches a node
  whose *entire* text is `Home`. Partial text fails (e.g. tapping `"I agree to the"`
  on the consent label `"I agree to the Terms of Service"` → not found). For a
  substring, anchor it: `text: ".*\\.(mp4|mkv|webm|mov)$"`.
- **`id:` needs `testTagsAsResourceId`.** Compose `testTag`s are invisible to
  Maestro's `id:` unless `Modifier.semantics { testTagsAsResourceId = true }` is
  set at the app root — it now is, in `MainActivity` (import is
  `androidx.compose.ui.semantics.testTagsAsResourceId`, NOT `...platform`). Today
  the bottom-nav items carry `nav_home`, `nav_library`, `nav_watch`,
  `nav_settings`, `nav_more`, and a few screens have their own (for example
  `privacy_terms_checkbox`, `notifications_clear_all`). Search for `testTag(` and
  add one before using a new `id:`.
- **contentDescription is matched by `text:`, not `id:`.** Player controls
  (`Back`, `More options`, `Pause`/`Play`, `Forward 10s`, `Rewind 10s`) and icon
  buttons are reached via `text:`/`tapOn: "Back"`.
- **Duplicate visible text → use a tag.** "Home" appears twice (file-browser
  breadcrumb root + bottom nav); tap the tab with `id: "nav_home"`. `index:` is
  context-fragile (the breadcrumb isn't present on every screen) — avoid it.
- **No screen coordinates.** `point:`/percentage taps break across devices.
  Verified device-independent on a 1080×2400 phone and a 2560×1600 tablet using
  only tags + text.
- **Player controls show on open; the center is Play/Pause.** Don't tap
  `50%,50%` to "reveal controls" — it toggles playback. Just
  `extendedWaitUntil { visible: "More options" }`.
- **File list keeps its scroll position across Back.** When opening several
  files with `scrollUntilVisible(DOWN)`, visit them in ascending name order.
- **Manual-connect "Pairing Code" field can sit under the keyboard.** After
  typing the server URL: `hideKeyboard` then `scrollUntilVisible` the field.
- **`inputText` cannot type unicode/emoji at all.** Maestro 2.5.1 rejects any
  non-ASCII text outright ("Unicode character input is not supported...
  Please use ASCII characters" —
  github.com/mobile-dev-inc/maestro/issues/146) before it even reaches the
  app. There is no `pasteText` command in this version to route text through
  the clipboard instead. Plan unicode-content flows (long/emoji/RTL/CJK
  messages, etc.) around this: test the send/render mechanics with a long
  ASCII string, and document the unicode gap as a tool limitation rather
  than skipping the scenario or claiming it passed.
- **A tap right after a state-changing action can silently no-op on some
  elements — verify, don't assume `waitForAnimationToEnd` covers it.** If a
  tap "completes" in the log but nothing visibly changes, don't rewrite it
  as `pressKey: Back` to paper over it — that hides a real, reproducible
  interaction bug. Isolate with a minimal before/after script (does the same
  tap work without the preceding action?), and check the live element
  bounds with `uiautomator dump` before assuming it's a Maestro timing
  quirk — it may be a real, unhittable dead zone.
  **Case study (tracked bug #25, independently duplicated as #40, now
  fixed)**: on the Chat conversation screen, `tapOn: "Back"` reliably failed
  to navigate when it was the very next step after tapping "Send", even
  with `waitForAnimationToEnd` in between — but the identical tap worked
  fine before any Send, and a raw `adb shell input tap <x> <y>` at the same
  coordinates worked once the keyboard had closed. Root cause (confirmed via
  `uiautomator dump`, not assumed): Send cleared the input text but never
  released focus from the message field or hid the soft keyboard; with the
  IME still logically open, the app's root Scaffold's `WindowInsets.safeDrawing`
  content padding (which includes the IME inset) squeezed the chat screen's
  `TwTopAppBar`/Back button down to a measured `[0,0][0,0]` bounds for as
  long as the keyboard stayed up — a real dead zone, not a transient race.
  Fixed by having the Send button clear focus and hide the keyboard
  alongside the send call in `ChatConversationScreen.kt`. See
  `116-chat-long-unicode-message.yaml`'s header for the full writeup.
- **`tapOn` matches the contentDescription-bearing node, not necessarily its
  clickable ancestor.** `maestro hierarchy` can show `"clickable": "false"`
  on the exact node a `text:`/`id:` selector matches (e.g. an `Icon` inside
  an `IconButton`), with the real `clickable: true` one level up. Usually
  harmless (Maestro taps by the node's screen coordinates, which still land
  inside the clickable parent) — but when a tap mysteriously doesn't fire,
  dump the hierarchy (`maestro hierarchy` or `maestro --device <id>
  hierarchy`) and check both the matched node AND its ancestors before
  assuming the flow's selector is wrong.
- **A flow's `env:` block default beats `--env` on the command line — the
  opposite of normal precedence.** Verified by dumping a run's
  `commands-*.json` (`~/.maestro/tests/<run-id>/`): Maestro emits a
  `defineVariablesCommand` for `--env` first, then ANOTHER one for the
  flow's own `env:` defaults, which overwrites it. A flow that declares
  `env: { ROLE: "creator" }` will ALWAYS use `"creator"`, silently ignoring
  `--env ROLE=joiner`. For any variable a caller needs to actually override
  per-run (multi-role/multi-device flows, parameterized fixtures), do NOT
  declare it in the `env:` block at all — document the required `--env` in
  a comment instead. Reserve `env:` defaults for values that are genuinely
  fine to never override.
- **`{ text: "X", checked: true }` does not match a switch/checkbox row
  whose label is "X".** Verified via `maestro hierarchy`: components like
  `TwListItemToggle` render the title `Text` and the `Switch` as separate
  sibling semantics nodes — the title node's own `checked` attribute is
  always `false`. Use a relative selector instead:
  `{ checked: true, rightOf: "X" }` (or `id:` if the switch itself has a
  `testTag`).
- **`MainActivity` has no `android:launchMode` (defaults to `standard`).**
  Verified via `adb shell pidof` and a raw `adb shell am start`: relaunching
  via the launcher intent — which is exactly what `launchApp` does, and
  what a real user re-tapping the home-screen icon (instead of using
  Recents) does — creates a NEW Activity instance on top of the task rather
  than resuming the existing one. The OS process can stay alive (same PID)
  and it still loses all in-app navigation/player state, because
  `rememberNavController()` remounts fresh. `pressKey: Home` +
  `launchApp: { clearState: false }` is therefore NOT a reliable way to
  test "background then resume" — it reliably reproduces "cold-ish
  relaunch" instead. Write flows to assert the ACTUAL (relaunch) behavior,
  not the originally-assumed "resumes where you left off" one, unless you
  independently verify resume-via-Recents separately.
- **Tapping a second unlabeled `TwTextField` (placeholder-only, no `label`)
  immediately after `inputText` on a sibling field can silently miss.**
  Verified live and reproduced repeatedly on an API 36 emulator building
  `166-onboarding-first-run-pair.yaml`: `ManualIPScreen`'s two fields have
  no `label`, only a `placeholder`, so they must be focused via `tapOn:
  "<placeholder text>"`. Doing `inputText` on field 1 then immediately
  `tapOn: "<field 2 placeholder>"` with no wait in between (with or without
  an intervening `hideKeyboard`) makes the second tap land nowhere — the
  field stays empty and any button relying on it (e.g. a "Connect" that
  validates the second field) then fails or shows a validation error,
  with no error surfaced by Maestro itself (the tap step still reports
  `COMPLETED`). Insert a `waitForAnimationToEnd` between the two fields.
  This is a different failure mode from the labeled-field case (`49`–`54`'s
  `tapOn: "Server URL"` against a real `label`), which doesn't need the
  extra wait.

### Running on a physical ColorOS device (OPPO/OnePlus/realme)

Maestro auto-installs its driver via a *streamed* install, which ColorOS blocks
(`io.grpc.StatusRuntimeException: UNAVAILABLE` / `tcp:7001 closed`; driver
package absent). Use an **emulator**, or USB with **"Install via USB"** enabled.
The app itself installs via `adb push … /data/local/tmp && adb shell pm install -r -t`.

## Selector Patterns

Compose exposes `enabled`, `checked`, `selected`, and `focused` through its semantics tree, so target elements by state instead of guessing position.

> Note: the `id:` examples below are illustrative; tags such as `player-play`,
> `favorite-toggle` or `search-input` do not exist in the app.
> Most screens have none yet — add the tag first (and `testTagsAsResourceId` is
> already enabled app-wide). Until then, prefer `text:` selectors.

### State selectors

```yaml
# Only tap play once the control is enabled (player ready)
- tapOn:
    id: "player-play"
    enabled: true

# Assert a favorite toggle is on
- assertVisible:
    id: "favorite-toggle"
    checked: true

# Confirm the Library tab is the active tab
- assertVisible:
    text: "Library"
    selected: true

# Wait for the search field to take focus
- extendedWaitUntil:
    visible:
      id: "search-input"
      focused: true
    timeout: 3000
```

| Property | Values | TunnelWand use |
|---|---|---|
| `enabled` | true/false | Play/pause and pairing buttons that disable until ready |
| `checked` | true/false | Favorite toggles, settings switches |
| `selected` | true/false | Bottom-nav tabs, segmented controls |
| `focused` | true/false | Search and pairing-code inputs |

### Relative position selectors (preferred over row-index)

When a label is not unique, anchor it to a nearby stable element instead of tapping a list index:

```yaml
# A "Play" next to a specific clip title
- tapOn:
    text: "Play"
    below: "Big Buck Bunny"

# A control inside a known card
- tapOn:
    text: "Remove"
    childOf:
      id: "library-item-42"

# A row identified by the text it contains
- tapOn:
    containsDescendants:
      - "Big Buck Bunny"
      - "1080p"
```

| Selector | Meaning |
|---|---|
| `below:` / `above:` | Positioned below/above the reference |
| `leftOf:` / `rightOf:` | Positioned to the side of the reference |
| `childOf:` | Direct child of the referenced parent |
| `containsChild:` | Contains a direct child matching the reference |
| `containsDescendants:` | Contains all listed descendants |

Use these to replace brittle row-index taps. Only fall back to an index when no stable anchor exists, and leave a comment per the style rules.

## Reusable Sub-Flows

Repeated setup (pairing, library-scan wait, navigation) belongs in a shared sub-flow under a `flows/` folder, called with `runFlow: file:`.

```
mobile/android/maestro/
├── flows/                          # proposed; does not exist yet
│   ├── pair-and-open-library.yaml
│   └── open-first-clip.yaml
├── 01-pair-browse-play-clip.yaml
└── 05-player-play-pause-seek.yaml
```

```yaml
# Reuse pairing setup
- runFlow:
    file: flows/pair-and-open-library.yaml

# Conditionally reuse only when needed
- runFlow:
    when:
      visible: "Get Started"
    file: flows/onboarding-dismiss.yaml
```

Declare `env:` keys (`PAIRING_CODE`, `RECENT_SERVER`) in the parent flow; sub-flows inherit them.

> No `flows/` folder exists today. The current `02`–`13` flows instead **inline** a short launch-and-wait
> preamble (`launchApp { clearState: false }` → `extendedWaitUntil "Desktop
> Library"`) so each runs standalone via `maestro test <file>` and relies on the
> device already being paired. Either approach is fine; prefer a sub-flow once
> the preamble grows beyond a few lines.

## Optimistic UI Timeouts

UI that updates before the server confirms (favorites, recently-played) should be asserted with short timeouts, so a slow assertion signals a real regression instead of network lag:

| Change | Timeout |
|---|---|
| Toggle/button state flips | < 3s |
| List item appears/disappears | < 5s |

```yaml
- tapOn:
    id: "favorite-toggle"
- extendedWaitUntil:
    visible:
      id: "favorite-toggle"
      checked: true
    timeout: 3000
```

## GraalJS Scripting Limits

Maestro `runScript`/`evalScript` run on GraalJS, not Node:

- No `async`/`await`, no `fetch()`. Use `http.get()` / `http.post()` and `json(response.body)`.
- Declare variables with `var`.
- Export to the flow with `output.NAME`, then read `${NAME}` in YAML.

## Common Commands

Install/debug APK:
```bash
cd mobile/android/tunnelwand-stream
./gradlew installDebug
```

List devices:
```bash
adb devices
```

Run one canonical flow:
```bash
maestro test mobile/android/maestro/00-onboarding-smoke.yaml
```

Run server-backed happy path:
```bash
maestro test \
  --env PAIRING_CODE=123456 \
  --env RECENT_SERVER=192.168.0.192:3030 \
  mobile/android/maestro/01-pair-browse-play-clip.yaml
```

Run component smokes:
```bash
maestro test mobile/android/tunnelwand-stream/.maestro/
```

Collect logs during a failing flow:
```bash
adb logcat | rg 'TunnelWand|AndroidRuntime|ExoPlayer|OkHttp|Maestro'
```

## Debugging Checklist

- Confirm `adb devices` shows exactly the intended target.
- Confirm the app is installed with package `com.tunnelwand`.
- Confirm the desktop server is running and reachable from the Android device.
- Confirm `RECENT_SERVER` matches the desktop host and port.
- Confirm the pairing code is fresh; codes expire quickly.
- Confirm `test-media/` is scanned before library/player flows.
- Check Maestro screenshots under `~/.maestro/tests/<run-id>/`.
- Use `adb logcat` for crashes, network errors, ExoPlayer failures, and permission issues.
- If a selector fails, inspect whether copy changed or whether the screen is behind onboarding/auth/connection state.
- If a flow is flaky, add waits for visible screen anchors rather than fixed sleeps.

## Common Failure Modes

| Symptom | Likely cause | Fix |
|---|---|---|
| Permission dialog blocks the flow | System dialog not dismissed | `- tapOn: { text: "Allow", optional: true }` |
| "Element not found" right after a tap | A native dialog is on top | Dismiss it first with an `optional: true` tap |
| "Assertion is false" on a visible-looking screen | Element not rendered yet | Raise the timeout or confirm the test tag exists |
| Flow passes but nothing happened | `optional: true` on a required step | Reserve `optional` for genuinely optional steps |
| `runScript` output empty | Used `fetch()` | Use `http.get()` and `json()` |
| "Unable to locate Java Runtime" | Java not on PATH | Point `JAVA_HOME` at a JDK 17 |

## Regression Rules

When fixing an Android UI bug:

1. Add a Maestro flow that fails before the fix.
2. Keep it focused on that regression.
3. Name it after the behavior, not the implementation.
4. Update `docs/testing/e2e-flow-catalog.md` and mark the flow as implemented.
5. Add any adb-assisted recipe when Maestro cannot observe the system surface, such as Picture-in-Picture.

## Known Limits

- Maestro cannot reliably assert decoded video frames by itself.
- Maestro cannot fully inspect system Picture-in-Picture overlays.
- External account picker flows are nondeterministic and belong in `.maestro-optional/`.
- Multi-device tests need explicit device serial handling and may need shell scripts around Maestro.

