# TunnelWand

A local-network media streaming app: a desktop server (Rust/Tauri) hosts your video library, an Android client streams it over HTTPS.

For what's planned see [`ROADMAP.md`](ROADMAP.md).

---

## For Users

### Run the desktop app

Build a package (see [build-standalone](docs/guides/build-standalone.md)), then run or install it:

```bash
# AppImage (universal Linux, portable)
chmod +x TunnelWand_0.2.0_amd64.AppImage
./TunnelWand_0.2.0_amd64.AppImage

# DEB (Ubuntu/Debian)
sudo apt install ./TunnelWand_0.2.0_amd64.deb
# then launch "TunnelWand" from the app menu

# RPM (Fedora/RHEL)
sudo dnf install ./TunnelWand-0.2.0-1.x86_64.rpm
```

Settings, database and certificate live in `~/.local/share/com.tunnelwand.desktop/`.

### Pair your phone

1. Install the Android app (not yet on Google Play; see [Build the Android app](#build-the-android-app)).
2. On desktop, go to **Devices** and choose **Add a phone** (it opens by itself when no phone is paired). Start sharing if it is off; a QR code appears.
3. On the phone, scan the QR. You're paired.
4. Browse your library, hit play.

---

## For Developers

### Prerequisites

- Rust (stable)
- Node.js + npm (22.18 or later for `npm test`)
- Go 1.26+ and Docker (for the account backend; `npm run tauri dev` starts it)
- Android Studio, Android SDK 36 and JDK 17 (for the Android client)
- Linux dependencies for Tauri (`libwebkit2gtk-4.1-dev`, etc.)

### Account backend (optional)

Pairing and streaming need no account. `web/backend/` serves the optional
TunnelWand account (email and password, or Google sign-in once configured, see
[`docs/guides/account-setup.md`](docs/guides/account-setup.md#google-sign-in)) and depends only on
Postgres and, for email, an SMTP server:

```bash
cd web/backend
cp .env.example .env
docker compose up -d postgres
go run ./cmd
```

See [`docs/guides/account-setup.md`](docs/guides/account-setup.md) for configuration, local email and
backups.

### Run the desktop app in dev mode

```bash
cd desktop/tunnelwand-desktop
npm install
npm run tauri dev
```

This runs the SvelteKit frontend + Rust backend with hot reload. Its
`beforeDevCommand` is `dev-with-backend.sh`, which also starts Postgres and the
account backend.

### Populate test media

To browse/stream you need a media library. The fixtures aren't committed
(~150 MB of binaries); a script regenerates them per machine — downloading a few
public-domain samples and synthesizing the rest with `ffmpeg`:

```bash
./scripts/fetch-test-media.sh                  # download + generate (~150 MB)
SKIP_DOWNLOAD=1 ./scripts/fetch-test-media.sh  # fully offline (ffmpeg only)
```

It's idempotent and writes to the gitignored `test-media/`. Then add
`…/tunnelwand/test-media` as a library folder in the app and scan. See
[`scripts/README-test-media.md`](scripts/README-test-media.md) for the full
coverage table.

### Build the Android app

```bash
cd mobile/android/tunnelwand-stream
./gradlew assembleDebug
# APK at: app/build/outputs/apk/debug/app-debug.apk
```

Or open `mobile/android/tunnelwand-stream/` in Android Studio and hit Run.

### Build standalone desktop packages

Build each platform on that platform. All commands run in `desktop/tunnelwand-desktop/`.

**1. Install the system dependencies** (plus Rust stable and Node.js 24)

```bash
# Ubuntu / Debian
sudo apt install build-essential curl file patchelf libwebkit2gtk-4.1-dev libgtk-3-dev \
  librsvg2-dev libayatana-appindicator3-dev libdbus-1-dev libxdo-dev

# Fedora
sudo dnf install gcc gcc-c++ make patchelf webkit2gtk4.1-devel gtk3-devel \
  librsvg2-devel libayatana-appindicator-gtk3-devel dbus-devel libxdo-devel

# Arch
sudo pacman -S base-devel patchelf webkit2gtk-4.1 gtk3 librsvg libayatana-appindicator xdotool
```

On Windows, install the Visual Studio Build Tools with "Desktop development with
C++", and WebView2 (already part of Windows 11).

**2. Build**

```bash
npm ci

# Linux
VITE_BACKEND_URL=https://api.tunnelwand.com npm run tauri build -- --bundles deb,rpm,appimage
```

```powershell
# Windows (PowerShell)
$env:VITE_BACKEND_URL = "https://api.tunnelwand.com"
npm run tauri build
```

Without `VITE_BACKEND_URL`, the value in `.env` is built into the app, which for a
copy of `.env.example` is your own machine. Packages are written to
`src-tauri/target/release/bundle/`.

For Linux packages that run on older systems, build on Ubuntu 22.04 (a container
is fine). At run time, users need FFmpeg for thumbnails and clips.

More detail: [`docs/guides/build-standalone.md`](docs/guides/build-standalone.md).

---

## Project Layout

```
tunnelwand/
├── desktop/
│   └── tunnelwand-desktop/   # current Rust/Tauri server + SvelteKit UI
├── mobile/
│   └── android/
│       └── tunnelwand-stream/  # current v1.0 media client (Kotlin + Compose)
├── web/
│   ├── backend/                # Go backend (Hertz + pgx + PASETO)
│   └── tunnelwand.com/         # Marketing site
├── docs/                       # index in docs/README.md
│   ├── architecture.md         # system overview, API, protocols
│   ├── reference/              # desktop and Android codebase reference
│   ├── guides/                 # account server setup, building packages
│   ├── testing/                # end-to-end and manual testing
│   ├── release/                # beta, Play Store and marketing plans
│   └── skills/                 # instructions for AI tooling
├── screens/                    # Pencil .pen design sources + images
└── scripts/                    # dev utility scripts
```

---

## Docs

- [`ROADMAP.md`](ROADMAP.md) — v1.0 scope and future versions
- [`CLAUDE.md`](CLAUDE.md) — contributor guidelines (used by AI tooling and humans)
- [`docs/guides/account-setup.md`](docs/guides/account-setup.md) — account backend setup, configuration and backups
- [`docs/architecture.md`](docs/architecture.md) — system overview, APIs, protocols, data flows
- [`docs/reference/desktop.md`](docs/reference/desktop.md) — desktop codebase reference
- [`docs/reference/android.md`](docs/reference/android.md) — Android codebase reference
- [`docs/guides/build-standalone.md`](docs/guides/build-standalone.md) — building installable desktop packages
- [`docs/testing/manual-testing.md`](docs/testing/manual-testing.md) — full manual release testing matrix
- [`docs/testing/e2e-flow-catalog.md`](docs/testing/e2e-flow-catalog.md) — central backlog of Android, desktop, API, and cross-device E2E flows
- [`docs/testing/e2e-desktop.md`](docs/testing/e2e-desktop.md) — desktop E2E: WebdriverIO UI suite + API smoke / happy-path scripts
- [`docs/testing/e2e-android.md`](docs/testing/e2e-android.md) — Android E2E: instrumented test + Maestro UI flows
- [`scripts/README-test-media.md`](scripts/README-test-media.md) — regenerating the dev streaming fixtures (`fetch-test-media.sh`)

---

## Common Issues

- **Pairing fails** — desktop and phone must be on the same local network. Check firewall.
- **Build fails on Linux** — install Tauri's Linux deps: `libwebkit2gtk-4.1-dev libssl-dev`.
- **Android build fails** — confirm Android SDK 36 + JDK 17.

---

## License

Copyright 2026 TunnelWand contributors. Licensed under the [Apache License 2.0](LICENSE).

The license does not cover the TunnelWand name and logo. Third-party libraries, fonts and media keep their own licenses.
