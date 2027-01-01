# TunnelWand — Android Reference

> Kotlin + Jetpack Compose | Last verified: 2027-01-01
>
> **For what's planned see `ROADMAP.md`. This doc describes the Android app as it exists in code today** — not what's aspirational.
>
> See also: [Architecture](../architecture.md) | [Desktop](desktop.md)

---

## What this app is today

A single Android client (`com.tunnelwand`, `versionName` 1.0.0, `versionCode` 2 locally; the release workflow sets a higher one) that pairs with a TunnelWand desktop server over the local network and acts as a media-library / player / chat / file-share / watch-together front-end. The Gradle build holds **two apps** over shared `core/*` and `feature/*` modules: `app` (this app) and `app-files` (TunnelWand Files, `com.tunnelwand.files`, a document scanner that pairs with the same desktop and uploads to it). This doc is about `app` unless it says otherwise.

---

## Tech stack

| Component       | Library                                | Version (`libs.versions.toml`) |
|-----------------|----------------------------------------|--------------------------------|
| Language        | Kotlin                                 | 2.1.0 / JVM 17                 |
| Build           | Android Gradle Plugin                  | 8.13.2                         |
| Min SDK         | 26 (Android 8.0)                       |                                |
| Target / Compile SDK | 36                                |                                |
| UI              | Jetpack Compose (BOM)                  | 2025.03.00                     |
| Navigation      | androidx.navigation.compose            | 2.9.0                          |
| DI              | Hilt + KSP                             | Hilt 2.54                      |
| HTTP            | Retrofit + OkHttp + logging interceptor| Retrofit 2.11.0, OkHttp 4.12.0 |
| Video player    | Media3 (ExoPlayer)                     | 1.6.0                          |
| Database        | Room + KSP                             | 2.7.0                          |
| Image loading   | Coil 3                                 | 3.0.4                          |
| Camera / QR     | CameraX + ML Kit barcode               | CameraX 1.4.2, MLKit 17.3.0    |
| Serialization   | kotlinx.serialization (JSON)           | 1.7.3                          |
| Preferences     | DataStore                              | 1.1.1                          |
| Splash          | androidx.core.splashscreen             | 1.0.1                          |
| Logging         | Timber                                 | 5.0.1                          |
| Document scanner (`feature/scan`) | Play services ML Kit document scanner | 16.0.0-beta1 |
| Google sign-in  | androidx.credentials (+ play-services-auth), googleid | 1.6.0, 1.2.0 |

Playback is Media3/ExoPlayer over HTTP range requests. Cast is deferred to v1.1.

---

## Architecture: ports and adapters

```
 feature/* ViewModels and services        core/data, network, database, datastore
        (driving adapters)                         (driven adapters)
                 │                                           │
                 ▼                                           ▼
               core/domain: ports + use cases  ◄─────────────┘
               core/model, core/common
```

- **`core/domain`** is the inside of the hexagon, plain Kotlin with no Android, Retrofit, Room or DataStore types.
  - `port/`: what the app needs from outside (`VideoRepository`, `SessionTokens`, `PlaybackSync`, `PairingQrDecoder`, …).
  - `usecase/`: only where there is real logic: `ResolveStartPositionUseCase`, `ResolvePlaybackSourceUseCase`, `RenameDeviceUseCase`. A ViewModel that only forwards calls uses the port directly.
  - `rule/`: pure rules (`PlaybackPosition.kt`, `ClipRange.kt`).
- **Adapters** implement ports. In `core/data/adapter/` they are named `<Port>Adapter`. A technology class in `core/network` that already fits a port implements it directly (`TokenManager : SessionTokens`, `DeviceIdentity : DeviceIdProvider`, `SyncPlaybackClient : PlaybackSync`). Hilt bindings sit beside them (`DataModule`, `NetworkPortsModule`).
- **Features** depend on `core/domain`, `model`, `common`, `ui` and `designsystem` only.
- **`app` and `app-files`** are the only modules that see both sides; Hilt wires them there.

`./gradlew checkArchitecture` (`gradle/architecture.gradle.kts`, also run by `check` and every `testDebugUnitTest`) fails on a dependency that breaks these rules, including a framework library in `domain`, `model` or `common`. Those three are JVM modules, so `./gradlew test` runs their tests and Android lint does not cover them.

Known exceptions: the media services take the pinned `OkHttpClient`, and Google sign-in uses Credential Manager inside `feature/auth`.

## Module layout

Defined in `mobile/android/tunnelwand-stream/settings.gradle.kts`:

```
mobile/android/tunnelwand-stream/
├── app/                     # @HiltAndroidApp host, MainActivity, NavHost, proguard-rules.pro
├── app-files/               # TunnelWand Files: onboarding + document library + scan
├── gradle/                  # libs.versions.toml, architecture.gradle.kts (dependency rules)
├── scripts/                 # check_r8_release.py (checks the minified release build; run by CI)
│
├── core/
│   ├── model/               # Domain models + nav Routes.kt (pure Kotlin)
│   ├── common/              # Result, runCatchingCancellable, PairingCode, ServerAddress, CertificateFingerprint (pure Kotlin)
│   ├── domain/              # Ports, use cases, rules (pure Kotlin)
│   ├── data/                # Port adapters, OfflineDownloadManager, DesktopTokenRefresher, DataModule
│   ├── database/            # Room DB (TunnelWandDatabase v3) + DAOs + entities
│   ├── datastore/           # PreferencesManager (DataStore)
│   ├── network/             # Retrofit APIs, DTOs, safeApiCall, TokenManager, WebSocketManager
│   ├── designsystem/        # M3 components, theme (light palette: light grey, near-black ink, copper; Outfit font in res/font), icons
│   ├── ui/                  # Shared composables (FileIcon, Shimmer, KeepScreenOn, ResizeForKeyboard, ErrorScreen, ThumbnailImage, VideoPipController, rememberNotificationPermissionRequester, CertificateFingerprintField)
│
└── feature/
    ├── audio/               # AudioPlayerScreen + AudioViewModel
    ├── auditlog/            # AuditLogScreen + AuditLogViewModel
    ├── auth/                # SignIn / CreateAccount / ForgotPassword
    ├── chat/                # ChatListScreen + ChatConversationScreen (REST-backed; entry points hidden)
    ├── clips/               # ClipsListScreen ("My Clips": list + delete); in-player clip creation lives in feature/player (ClipMakerPanel/PlayerViewModel)
    ├── connection/          # ConnectHub, ServerManagement, ConnectionError + dialogs/sheets
    ├── documents/           # DocumentLibraryScreen (app-files only)
    ├── downloads/           # DownloadsScreen (on-device offline downloads, Room-backed)
    ├── files/               # FileBrowser + Search + list/breadcrumb components
    ├── home/                # Home + RecentlyPlayed + Favorites
    ├── notifications/       # NotificationsScreen (REST-backed; entry points hidden)
    ├── onboarding/          # 5 routed screens: Welcome, PrivacyTerms, Permissions, QRScanner (install guidance folded in), ManualIP
    ├── player/              # VideoPlayerScreen + 9 sub-screens (info/subs/playback/chapters/queue/eq/sleep/bookmarks/share)
    ├── scan/                # ScanScreen: ML Kit document scan + upload (app-files only)
    ├── settings/            # SettingsScreen, StorageScreen, AboutScreen, FeedbackScreen
    └── watchtogether/       # WatchTogetherLobby + WatchTogetherActive + WatchSessionBar (real SyncPlayApi)
```

---

## Entry points

- `app/src/main/java/com/tunnelwand/TunnelWandApp.kt` — `@HiltAndroidApp`, plants Timber in debug builds.
- `app/src/main/java/com/tunnelwand/MainActivity.kt` — single Activity, installs splash, hosts `TunnelWandNavHost`.
- `app/src/main/java/com/tunnelwand/navigation/TunnelWandNavHost.kt` — Compose `NavHost`, bottom-nav Scaffold, registers all feature graphs.
- `app/src/main/java/com/tunnelwand/navigation/StartupViewModel.kt` — resolves the first destination from local state only (`hasCompletedOnboarding` + whether a paired server row exists), via `core/common`'s `resolveStartDestination`; verifies reachability separately, in the background, after the app has already navigated.
- `app/src/main/java/com/tunnelwand/navigation/TopLevelDestination.kt` — bottom-nav entries.
- `app/src/main/java/com/tunnelwand/testsupport/ServerDaoEntryPoint.kt` — test-support-only
  `@EntryPoint` exposing the real `ServerDao` singleton to `app/src/androidTest` (`SettingsRepositoryEntryPoint.kt` beside it does the same for `SettingsRepository`). Lives in
  `main` (not `androidTest`) because Hilt `@EntryPoint`s are only woven into the Dagger
  component of the build variant they're compiled against; has no effect on runtime app
  behavior. See `docs/testing/e2e-android.md` §1 for what uses it.

