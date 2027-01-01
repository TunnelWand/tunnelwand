# Google Play compliance checklist

Everything Play Console asks for before a TunnelWand Android release, with the answer for this app and where it lives. Last reviewed 2027-01-01 against `targetSdk = 36`, `applicationId = com.tunnelwand`.

Accounts are disabled in this release (`ACCOUNTS_ENABLED = false` in `core/model`, `com.tunnelwand.navigation`). The answers below assume that. Redo the data safety, account deletion and privacy policy sections before turning accounts on.

The APK nevertheless contains Google's sign-in libraries (`androidx.credentials`, `credentials-play-services-auth`, `googleid`) for the Google sign-in that is built but unreachable. They add `USE_BIOMETRIC` and `USE_FINGERPRINT` to the merged manifest (install-time, no prompt). Nothing in the app calls them while accounts are disabled, so the answers below are unchanged. Their data disclosures have not been reviewed: do that before turning accounts on.

## Status

| Requirement | Status | Where |
|---|---|---|
| Privacy policy URL | Live; one sentence is wrong | `web/tunnelwand.com/frontend/privacy.html` → https://tunnelwand.com/privacy (checked 2027-01-01). It still says the device ID is the Android ID, see [Privacy policy corrections](#privacy-policy-corrections) |
| Privacy policy reachable in-app | Done | Settings › Privacy policy opens https://tunnelwand.com/privacy |
| Privacy policy accuracy | **Fix before release** | Checked against the Android code on 2026-12-31; see [Privacy policy corrections](#privacy-policy-corrections) |
| Terms of Service | Done | `terms.html` → https://tunnelwand.com/terms (Settings row links here) |
| Open source licenses page | Done (live) | `licenses.html` → https://tunnelwand.com/licenses (Settings row links here) |
| Account deletion web URL | Not required | The app offers no account creation while `ACCOUNTS_ENABLED = false`. Becomes required again when accounts return. `DELETE /api/v1/me` (password re-check, or a fresh Google sign-in) exists in the account backend, and `delete-account.html` offers deletion by email request; an in-app delete action still needs building. The backend then holds email, username, password hash and/or Google account identifier, and per-session IP address and platform, and its server logs keep IP addresses and account IDs with no set retention period, also after deletion: declare these, and Google sign-in, in the data safety form and privacy policy. Set a log retention period and state it on both pages |
| Data safety form | Answers below | Play Console › App content › Data safety |
| Permissions declaration | Answers below | Play Console › App content › Sensitive permissions (none require a declaration form today) |
| Foreground service types declaration | Required for targetSdk 34+ | Play Console › App content › Foreground service permissions. Only type: `mediaPlayback`. Provide a video of background playback |
| Target API level | OK | targetSdk 36. Required for new apps and updates since 31 Aug 2026 |
| Content rating questionnaire | To do | IARC: no user-generated content shared publicly, no violence, no gambling. Expect "Everyone" |
| Ads | None | Declare "No ads" |
| Government / news / financial app flags | No | Declare none |
| App access instructions for review | To do | Reviewers cannot pair with a desktop. Provide a demo video and a note that pairing requires the desktop app on the same Wi-Fi. No sign-in is needed |
| Unused permissions | Done | `MODIFY_AUDIO_SETTINGS` and `FOREGROUND_SERVICE_DATA_SYNC` removed |
| `allowBackup` | Done | `false`, with backup rules |
| Release signing / Play App Signing | To do (enrollment) | Signing config reads a file outside the repo. Enroll on first upload; keep the upload key in a password manager, not in the repo |
| App bundle | To do (first upload by hand) | Upload `.aab`, not `.apk`. `./gradlew bundleRelease`. Later internal testing uploads: [`play-internal-testing.md`](play-internal-testing.md) |
| Store listing assets | To do | Icon 512×512, feature graphic 1024×500, at least 2 phone screenshots per form factor, short description ≤80 chars, full description ≤4000 chars. No "coming soon" features, and no accounts or sync, in the listing |

## Data safety form answers

The app sends nothing to a TunnelWand server. It does ship Google's ML Kit barcode scanner (`com.google.mlkit:barcode-scanning`, QR pairing), and Google's [ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure) (last updated 14 May 2025, checked 2026-12-10) says every ML Kit feature collects diagnostic and usage data. SDK collection counts as collection by the app, so the form cannot say "no data collected".

**Does your app collect or share any of the required user data types?** Yes (ML Kit only).

The mapping of ML Kit's items onto Play's categories is our reading, not Google's; confirm it when filling in the form.

| Data type | What ML Kit sends | Collected | Shared | Required or optional | Purpose |
|---|---|---|---|---|---|
| App info and performance › Diagnostics | Device manufacturer, model, OS version and build, ML accelerators; package name and app version; latency; API configuration (image format, resolution); input/output size; feature version; error codes | Yes | No | Required (no off switch in the app) | Analytics |
| App activity › App interactions | Event type (feature initialisation, model download, detection, resource release) | Yes | No | Required | Analytics |
| Device or other IDs | Per-installation identifiers, which Google says are not intended to identify a user or device | Yes | No | Required | Analytics |

ML Kit states that this data is encrypted in transit (HTTPS) and is not transferred to third parties. Camera frames are processed on the device.

Everything else is "No", including personal info (no accounts), photos and videos (QR frames are not stored or sent; streamed videos come from the user's own computer), and app activity such as watch history (stored on the user's devices only). Paired-device records are exchanged only between the user's own devices.

**Security practices:** Data is encrypted in transit: Yes. Account creation: the app does not allow users to create an account. Way for users to request data deletion: No (we hold no user data to delete). Independent security review: No.

The document scanner module (`feature/scan`) uses a Play services ML Kit library but is not a dependency of `:app`, so it does not ship in `com.tunnelwand` (it is in the separate `:app-files` app, `com.tunnelwand.files`, which this checklist does not cover). If it is added to `:app`, or analytics or crash reporting is added, redo this form.

## Permissions rationale (for the review notes and the in-app Permissions screen)

| Permission | Why | When requested |
|---|---|---|
| CAMERA | Scan the pairing QR code | When the scan screen opens |
| POST_NOTIFICATIONS | Playback controls | When the user first starts a download or turns on background audio |
| FOREGROUND_SERVICE, FOREGROUND_SERVICE_MEDIA_PLAYBACK | Keep audio and video playing in the background | Install-time, normal |
| INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE | Reach the desktop on the local network and detect reachability | Install-time, normal |
| USE_BIOMETRIC, USE_FINGERPRINT | Declared by the bundled sign-in library; unused | Never |

Downloads run inside the app process with no foreground service and post no notification of their own.

## Privacy policy corrections

`privacy.html` and `delete-account.html` were corrected on 2026-12-10 (accounts not offered, ML Kit diagnostics, permissions) and on 2026-12-11 (account server logs). `terms.html` and `index.html` were updated to match. The site is hosted as Cloudflare Workers static assets (`web/tunnelwand.com/cloudflare.config.ts`) and is live.

On 2026-12-31 `privacy.html` gained what the Android app sends to the paired computer (including the device ID), what stays after uninstalling, how to refuse permissions, and beta sign-ups. The device ID goes only to the user's own computer, so the data safety answers above are unchanged. Since then the website's beta form stores sign-ups on the account server; `privacy.html` says so. This is website data, not collected by the app.

Later the same day the app stopped using `ANDROID_ID`: the device ID is now a random per-install value, sent with a per-install secret, both only to the user's own computer. **`privacy.html` still says the ID is the Android ID and needs that sentence corrected.**

Fixed in the app on 2026-12-31 (not yet built or tested on a device): the onboarding privacy summary now mentions the data Google's code scanner sends, and Settings › Feedback now opens an email to support@tunnelwand.com.

## Looking ahead

Android 16's local network protection is opt-in at targetSdk 36 and does not affect this release. Google plans to enforce it in a later release; the app will then need a runtime permission to reach the desktop.

## Before turning accounts on

Besides the items above:

- Register an Android OAuth client for the Play App Signing certificate, as well as the upload and debug ones ([`account-setup.md`](../guides/account-setup.md#google-sign-in)). Without it Google sign-in fails in every build installed from Play.
- Publish the Google OAuth consent screen (it starts in *Testing*).
- Describe Google sign-in in the Android section of the privacy policy.

## Before submitting

1. Correct the device ID sentence in `privacy.html` and redeploy (`npm run deploy` in `web/tunnelwand.com/`).
2. Make sure the contact mailbox in the published policy is monitored.
3. Enroll in Play App Signing with the first upload, then set up [`play-internal-testing.md`](play-internal-testing.md).
4. Record the background-playback foreground service video and the reviewer walkthrough video.
5. Replace `support@tunnelwand.com` on the site with a mailbox that is actually monitored, or set up forwarding.