---

## Navigation

Type-safe routes (Kotlin `@Serializable` data classes/objects) defined in `core/model/src/main/java/com/tunnelwand/navigation/Routes.kt`.

### Top-level (bottom nav)

| Tab | Route | Label |
|---|---|---|
| HOME | `HomeRoute` | Home |
| SAVED | `DownloadsRoute` | Saved |
| MESSAGES | `ChatListRoute` | Messages (shown only when `FeatureFlags.CHAT_ENABLED`) |
| SETTINGS | `SettingsRoute` | Settings |

Each tab carries the test tag `nav_<label>` (`nav_home`, `nav_saved`, …). The file browser is opened from the Home tiles; Watch together and Your computers are rows at the top of Settings. Notifications appears there only when `FeatureFlags.NOTIFICATIONS_ENABLED`. Both flags are `false`.

### Feature graphs registered in `TunnelWandNavHost`

`onboardingGraph`, `authGraph`, `connectionGraph`, `homeGraph`, `filesGraph`, `playerGraph`, `audioGraph`, `settingsGraph`, `downloadsGraph`, `watchTogetherGraph`, `chatGraph`, `clipsGraph`, `notificationsGraph`, `auditLogGraph`, plus the standalone `ConnectionQrScannerRoute` composable. `app-files` uses `onboardingGraph`, `documentsGraph` and `scanGraph` (`TunnelWandFilesNavHost`).

### Routes by feature

| Feature       | Routes |
|---------------|--------|
| Onboarding    | `OnboardingGraph` → `WelcomeRoute`, `PrivacyTermsRoute`, `PermissionsRoute`, `QRScannerRoute`, `ManualIPRoute` |
| Auth          | `AuthGraph` → `SignInRoute`, `CreateAccountRoute`, `ForgotPasswordRoute` |
| Connection    | `ConnectionGraph` → `ConnectHubRoute`, `ConnectionQrScannerRoute`, `ServerManagementRoute`, `ConnectionErrorRoute`, plus deep-link stubs (`ServerOptionsRoute`, `EditServerNameRoute`, `DeleteServerRoute`) handled inline as dialogs/sheets |
| Home          | `HomeRoute`, `RecentlyPlayedRoute`, `FavoritesRoute`, `UserProfileRoute` (`UserProfileScreen`: account details + Sign Out, or "Not signed in" + Sign In CTA) |
| Files         | `FileBrowserRoute(path, pickForSessionId?)`, `SearchRoute` |
| Player        | `PlayerRoute(videoPath, startPositionMs, watchTogetherSessionId?)`, `VideoInfoRoute`, `SubtitlesRoute`, `PlaybackSettingsRoute`, `ChaptersRoute`, `PlaylistQueueRoute`, `EqualizerRoute`, `SleepTimerRoute`, `BookmarksRoute`, `ShareRoute` (all reachable from `PlayerTopBar`'s overflow menu) |
| Audio         | `AudioPlayerRoute(path)` (its equalizer button opens `playerGraph`'s `EqualizerRoute`) |
| Clips         | `ClipsListRoute` (`ClipsListScreen` "My Clips": list + delete, reached from Settings → TOOLS) |
| Watch Together| `WatchTogetherLobbyRoute`, `WatchTogetherActiveRoute(sessionId)` |
| Chat          | `ChatListRoute`, `ChatConversationRoute(chatId)` |
| Downloads     | `DownloadsRoute` |
| Notifications | `NotificationsRoute` |
| Audit Log     | `AuditLogRoute` |
| Documents / Scan (`app-files`) | `DocumentLibraryRoute`, `ScanRoute` |
| Settings      | `SettingsRoute`, `StorageRoute`, `AboutRoute`, `FeedbackRoute` (reached via dedicated rows in the ABOUT section; the Privacy policy row opens the hosted page, not a route) |
| (Defined but unused) | `RemoteControlRoute`, `ScreencastRoute`, `AuditLogGraph` — declared in `Routes.kt` but nothing registers them |

---

## Startup flow

`StartupViewModel` combines `SettingsRepository.hasCompletedOnboarding` with `ServerRepository.observeActiveServer()` and decides the initial destination from that local state alone — **no network call blocks the first frame**. The decision itself is `core/common`'s shared `resolveStartDestination(hasPairedServer, hasCompletedOnboarding)`, returning a `StartDestination` (`Home` / `ConnectHub` / `Onboarding`):

1. A paired server row exists → `Home` (= `HomeRoute`, the bottom nav's first tab), optimistically — reachability is not checked yet.
2. Else if onboarding is complete → `ConnectHub` (`ConnectionGraph`).
3. Else → `Onboarding` (`OnboardingGraph`).

Once the app has navigated, `StartupViewModel.verifyActiveServerInBackground()` pings the paired server with `checkServerHealth(...)` in the background. On failure it emits `desktopUnreachable`, which `TunnelWandNavHost` surfaces as a dismissible "Desktop unreachable" snackbar on whatever screen the user has already landed on — it never blocks or redirects navigation. It does **not** deactivate or forget the server: a desktop that is off for a moment is still the one the user paired with, so the next launch opens Home again. Home shows the server as Offline (see Home below). Only an explicit "Disconnect" or "Delete server" removes it from active use.

`StartupViewModel` also exposes `tokenManager.sessionExpired`; `TunnelWandNavHost` collects this and pops back to `ConnectionGraph` on session expiry.

`resolveStartDestination` (in `core/common/src/main/java/com/tunnelwand/core/common/StartDestinationResolver.kt`) is the single place the "paired server → Home, else ConnectHub" decision lives; `feature/auth`'s `AuthNavigation.kt` (`authDestinationFor`, used by sign-in skip/success and account-creation) calls it too, with `hasCompletedOnboarding` fixed to `true` since onboarding is always already complete by the time an auth screen runs (there `Home` maps to `FileBrowserRoute()`).

---

## Network layer (`core/network`)

### Retrofit API interfaces (13)

In `core/network/src/main/java/com/tunnelwand/core/network/api/`:

`AccountApi`, `AuditLogApi`, `AuthApi`, `ChatApi`, `ClipsApi`, `DocumentApi`, `FavoritesApi`, `FileApi`, `HistoryApi`, `NotificationsApi`, `RecoveryApi`, `RefreshApi`, `SyncPlayApi`.

All are provided by `NetworkModule` (`core/network/.../di/NetworkModule.kt`).

### DTOs

In `core/network/.../dto/`: `AuditLogDtos`, `AuthDtos`, `ChatDtos`, `ClipDtos`, `DocumentDtos`, `FavoritesDtos`, `FileDtos`, `HistoryDtos`, `MediaDtos`, `NotificationDtos`, `RecoveryDtos`, `SyncPlayDtos`.

### TLS pinning

The desktop serves HTTPS with a self-signed certificate, so
`core:network` ships `CertificatePinStore` + `PinnedTrustManager`: trust comes
from the SHA-256 fingerprint scanned out of the pairing QR and nothing else
(the system trust store is deliberately not consulted, and an unset pin refuses
every connection). `BaseUrlProvider.setActiveServer(host, port, certSha256)`
sets the base URL and pin together so they cannot drift apart.
`CertificatePinStore.normalize` uses `core/common`'s `CertificateFingerprint`,
which accepts the fingerprint as typed or pasted (groups of four, spaces,
colons, dashes, zero-width characters, any case) but still requires exactly 64
hex digits after stripping. A wrong certificate throws
`CertificatePinMismatchException` and a missing pin throws
`NoCertificatePinException` (both `CertificateException`s). Neither message
contains a fingerprint; debug builds alone log the expected and presented
fingerprints (`TunnelWandTls`, via the trust manager's `onMismatch` hook).
Every pinned client is built with `pinCertificate(pinStore)`
(`core/network/.../CertificatePinning.kt`), which checks the pin three ways: the
trust manager on each full handshake, the hostname verifier after each
handshake (including a resumed TLS session, where the trust manager isn't
called), and `PinnedConnectionInterceptor`, a network interceptor that checks
the connection's certificate on **every request**. The last one matters because
OkHttp reuses a pooled connection without any handshake, so after the pin
changes a request could otherwise go out over a connection checked only against
the old pin. On a mismatch it sends nothing, closes that connection, drops idle
ones and throws `StalePinnedConnectionException` (an `IOException` whose cause
is the mismatch or missing-pin exception); `FreshConnectionRetryInterceptor`
retries once on a new connection, whose handshake checks the current pin. Each
pinned client has its own connection pool. The pinned
`OkHttpClient` is used by Retrofit, `WebSocketManager` (`wss://`), both media3
playback services (via `OkHttpDataSource` — `DefaultHttpDataSource` uses the
platform trust store and cannot validate the certificate), Coil's singleton
`ImageLoader` (built in `TunnelWandApp`). Pairing and the `/health` probe go
through `DirectDesktopClient` instead (see Plumbing). Cleartext is
off in `network_security_config.xml` with no exceptions (the Go account backend
is plain HTTP, so it is unreachable; accounts are disabled). Room migration 2→3 adds `servers.cert_sha256`; rows predating
they are NULL and fail closed until the user pairs again.

### Plumbing

- `BaseUrlProvider` — dynamic base URL, `StateFlow<String>`.
- `DesktopInterceptors.kt` — `DesktopBaseUrlInterceptor` rewrites Retrofit's placeholder `https://localhost:8080` to the active desktop. A host that can't form a URL (for example `10.0.2.2[`) becomes `InvalidServerAddressException`, an `IOException`, so the call fails normally instead of crashing the OkHttp dispatcher thread.
- `DirectDesktopClient` — talks to one desktop at an explicit address, pinned to that desktop's own fingerprint, and never reads or changes the active server's URL or pin. `pair(host, port, fingerprint, request)` sends `POST /api/v1/auth/pair` on a fresh copy of the `@NoAuth` client (no base-URL rewrite, 10 s connect timeout so a wrong address fails quickly); `isReachable(host, port, fingerprint)` sends `GET /health` on a fresh copy of the `@HealthCheck` client. Each call gets its own pin and connection pool, so its TLS handshake always runs against that fingerprint (a connection pooled for another server can't be reused), and the pool is emptied afterwards.
- `ConnectionErrorMessages` — turns pairing and health-check failures into short messages: pin mismatch ("The computer that answered is not the one with this certificate fingerprint ..."), missing pin, invalid address, unknown host ("Can't find <host> on this network ..."), refused, unreachable or timed out ("Can't reach <host>:<port>. Check that the PC is on ..."), and a TLS failure from something that isn't a TunnelWand desktop. A refusal by the pinning hostname verifier (`SSLPeerUnverifiedException`, which is what a resumed session hits) and a refused pooled connection (`StalePinnedConnectionException`) count as a pin mismatch. Used by `ServerRepositoryAdapter.pairWithServer` and `checkServerHealth`; the desktop's own error text (for example "Invalid or expired pairing code") is kept.
- `TokenManager` — in-memory JWT holder + `sessionExpired` channel.
- `createHttpLoggingInterceptor` (`core/network/.../HttpLogging.kt`) — shared by every OkHttp client. Release builds log nothing; debug builds log headers only (never bodies, which would buffer whole media streams and print pairing codes and tokens), with `Authorization`/`Cookie` headers and `token`/`code` query parameters redacted. `core:network` enables `buildConfig` for the `DEBUG` flag.
- `TokenRefreshInterceptor` — OkHttp interceptor; pairs with `TokenRefresher` for 401 → refresh-and-retry. Only a `Rejected` refresh ends the session.
- `WebSocketManager` — shared OkHttp WebSocket lifecycle, exposing each connection as a `Flow<WebSocketEvent>` and sending the access token as an `Authorization: Bearer` header (never in the URL, which ends up in logs). Several connections may be open on one path (each player screen has its own sync socket); `send` uses the newest one that accepts, closing one leaves the others, and `disconnect(path)` closes all. `SyncPlaybackClient` reports a refused command or unreadable message as `Rejected` (the session carries on) and only a transport failure as `Failed`.
- `VideoPlaybackService` (`feature/player/.../service/`) — foreground `MediaSessionService` owning the video ExoPlayer, mirroring `AudioPlaybackService`. Gives video a system "Now Playing" notification, lock-screen/headset controls and a tap-to-reopen `contentIntent`; `VideoPlayerScreen` drives it through a `MediaController` instead of building its own player. Each playback service sets a distinct `MediaSession` id (`tunnelwand.audio.session` / `tunnelwand.video.session`) because Media3 throws "Session ID must be unique" when two sessions in one process share the default empty id (audio then video crashed). It publishes `audioSessionId` so the equalizer / volume-boost effects can still attach (a `MediaController` cannot expose one). Leaving the player pauses playback (video must not keep decoding with nothing to render to); backgrounding the app or entering PiP keeps it playing, which is the case the notification exists for.
- `DeviceIdentity` — this install's random id (`app-<uuid>`) and the secret that proves it on re-pairing, both persisted. Shared by pairing and by "is this message mine?" in chat; exposed to features as the `DeviceIdProvider` port.
- `SyncPlaybackClient` — Watch Together playback sync over `WS api/v1/syncplay/sessions/{id}/ws`. Followers are steered by `DriftCorrector` (`core/domain/rule`): playback-rate nudges toward the last broadcast position, a seek beyond 4 s; the host is not corrected and its reports are the session clock. Also holds the session this device is currently in — as `activeSession`, a `StateFlow<String?>`, plus the `activeSessionId` convenience getter — so the player stays in sync even when it wasn't opened from the Watch Together screen, and so any screen can show that a room is running without owning the socket. `disconnect()` clears it. Wraps `WebSocketManager`, sends `Play`/`Pause`/`Seek`/`SyncCheck`/`Buffering`/`Ready`, and emits `SyncPlaybackEvent` (`SessionUpdate`, `CorrectiveSeek`, `Connected`, `Disconnected`, `Failed`).
- `NetworkModule` — `OkHttpClient`s + `Retrofit` instances (both desktop clients use `DesktopBaseUrlInterceptor`, all three are built with `pinCertificate`), `@NoAuth` qualifier for unauthenticated calls (also backs `RefreshApi`, 30s/60s timeouts, and is the base for `DirectDesktopClient.pair`), and a separate `@HealthCheck`-qualified `OkHttpClient` (2s connect/read/write timeouts, no auth, no dynamic base-URL rewrite) that `DirectDesktopClient.isReachable` copies and re-pins per probe — a reachability probe should fail fast rather than share a real request's timeouts.

---

## Release build (R8)

`app` minifies its release build (`isMinifyEnabled = true`) with `proguard-android-optimize.txt` and `app/proguard-rules.pro`. Libraries (kotlinx.serialization, Retrofit, OkHttp, Room, Hilt, Navigation, Media3, CameraX, ML Kit, Credential Manager, DataStore, Coil) ship their own consumer rules. `app/proguard-rules.pro` covers three gaps in our own code, each of which broke a minified build:

- Every `@Serializable` class in `com.tunnelwand.**` is kept, in any package (name obfuscated); the kotlinx.serialization rules then keep its `Companion` and `serializer()`. Retrofit reads a suspend method's response type from its generic signature; when the app ignored the response (`AuthApi.renameDevice`, `RecoveryApi.approve`) R8 removed the DTO, the type became `Object`, and the call failed before reaching the desktop.
- `@Serializable` objects in `com.tunnelwand.**` keep `INSTANCE` and `serializer()`. Navigation looks route serializers up by reflection, and route objects used only as `composable<T>()` type arguments (`ServerOptionsRoute`, `EditServerNameRoute`, `DeleteServerRoute`) lost both, crashing the app on launch.
- Every interface with `retrofit2.http` annotated methods is kept with those methods, in any package (names obfuscated). Retrofit's own rule drops an interface once none of its methods is called; an interface that was injected but never called was dropped this way, and `retrofit.create` for it threw `ClassCastException` on Home.

Debug builds, unit tests and the Maestro flows never run R8, so these rules are only exercised by a release build. `scripts/check_r8_release.py` checks the R8 output (`app/build/outputs/mapping/release/{mapping,seeds,usage}.txt`) against the sources of every module the app depends on, and fails if a `@Serializable` class is missing or not kept by a rule, an object lost `INSTANCE`/`serializer()`, a class lost `Companion`/`Companion.serializer()`, or a Retrofit service interface is missing or not kept. CI runs it in the `release-r8-check` job of `.github/workflows/android.yml`. Locally, before shipping a release:

```bash
cd mobile/android/tunnelwand-stream
./gradlew :app:minifyReleaseWithR8      # or bundleRelease
python3 scripts/check_r8_release.py
```

### Signing and releasing

A release build is signed when the file named by the `tunnelwand.signing` Gradle property exists (default `~/.tunnelwand/signing.properties`, with `storeFile`, `storePassword`, `keyAlias`, `keyPassword`); otherwise it is left unsigned. `-Ptunnelwand.versionCode=N` overrides the version code. `.github/workflows/android-release.yml` uses both to upload `app` to Play internal testing on `android-v*` tags or manual dispatch; see [`play-internal-testing.md`](../release/play-internal-testing.md).

`app-files` (TunnelWand Files) also minifies but uses its own, empty `app-files/proguard-rules.pro`, so it gets none of the rules above and CI does not check it (`check_r8_release.py --module :app-files` can).

---

## Data layer (`core/data`)

Ports live in `core/domain/.../port/`, their adapters in `core/data/.../adapter/`:

| Port | Adapter | Backs |
|------|---------|-------|
| `ServerRepository` | `ServerRepositoryAdapter` | `ServerDao` + pairing through `DirectDesktopClient` |
| `SettingsRepository` | `SettingsRepositoryAdapter` | DataStore (`PreferencesManager`) |
| `FileRepository` | `FileRepositoryAdapter` | `FileApi` (browse / search / indexed-library list), `HistoryApi` (resume progress for the library list), `SearchHistoryDao` |
| `VideoRepository` | `VideoRepositoryAdapter` | `FileApi`, `HistoryApi`, `FavoritesApi`, `WatchHistoryDao` |
| `AccountAuthRepository` | `AccountAuthRepositoryAdapter` | `AccountApi` (sign-in / sign-up / forgot-password / Google) |
| `AuditLogRepository` | `AuditLogRepositoryAdapter` | `AuditLogApi` |
| `BookmarksRepository` | `BookmarksRepositoryAdapter` | `BookmarkDao` |
| `ChatRepository` | `ChatRepositoryAdapter` | `ChatApi` |
| `ClipsRepository` | `ClipsRepositoryAdapter` | `ClipsApi` |
| `DocumentRepository` | `DocumentRepositoryAdapter` | `DocumentApi` |
| `DownloadsRepository` | `DownloadsRepositoryAdapter` | `DownloadDao` + `OfflineDownloadManager` |
| `NotificationsRepository` | `NotificationsRepositoryAdapter` | `NotificationsApi` |
| `RecoveryRepository` | `RecoveryRepositoryAdapter` | `RecoveryApi` |
| `DeviceRegistrationRepository` | `DeviceRegistrationRepositoryAdapter` | `AuthApi` + `TokenRefresher` |
| `WatchRoomRepository` | `WatchRoomRepositoryAdapter` | `SyncPlayApi` |
| `DeviceStorage` | `DeviceStorageAdapter` | `StatFs`, cache and downloads directories |
| `PairingQrDecoder` | `PairingQrDecoderAdapter` | pairing QR payload parsing |

`DesktopTokenRefresher` (in `core/data/.../auth/`) implements `TokenRefresher` against `RefreshApi`. It answers `Refreshed`, `Rejected` (401/403 or no refresh token: the phone is unpaired) or `Unavailable` (timeout, network, 429, 5xx: the session is kept).

### Failure handling

- `safeApiCall` (`core/network`) and `runCatchingCancellable` (`core/common`) turn failures into values and always rethrow `CancellationException`. Use them around suspending work instead of `runCatching`.
- Saving local watch progress or a recent search is best effort; a database failure is logged.
- `PreferencesManager` reads defaults if the file is unreadable and drops writes that fail.
- Downloads left `PENDING` or `DOWNLOADING` by an earlier process are marked `FAILED` at startup. At most `simultaneousDownloads` transfers (DataStore, default 3; no screen sets it yet) run at once and the rest wait as `PENDING`. Cancel aborts the HTTP call, waits for the transfer to stop, then removes the partial file. "Clear downloads" keeps the rows of files it could not delete and says so.

---

## Database (`core/database`)

`TunnelWandDatabase` (`tunnelwand.db`) — Room, **version 3**, `exportSchema = true`. `DatabaseModule` registers migrations 1→2 (`servers.refresh_token`) and 2→3 (`servers.cert_sha256`), with `fallbackToDestructiveMigration()` for anything else.

### Entities (8)

| Entity                | Table              | Notes |
|-----------------------|--------------------|-------|
| `ServerEntity`        | `servers`          | id, name, host, port, isPaired, isActive, lastConnected, pairingCode, authToken, refreshToken, certSha256 |
| `WatchHistoryEntity`  | `watch_history`    | videoPath, videoName, position, duration, lastWatched, isCompleted, serverId |
| `BookmarkEntity`      | `bookmarks`        | videoPath, timestamp, label, serverId |
| `DownloadEntity`      | `downloads`        | videoPath, fileName, progress, status, totalSize, downloadedSize, localPath, serverId |
| `PlaylistEntity`      | `playlists`        | id, name, description, createdAt, updatedAt |
| `PlaylistVideoEntity` | `playlist_videos`  | composite PK (playlistId, videoPath); FK cascade to `playlists` |
| `ClipEntity`          | `clips`            | sourcePath, startTime, endTime, outputPath, status |
| `SearchHistoryEntity` | `search_history`   | query, searchedAt |

### DAOs (7)

`ServerDao`, `WatchHistoryDao`, `BookmarkDao`, `DownloadDao`, `PlaylistDao`, `ClipDao`, `SearchHistoryDao`.

`DatabaseModule` provides the database and DAOs via Hilt.

---

## Feature notes

### Manifest hardening

`android:allowBackup="false"` (was `true`) — the app holds paired-server auth/refresh tokens and pairing state in Room + DataStore, neither of which should be swept into Android's Auto Backup. `android:fullBackupContent="@xml/backup_rules"` is set alongside it as defense-in-depth only (excludes `database`/`sharedpref`/`file` domains): with `allowBackup=false` the OS doesn't consult it at all on any API level this app supports (minSdk 26), but it means backup stays safe by default if `allowBackup` is ever flipped back or overridden by a manifest merge. `dataExtractionRules` (the API 31+ replacement) was deliberately not added — `fullBackupContent` alone already covers every supported API level, so a second, differently-shaped rules file would just be one more thing to keep in sync for no behavioral gain while `allowBackup` stays `false`. `WRITE_EXTERNAL_STORAGE` (already `maxSdkVersion="28"`, i.e. inert on the scoped-storage devices the fleet is mostly on) is still declared because `VideoPlayerScreen.saveScreenshotToGallery` inserts into `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` without the Q+ `RELATIVE_PATH` branch on pre-Q devices, and minSdk is 26 — removing it would break screenshot-to-gallery on API 26–28.

### Pairing / Connection (`feature/connection`)

**Manual pairing** (Connect Hub form and onboarding ManualIP screen) takes host[:port] (`core/common/ServerAddress`), the pairing code, and the desktop's TLS certificate fingerprint (64 hex chars; the desktop Pair screen shows it under the server address in groups of four, and it is also the QR's `cert_sha256`), then pairs through the same `pairWithServer` path as QR. The fingerprint is mandatory because the desktop certificate is self-signed and pinned; missing/invalid input shows a specific message and nothing is sent.

- `ServerAddress.parse` strips a scheme or path, rejects whitespace, IPv6 and ports outside 1-65535, and checks the host with `ServerAddress.isValidHost` (dotted IPv4 with each part 0-255, or DNS labels of letters, digits, `-` and `_`), so characters such as `[`, `]`, `%`, `@` or `\` never reach OkHttp. `PairingQrDecoderAdapter` applies the same host check to QR payloads, and `ServerRepositoryAdapter.pairWithServer` checks again.
- Both forms use `core/ui`'s `CertificateFingerprintField`: multi-line, monospace, shown in groups of four (a `VisualTransformation`; the stored value stays plain lowercase hex), an ASCII keyboard without autocorrect, and "N of 64 characters" under it ("Use only 0-9 and a-f" for anything else). Pasting with spaces, colons, dashes or any case works.
- Connect is ignored while pairing runs and after it succeeds (`ConnectionUiState.isBusy`, `OnboardingUiState.isBusy`), because the pairing code is single-use; the buttons and fields are disabled for the same window, and both screens show "Pairing with desktop…" progress.
- The onboarding ManualIP and QR scanner screens scroll and use `imePadding`, so Connect stays reachable with the keyboard open. ManualIP and the Connect Hub also call `core/ui`'s `ResizeForKeyboard()`, which puts the window in `adjustResize` only while the screen is shown (API 26-29 report the keyboard inset only in that mode, and the default pan would add to the padding on newer APIs); it is not set in the manifest because other screens, such as chat, rely on the default. The ManualIP screen shows its error above the Connect button; opening it from the scanner clears any scanner error first (`dismissError`), and leaving the scanner or the ManualIP screen (top-bar or system Back) clears it too, so each opens clean.
- `pairWithServer` sends the pair request through `DirectDesktopClient`, pinned to the typed or scanned fingerprint, and only switches the active server's base URL and pin after the desktop accepts the code. A failed attempt changes nothing. Switching the active row in Room and the shared URL and pin happens under one lock (`setActiveServer`, a successful pairing, and the sync `checkServerHealth` does first), so a late write can't point them at a server that is no longer active.
- `checkServerHealth` first points the shared URL and pin at the active server (other requests rely on this after launch), then probes through `DirectDesktopClient.isReachable` with the probed server's own fingerprint, so probing never changes what the shared client trusts.

Onboarding's QR scanner shows pairing/parse failures under the viewfinder with a "Scan again" action (`OnboardingViewModel.dismissError`), which releases the scanner's one-shot latch (only when no error is shown and no pairing is in flight). `ConnectionViewModel` shows `Result.Error.message` in preference to the exception text.

**Offline paired server.** `ConnectionViewModel.verifyActiveServer` and `setDefaultServer` never deactivate the server when its health check fails. Starting a pairing (or `setDefaultServer`) supersedes an active-server check still running: its result is dropped, so it can't set the retry target for the error screen's "Try again" or navigate away while pairing runs. On the hub an unreachable active server shows "Offline" with "Retry" (`retryActiveServer`); choosing a saved server with "Set as default" still opens the Connection Error screen. Back (system or top bar) on the Connection Error screen calls `dismissError` and leaves it, so the hub doesn't reopen it. Only "Disconnect" deactivates.

Real, working. `ConnectionViewModel` uses the `ServerRepository` and `PairingQrDecoder` ports. A connection that fails while a VPN is on says the VPN may be the cause (`VpnStatus`, `ConnectionErrorMessages.VPN_HINT`). Screens: `ConnectHubScreen`, `ServerManagementScreen`, `ConnectionErrorScreen`, plus `ServerOptionsSheet`, `EditServerNameDialog`, `DeleteServerDialog`, `ServerActionToast`. The legacy `ServerOptionsRoute` / `EditServerNameRoute` / `DeleteServerRoute` composables in `connectionGraph` just `popBackStack` — they are kept for deep-link compatibility but the real UI is the inline sheets/dialogs.

### Onboarding (`feature/onboarding`)

Real, working. 5 screens in order: Welcome → PrivacyTerms → Permissions → QRScanner → (optional) ManualIP. `OnboardingViewModel` is shared across the graph via `getBackStackEntry(OnboardingGraph)`. There is no forced sign-in step and no terminal "All Set" screen — a successful QR scan or manual IP pairing (`connectedServer` becomes non-null) calls `completeOnboarding()` and navigates straight into the app on `HomeRoute`, popping the whole `OnboardingGraph`. The former 3-slide feature pager (`OnboardingSlidesScreen`, advertised an "Auto-Discovery" feature that didn't work) and the standalone `InstallDesktopScreen` are no longer routed; the desktop-install guidance now lives as a "Don't have the desktop app?" expandable section directly on `QRScannerScreen`. Their source files, plus `AllSetScreen.kt`, `ControlMediaScreen.kt`, `CinemaPlaybackScreen.kt` and `ConnectSecondsScreen.kt`, are still in `feature/onboarding` but nothing references them (dead code).

`PermissionsScreen` ("Storage Access") requests only Storage now — a UI-only readout of `Build.VERSION.SDK_INT > VERSION_CODES.P`, never a real runtime permission on this screen. Camera, Notifications and Microphone used to be requested upfront here too; Camera moved to `QRScannerScreen`'s own contextual request (fired the instant that screen opens, with the pre-existing "Allow Camera" fallback UI), Notifications moved to `feature/files`' (`FileBrowserScreen`) and `feature/player`'s (`VideoPlayerScreen`) download-initiation code paths via `core/ui`'s `rememberNotificationPermissionRequester()`, and Microphone was removed outright along with the `RECORD_AUDIO` manifest permission — the WebRTC subsystem it was for is gone and nothing in the app records audio. `QRScannerScreen`'s "Searching for desktop..." indicator (shown once Camera was granted) was also removed: it was simulated status with no mDNS/NSD discovery behind it anywhere in the app, the same kind of fake affordance as the "Auto-Discovery" feature the removed slides pager used to advertise.

### Auth (`feature/auth`)

**Disabled for the first Play release.** `ACCOUNTS_ENABLED = false` (`core/model`, `com/tunnelwand/navigation/Features.kt`) hides the Settings → ACCOUNT → Profile row, which is the only way to reach `SignInRoute`. The code and nav graph are kept. Before turning it on: serve the account backend over HTTPS and update `AccountAuthRepositoryAdapter.DEFAULT_ACCOUNT_BASE_URL`, add account deletion (Play requirement), and redo [`play-store-compliance.md`](../release/play-store-compliance.md). Access tokens last 15 minutes, so the app must also store and rotate the refresh token (the session is only held in memory today). Forgot Password calls `POST /api/v1/auth/forgot-password` and confirms on the same screen. Account calls use `AccountApi`, which has an `OkHttpClient` of its own: the other clients attach the desktop pairing token and trust only the desktop's pinned certificate. The description below is the behaviour when enabled.

**Google sign-in** (`presentation/GoogleSignIn.kt`, on Sign In and Create account; the only social provider). `AuthViewModel.startGoogleSignIn` gets the web client ID and a nonce from `POST /api/v1/auth/social/google/nonce`; the screen, which has the Activity, runs Credential Manager with `GetSignInWithGoogleOption` (that ID, that nonce); `signInWithGoogle` posts the ID token and nonce to `POST /api/v1/auth/social/google`. No client ID is built into the app. The Android OAuth clients (package and every signing SHA-1) are set up as in [`account-setup.md`](../guides/account-setup.md#google-sign-in). Not yet tried on a device: it cannot be until the account server has an HTTPS address. The refresh token it receives is held like a password session's, in memory and not yet rotated (see above). If the server's answer has a `notice` (an existing account was linked or replaced), `SignInNotice` shows it in a toast. Android has no "Connect Google" action; the desktop Profile page does.

Real screens for sign-in / create-account / forgot-password. An account is entirely optional — the app works fully without one — so `WelcomeScreen` no longer offers or requires sign-in as an onboarding step; `SignInRoute` is reached only from Settings → ACCOUNT → Profile → "Sign In" (`UserProfileScreen`'s not-signed-in state, see Home section below). `SignInScreen`'s "Skip" button calls `AuthViewModel.skipLogin()` directly and proceeds straight to `FileBrowserRoute`/`ConnectHubRoute` (depending on `hasPairedServer`) with no intermediate confirmation step — the former "Skip Sign In?" bottom sheet is out of the flow since an optional account needs no warning before skipping (`SkipWarningScreen.kt` is still in the module, unreferenced except by the `@Ignore`d `SkipSignInDialogTest`). `AuthViewModel` calls `AccountAuthRepository`.

### Home (`feature/home`)

`HomeScreen` is wired to repositories. The header shows the computer's name and a status dot driven by `HomeViewModel.serverStatus` (`Checking` / `Online` / `Offline`); when offline it offers "Retry" and "Pair again" (opens `ConnectionGraph`). Below it: a search field, tiles for Videos, Music, Favorites and Folders (each opens `FileBrowserRoute` with a `filter`, or `FavoritesRoute`), a "continue watching" card for the latest unfinished video, and a "Recently Played" row. Music and Folders open folder browsing, because the indexed library lists videos only. Sub-screens `RecentlyPlayedScreen` and `FavoritesScreen` are implemented. `UserProfileRoute` renders `UserProfileScreen` (account details + Sign Out via `AccountAuthRepository.session`, or a "Not signed in" state with a Sign In CTA), reached from Settings → ACCOUNT → Profile — the only sign-in entry point in the app, hidden while `ACCOUNTS_ENABLED` is false (see Auth notes above).

### Files (`feature/files`)

Settings → ACCOUNT → **Device Name** sets how this device appears to others (sessions, chat, paired-device lists), defaulting to `MANUFACTURER MODEL`. Saving persists it and calls `POST /api/v1/auth/device-name`, because the name is baked into the PASETO claims at pair time — a local-only rename would leave other devices showing the old name until re-pairing.

`FileBrowserScreen` and `SearchScreen` are wired to `FileRepository` via `FilesViewModel`. Components: `FolderListItem`, `FileListItem`, `BreadcrumbRow`. Playable video taps navigate to `PlayerRoute`, playable audio to `AudioPlayerRoute`. The file ⋮ menu offers **Download** (`FilesViewModel.downloadFile` → on-device offline) and **Share** (`shareFile` → system `ACTION_SEND` chooser with the file's location from the shared folder down, as text) on every non-folder row. `FileActionEffects` collects their messages and requests for both screens.

**Opening other files.** Tapping a file that is not video or audio (browser and search; not picker mode) calls `FilesViewModel.openDocument`: it enqueues the ordinary offline download, shows a progress dialog with Cancel (which deletes the partial download), and hands the finished file to another app with `ACTION_VIEW`, a `content://` URI and a read grant. The FileProvider (`${applicationId}.files`, `res/xml/file_paths.xml`) exposes only the downloads folder; a copy in a user-chosen SAF folder already has a content URI. If no app accepts it, a dialog offers to share the file itself. A second tap while one is opening is ignored. A completed copy is reused unless it is gone or its size differs from the listing. The name and type from the desktop are untrusted: the type comes from the file extension (`MimeTypeMap`), the on-disk name is sanitised, and app packages (`ExternalOpen.isInstallable`) are never downloaded to be opened. The Saved list shows no Play button for these files.

**Desktop paths are never shown.** The API identifies files by absolute path, and the folders above a shared folder can name the desktop's user. Breadcrumbs are the folders navigated through, starting at the shared folder (`Home > Music > Jazz`), and cannot lead above it. Share text and Video info use `DisplayPathUseCase` / `core/domain/rule/SharedPath`, which trims to the shared folder's name and falls back to the file name alone. Use `SharedPath.name` for a name taken from a path (it handles Windows desktops).

**Library (indexed) vs. Browse folders (raw filesystem) — `BrowseMode`.** `FileBrowserScreen` has two modes, toggled from a top-bar action (hidden in picker mode): **Library** (`BrowseMode.Library`, the default) is a flat list from the desktop's indexed media table via `FileApi.listVideos()` → `GET /api/v1/videos` (see `desktop.md`/`architecture.md` for the contract) — real thumbnails, duration, and a resume-progress bar sourced from `HistoryApi.listHistory()` and merged in by path (`FileRepositoryImpl.listLibraryVideos()`). **Folders** (`BrowseMode.Folders`) is the original raw, un-indexed `GET /api/v1/browse` walk with breadcrumb navigation — kept as the fallback for anything the Library hasn't indexed yet (never scanned on desktop, never played). `FilesViewModel.navigateBack()` pops one folder level, or — at the Folders-mode root — switches back to Library, so the on-screen/system back arrow doubles as the "leave Folders mode" affordance; Watch Together's picker (below) pins to Folders mode throughout, since it has always been a plain browse and a picked video needs no thumbnail/duration enrichment.

**Filtering.** `FilterType` is `Videos` (default) `· Audio · Folders · All`; folders are always visible regardless of the active filter (so drilling down to find a match in a filtered subfolder still works) except under the `Folders` filter itself, which shows only folders. The filter, sort mode, and a `showAllFiles` toggle live in `FilesViewModel` and are never reset by `navigateToFolder`/`navigateBack`/`navigateToBreadcrumb`/mode switches — they persist for the life of the screen. `showAllFiles` (default off) additionally gates non-media files (anything that isn't playable video/audio, e.g. images, archives, documents) out of both the Library and Folders listings and out of `SearchScreen` results; when on, those rows open in another app (see above); they are dimmed and untappable only in Watch Together's picker. The filter row and the sort control (`SortMenuButton`, a dropdown with human-readable labels — "Date modified", "File size", "File type" — not raw `SortMode` enum names) share one scrollable row instead of two stacked chip rows. The empty state distinguishes "genuinely nothing here" from "the filter/show-all-files gate hid everything" (`FilesViewModel.totalUnfilteredCount` vs. the post-filter list), offering a "Show all files" action in the latter case instead of the generic empty message.

**Watch Together picker mode.** `FileBrowserRoute(pickForSessionId)` is non-null when `WatchTogetherActiveScreen`'s "Choose something to watch" / "Change video" sends the host here instead of a plain browse. `FilesViewModel` reads `pickForSessionId` from its `SavedStateHandle` to start in (and stay pinned to) `BrowseMode.Folders`; `FileBrowserScreen` also reads it directly (`FilesNavigation.filesGraph`, nav-only state) to swap the top bar title to "Choose a Video", show an info banner ("Tap a video to add it to your Watch Together session." with a Cancel action wired to the same back handler), hide the Library/Folders toggle, and restrict tappable rows to video files only (`restrictToVideoOnly` — Watch Together has no audio-sync support). Tapping a video navigates to `PlayerRoute(videoPath, watchTogetherSessionId = pickForSessionId)` instead of the plain `PlayerRoute(videoPath)` a normal browse produces; the player's existing repoint-on-open flow (see Player section) then attaches it to the session. `SearchScreen`, reached from the file browser's search icon, does not currently carry picker mode through — searching while picking a video still opens it solo (known gap, not wired).

### Player (`feature/player`)

Real, working with Media3/ExoPlayer. `PlayerViewModel` consumes `VideoRepository`,
`ClipsRepository`, `DownloadsRepository` (offline-first source), `BookmarksRepository`
(Room-persisted bookmarks), `SessionTokens`, and `PlaybackSync` +
`WatchRoomRepository` (Watch Together). The player and its sub-screens share one
`PlayerViewModel`, scoped to the `PlayerRoute` back stack entry
(`PlayerNavigation.kt`). A bookmark or chapter picked on a sub-screen is held as a
pending seek that `VideoPlayerScreen` applies when it returns; a bookmark from
another video opens that video there. `VideoPlayerScreen` uses `DefaultDataSource.Factory` so it plays both
streamed and downloaded (`file://`) media. The **equalizer** (`EqualizerViewModel`)
persists on/off, preset, custom band gains, bass boost and virtualizer in DataStore.
`VideoPlaybackService` and `AudioPlaybackService` observe them
(`ObserveEqualizerUseCase`) and apply them with `EqualizerController` (`core/ui`) to
their own audio session, so a change is audible at once and during background
playback. The `PlayerTopBar` also has an inline **volume** control
(0–200%, VLC-style boost): 0–100% drives ExoPlayer's native volume and the part
above 100% is amplified via `VolumeBoostController` → platform `LoudnessEnhancer`
on the same audio session (`PlayerViewModel.volume`/`setVolume`,
`MAX_VOLUME_PERCENT = 200`). When playback reaches the end, tapping play seeks
to 0 and restarts from the beginning.
Bookmarks persist in Room; the Bookmarks screen has a **+** action that saves the
current position. The `PlayerTopBar` ⋮ menu also has a **Download** action
(`PlayerViewModel.startDownload`) that enqueues the same offline download as the
library row and reflects its state (`downloadStatus` from
`DownloadsRepository.observeDownloads` → Download / Downloading… / Downloaded);
feedback is a toast via `userMessage`. Overlay controls **auto-hide** ~5s
when untouched, regardless of play/pause/ended state (`controlsVisible` + a
re-keyed `LaunchedEffect`; `setControlsVisible`). **Playback errors** (decode
failure / corrupt file / dropped network stream) are surfaced, not silent:
`VideoPlayerScreen`'s `Player.Listener` overrides `onPlayerError`, maps
`PlaybackException.errorCode` to a short message, and calls
`PlayerViewModel.setPlayerError()` (`playerError: StateFlow<String?>`,
same nullable-message + dismiss shape as `ClipMakerState.errorMessage`).
A compact in-player overlay (`PlayerErrorOverlay`) renders the message with
Retry (`retryPlayback()` — bumps a `retryTrigger` counter so the media-load
`LaunchedEffect` re-runs `setMediaItem`/`prepare` and resumes from the last
known position) and Back actions. **Resume** (`ResolveStartPositionUseCase`, `core/domain/rule/PlaybackPosition.kt`, `LoadedMedia.kt`):
`PlayerViewModel.prepareLoad` picks the start position (Watch Together session,
else the newer of the desktop's saved progress and Room's, else
`PlayerRoute.startPositionMs`; a finished video starts at 0). `LoadedMedia` matches the shared service player's
`mediaId` to the item this screen loaded, so a previous video's position is never
read and nothing is saved before the player is ready. Coming back from a sub-screen
does not reload the item. The overflow menu also has **Video info** and **Share** actions
(`onInfo`/`onShare` on `VideoPlayerScreen`, wired in `PlayerNavigation.kt` to
`VideoInfoRoute`/`ShareRoute`): `VideoInfoScreen` shows duration/size/resolution/
codec cards plus chapters and a Play button (the location under the title comes
from `DisplayPathViewModel`); `ShareScreen` takes the video's location within the
shared folder from `ShareViewModel` and
immediately opens the system share sheet (`Intent.ACTION_SEND`), then pops
back. Screens: `VideoPlayerScreen` + 9 sub-screens (`VideoInfoScreen`,
`SubtitlesAudioScreen`, `PlaybackSettingsScreen`, `ChaptersScreen`, `PlaylistQueueScreen`,
`EqualizerScreen`, `SleepTimerScreen`, `BookmarksScreen`, `ShareScreen`). Components in
`presentation/component/` (`PlayerControls`, `PlayerTopBar`, `SeekBar`, `ChapterItem`,
`PlayerErrorOverlay`).

### Audio (`feature/audio`)

`AudioPlayerScreen` does **real** ExoPlayer playback that continues in the
**background**. Playback is owned by `AudioPlaybackService`
(`feature/audio/.../service/AudioPlaybackService.kt`), a `media3` `MediaSessionService`
(`@AndroidEntryPoint`, declared in the module's `AndroidManifest.xml` with
`foregroundServiceType="mediaPlayback"`). It holds the `ExoPlayer` + `MediaSession`
and Media3 publishes the "Now Playing" notification with transport controls
(also handles audio focus, becoming-noisy, headset/lockscreen buttons). The
screen connects with a `MediaController` (`media3-session`) instead of owning the
player, so leaving the screen / backgrounding the app does **not** stop audio.
`AudioViewModel` still resolves the source offline-first
(`DownloadsRepository.completedLocalPath`, else `VideoRepository.getStreamUrl`);
the service injects `SessionTokens` to attach the bearer auth header for streamed
sources. Audio files reach this screen because `FilesNavigation` routes
`FileEntry.isPlayableAudio` to `AudioPlayerRoute`. No track queue yet (Previous
restarts, Next is a no-op; sleep-timer/playlist are follow-ups).

The audio screen's equalizer button navigates to `EqualizerRoute`, which only `playerGraph` registers (with the real `EqualizerScreen`); `audioGraph` deliberately does not, because a second registration would replace it.

### Watch Together (`feature/watchtogether`)

Real. `WatchTogetherViewModel` uses the `WatchRoomRepository` (REST) and `PlaybackSync` (WebSocket) ports. `createSession()` deliberately attaches **no** video: a session is a room with people in it, not a video with viewers, so the room opens `idle` and the video is attached when someone actually opens one (the player repoints the session it is bound to). It used to attach the host's most recently played video, which showed a video the host never chose. Screens: `WatchTogetherLobbyScreen`, `WatchTogetherActiveScreen`. The active-session screen is **tabbed** (`Now Playing` / `Chat`) — chat used to sit below the session details in one column, stranding its header above half a screen of empty space. With no video attached the Now Playing tab leads with the invite code as a hero (large monospace, tap-to-copy) plus a "Waiting for a video" badge, rather than a placeholder thumbnail and a green "Live" pill claiming playback that isn't happening. Actions are one full-width primary (Choose something to watch) over one full-width outlined secondary (Share invite). Leave lives in the app bar, kept distinct from Back — Back leaves the screen while staying in the session, which is what makes "Choose something to watch" work. **Choose something to watch / Change video is host-only** (`activeState.isHost`) — repointing a session's video is a host-only server call (`POST .../video` 403s for anyone else), so a non-host sees "Waiting for the host to pick a video." instead of a button that would silently no-op.

`WatchSessionBar` (backed by `WatchSessionBarViewModel`) is the app-wide counterpart to the desktop session pill: mounted in `TunnelWandNavHost`'s `bottomBar` above the `NavigationBar` (on screens that have one), it observes `SyncPlaybackClient.activeSession` and renders nothing when there is no room. It shows the current video (or "Waiting for a video" while the room is idle), the invite code, and the headcount, and tapping it navigates back to `WatchTogetherActiveRoute`. It is hidden on the room's own screen and on the player, which is full-bleed. It exists because walking to the library to pick a video otherwise looks exactly like having left the room.

Sessions are created **empty** — creation used to silently attach the host's most recently watched video, so a new session showed a video the host never chose. The host names the session (optional; defaults to "Watch Together") and then picks content via **"Choose something to watch"**, which opens the library **in Watch Together picker mode** (`FileBrowserRoute(pickForSessionId = sessionId)`, see Files section above) rather than a session-blind browse; opening a video there launches `PlayerRoute(videoPath, watchTogetherSessionId = sessionId)`, and the player's existing repoint-on-open flow attaches it to the session. (Previously `onChooseVideo` navigated to a bare `FileBrowserRoute()` with no session id, so a video opened from it always played back solo and the room's video was never set — there was no way to attach a video to an Android-hosted or -joined session at all. This is what wires it up.) The session screen also carries **Share invite** (Android share sheet, replacing reading a 9-char code aloud) and, for the host only, the **"Only I can control playback"** toggle (moved off the create step, backed by `POST /syncplay/sessions/:id/control`). The lobby's device list is filtered to devices that are online and not this device.

**Listed sessions are no longer one-tap joinable.** The server only discloses a
session's `invite_code` to devices that have joined it, so rows for other
people's sessions carry a blank code. Tapping such a row goes through
`joinListedSession(session)`, which points the user at the code field ("Ask the
host for the code…") or reports a full room, instead of calling `joinSession("")`
and failing with a generic "Enter a session code." `ActiveSession` carries
`isFull`, and the row subtitle falls back to the headcount (`2/5 joined`,
`Full`) when there is no code to show. `SyncPlaySessionDto` parses
`max_participants` and `is_full`; `CreateSyncPlaySessionRequest` sends an
optional `max_participants`. Invite codes are now 6 digits rather than 9
alphanumeric characters. Tapping the mini-player card on the active screen launches `PlayerRoute(videoPath, watchTogetherSessionId = sessionId)` so the session video plays **in sync with the other participants**. `WatchTogetherViewModel` also subscribes to `SyncPlaybackClient` for the active session so the card's status reflects live playback state instead of the value fetched once at load. `SyncPlaySessionDto` now parses `video_path` from the server response. The local `ChatMessage` data class here is the in-session chat (not related to `feature/chat`).

**Lobby join order: nearby rooms first, code entry as the fallback.**
`WatchTogetherLobbyScreen`'s Join section lists "Active Sessions Nearby"
(`GET /syncplay/sessions` against the currently paired server — same-LAN room
discovery, no new backend endpoint needed since this already existed) *above*
the manual "Enter session code" field, with an "OR ENTER A CODE" divider
between them when the list is non-empty, so the faster option — tapping a
listed room — reads as the primary path and typing a code as the fallback
below it. This is a presentation-order change only; `joinListedSession`'s
behavior (described above) is unchanged: instant for a session this device is
already part of, a nudge toward the code field otherwise, because the server
deliberately blanks `invite_code` for non-participants (see
architecture.md's "Session membership is an authorization boundary"). Making
a stranger's freshly-created room genuinely one-tap joinable — skipping code
entry even for a first-time joiner on the same LAN — would need a new backend
capability (e.g. a join-by-session-id or host-approved request-to-join
endpoint); no such endpoint exists today, so this is a follow-up requiring a
backend change, not something invented here.

### Settings (`feature/settings`)

`SettingsScreen` + `SettingsViewModel` and `StorageScreen` + `StorageViewModel`
implemented. Sections: ACCOUNT (Device Name; Profile only when `ACCOUNTS_ENABLED`), DOWNLOADS (Download
Location), SECURITY (desktop recovery approvals, Audit Log), TOOLS (My Clips),
STORAGE (Storage Management, Clear Cache), ABOUT (Version, About, Privacy
Policy (opens https://tunnelwand.com/privacy), Terms of Service, Licenses, Rate App, Feedback). There is no
Theme/Language/Quality/Subtitle-language picker on this screen — those rows
(and the settings behind them) were persisted-but-never-read and removed;
`PlaybackSettingsScreen` (`feature/player`) is the real home for the
playback-related ones (Speed, Aspect Ratio, Auto-play next, Remember
position, Hardware decoding). A leftover generic single-choice picker dialog
(`ActivePicker`/`SettingsPickerDialog`) from that removal lingered in
`SettingsScreen.kt` with no row ever opening it; it has been deleted as dead
code rather than resurrected, since nothing behind it was ever wired to real
state. **Download Location** uses a SAF `OpenDocumentTree` picker, persisted
as a tree URI (`downloadLocationUri`). **Storage** computes real
cache/downloads sizes (the `DeviceStorage` port) and clears them for real
(Clear Cache deletes the cache dirs; Clear Downloads routes through
`DownloadsRepository.clearAll()` — files + Room rows). **About** and
**Feedback** are real screens (app info/credits; a feedback form whose Send
opens the user's email app addressed to support@tunnelwand.com; the app sends
nothing itself) reached via their own rows.

### Audit Log (`feature/auditlog`)

`AuditLogScreen` + `AuditLogViewModel` render a `LazyColumn` of security/activity
events (severity dot + action + eventType + optional detail + timestamp) backed by
the desktop's paginated `GET /api/v1/auditlog` (this phone's own entries only), with
loading/error/empty states. Clearing is desktop-only. `AuditLogRoute` is
registered via `auditLogGraph(navController)` in `TunnelWandNavHost.kt`. Reached from
Settings → SECURITY → "Audit Log" (tracked bug #23 — the screen was fully built and
registered but had no UI entry point anywhere in the app until this row/callback was
added). Note `AuditLogScreen`'s `TwTopAppBar` is called without `showBackButton`/
`onBack`, so it has no visible Back control — only the system back gesture/button pops
it, same as any other Compose Navigation destination.

### Clips (`feature/clips`)

Clip **creation** is done in-player, not in this module: `PlayerTopBar`'s ✂ "Clip / Crop"
button calls `PlayerViewModel.enterClipMode()`, which drives the inline `ClipMakerPanel`
overlay (`feature/player/.../presentation/component/ClipMakerPanel.kt`) over the
still-playing video — mark start/end or drag the range slider, then Save. This module
(`feature/clips`) now only holds `ClipsListScreen` ("My Clips": list + delete, reached
from Settings → TOOLS) backed by `ClipsRepository`.

A standalone `ClipMakerScreen`/`ClipMakerRoute` full-screen "Trim Range" UI + its
dedicated `ClipsViewModel` used to exist here as a separate, unreachable nav
destination (`VideoPlayerScreen`'s `onCrop` parameter was wired to it but never
invoked — the real ✂ button always opened the inline `ClipMakerPanel` instead).
Removed as dead code; see `docs/testing/e2e-flow-catalog.md` and
`mobile/android/maestro/103-clip-maker-open-cancel.yaml` for the original finding.

### Chat (`feature/chat`) — entry points hidden

`ChatViewModel` uses `ChatRepository` → `ChatApi` (`GET /api/v1/chat/devices`, `GET /api/v1/chat/messages`, `POST /api/v1/chat/send`). Sends are optimistic; a failed one stays on screen marked failed with a retry. It loads on open and does not poll or subscribe for new messages. The Messages tab is hidden (`FeatureFlags.CHAT_ENABLED = false`).

### Downloads (`feature/downloads`) — on-device offline downloads

"Downloads" now means **files downloaded onto the device** (not server-side jobs).
`OfflineDownloadManager` (core:data) streams `api/v1/video/{path}` (via
`VideoRepository.getStreamUrl` + the authenticated `OkHttpClient`) to
`getExternalFilesDir(DIRECTORY_DOWNLOADS)/downloads`, tracking lifecycle in the
Room `downloads` table. `DownloadsRepository` is local-first
(`observeDownloads`/`enqueue`/`retry`/`cancel`/`delete`/`clearAll`);
`DownloadsViewModel` observes the Room flow. The library file ⋮ → **Download**
(`FilesViewModel.downloadFile`) enqueues with duplicate detection and a snackbar;
tapping a non-media file uses the same download before opening it.
Completed video and audio rows have a **Play** button; `PlayerViewModel` prefers the local file
(`completedLocalPath`) and `VideoPlayerScreen` uses `DefaultDataSource.Factory`,
so a downloaded video plays offline. Both download-initiation sites
(`FileBrowserScreen`'s onDownload and `VideoPlayerScreen`'s ⋮ → Download) call
`core/ui`'s `rememberNotificationPermissionRequester()` right before enqueuing —
the `POST_NOTIFICATIONS` runtime permission (API 33+) is requested the instant
a download actually starts, not upfront during onboarding.

### Notifications (`feature/notifications`) — entry points hidden

`NotificationsViewModel` uses `NotificationsRepository` → `NotificationsApi` (list, mark all read, clear all). Marking a single item read (`markReadLocally`) changes local state only, as the server only supports mark-all. The Settings row is hidden (`FeatureFlags.NOTIFICATIONS_ENABLED = false`).

### TunnelWand Files (`app-files`, `feature/scan`, `feature/documents`)

A separate app. `FilesStartupViewModel` opens the document library when a paired server exists, otherwise the shared onboarding flow (its `HomeRoute` hand-off is the thing to check, see below). `ScanScreen` runs the ML Kit document scanner and uploads pages through `DocumentRepository` → `DocumentApi` (`/api/v1/documents/upload`, `/list`, `/{id}` delete, `/merge`).

`TunnelWandFilesNavHost` passes `home = DocumentLibraryRoute` to `onboardingGraph`, so first-run pairing lands on the document library.

---

## Features intentionally not present

The desktop has APIs/UI for several features the Android client does not implement, by design or because they are deferred. None of these have any Android source today; do not assume they exist:

- Terminal UI (no `feature/terminal/` and no `TerminalApi`)
- Remote control (`RemoteControlRoute` is declared; there is no module or screen)
- App Launcher
- Plugin system, 2FA / TOTP, Gamepad / controller passthrough, SMS relay, Find My Phone, Battery push, Clipboard sync, mDNS discovery (NSD), Presentation remote, Screen annotation / whiteboard, Session recording, TMDB metadata scraping UI, Phone-as-webcam, Audio / sensor / hotkey streaming, File versioning, Folder sync, TWTP binary protocol, Adaptive bitrate, Wake-on-LAN, Quick Commands, Chromecast (planned for v1.0 but not built)
- Server Switcher quick-picker — listed in ROADMAP.md as v1.0 work but not yet built
- Transcode queue screen — was built, then removed along with the desktop transcode backend (see architecture.md)

See `ROADMAP.md` for the v1.0 build list.
