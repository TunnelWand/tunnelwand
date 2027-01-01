# tunnelwand.com — Website Spec

Status: draft v1 · Design canvas: https://claude.ai/code/artifact/6355ebb1-ef24-4b84-82ee-f551e107a025

> **Beta site, 31 Dec 2026.** The site in `frontend/` is now the "coming soon, beta open" version in the
> cut-paper look (black, burnt orange, sand; Outfit). It replaces the look in §3 and the landing page in §4.
> The download page, OS detection and `releases.json` (§5 to §7) are still the plan for launch, not built.
>
> - Home: `index.html`, `home.css`, `script.js`, `lib/` (GSAP, ScrollTrigger), `img/`
> - Privacy, terms, licenses, delete-account: `style.css`
> - `/download` is a placeholder page (`download.html`) with no download links yet
> - Hosting: Cloudflare Workers static assets (`cloudflare.config.ts`, uses `_redirects`, `_headers`, `404.html`).
>   Deploy from `web/tunnelwand.com/` with `npm install && npm run deploy`.
> - Beta form: posts to `SIGNUP_URL` in `script.js` (the backend's waiting list). If that fails, it opens a ready-written email to `support@tunnelwand.com`.
>   Setting it also needs a `connect-src` directive with that address in the page's Content-Security-Policy
>   (there is none yet, so `default-src 'self'` applies). The receiving server must allow the site's origin
>   (`CORS_ALLOWED_ORIGINS` for the Go backend, which has no sign-up endpoint today).

## 1. Goal

A public site whose single job is to get a visitor to install **both** apps:
the desktop server (Windows / macOS / Linux) and the Android client.
Scope of product claims for v1: **local-network video streaming only**.
No screen-casting, remote-input, WebRTC or iOS claims until those ship.

## 2. Pages

| Route | Purpose |
|---|---|
| `/` | Landing: value prop, server/client split, 3 steps, 4 benefits, download strip |
| `/download` | All platforms, OS-detected primary card, checksums, build-from-source |
| `/docs` | Redirect to `docs/` on GitHub (no site-hosted docs in v1) |
| `/changelog` | Redirect to GitHub Releases |

Stack stays as-is: static HTML/CSS/JS in `web/tunnelwand.com/frontend/`
(no framework, no build step). `/download` is a second HTML file
(`download.html`) sharing `style.css`.

## 3. Visual system (match the desktop app — `desktop/tunnelwand-desktop/src/app.css`)

| Token | Value |
|---|---|
| Page bg | `#0F0D1A` |
| Surface / card | `#1C1A2E` (card gradient top `#1E1C35`) |
| Hover surface | `#252542` |
| Border / subtle | `#3D3B55` / `#2A2840` |
| Text primary / secondary / muted | `#FFFFFF` / `#9B98B0` / `#6B6B80` |
| Accent / hover / light | `#6750A4` / `#7F67BE` / `#9A86D4` |
| Radii | 6 / 8 / 12 / 16 px |
| Headings | Space Grotesk 500–700 |
| Body | Inter 400–600 |

Replace the current `#6366F1` indigo and `#0B0A1A` page bg. Bundle the two
fonts locally (copy from `desktop/tunnelwand-desktop/static/fonts/`) so the site
does not depend on Google Fonts. Buttons: 44 px min height, 8 px radius,
primary = accent fill, secondary = 1 px `#3D3B55` outline. Cards: 1 px
`#2A2840` border, no left-border accents, no gradient washes. Icons: inline
stroke SVG only — no emoji.

## 4. Landing page (`/`) — sections in order

1. **Nav** — logo, How it works, Features, Docs, GitHub, `Download` button.
2. **Hero**
   - Tags: `Open source` · `Local network only` · `No account`
   - H1: *Your desktop's video library, on your phone.*
   - Sub: *TunnelWand runs on your computer and streams the videos on your
     computer to your Android phone over Wi-Fi. Nothing leaves your home network.*
   - Primary CTA: `Download for {DetectedOS}` (see §6). Secondary: `Get the Android app`.
   - Under CTAs: `Detected {OS} · Windows · macOS · All downloads` (links).
   - Right: illustration of desktop window → phone (pure CSS/SVG, no screenshot until real ones exist).
3. **Two apps, one network** — two cards: *TunnelWand Desktop* (server; Windows 10+, macOS 12+, Linux AppImage/.deb) and *TunnelWand for Android* (client; Android 8.0+, APK; iOS tagged "planned", dashed).
4. **How it works** — 01 Install the desktop app · 02 Scan the QR code (or type the address, pairing code and fingerprint) · 03 Press play.
5. **Benefits** (4 cards): Plays your files as they are · A real library, not a file list · Streams over your Wi-Fi · Private by construction.
6. **Download strip** — *Free. No sign-up.* + version + primary/secondary CTA.
7. **Footer** — © year, Apache 2.0, Docs, Changelog, GitHub, Report a bug.

Exact copy is in the design canvas; treat it as the source of truth.

## 5. Download page (`/download`)

1. Header: *Get TunnelWand* + *You need both: the desktop app on the computer holding your videos, and the Android app on your phone.*
2. **Recommended card** (accent border): detected OS, primary asset button, one alternate asset, `v{version} · {size} MB`.
   On Android visitors the recommended card becomes the APK.
3. **Desktop** grid — one card per OS, each with up to three rows:
   - Windows: `.msi` installer (x64) · portable `.exe` · `winget install TunnelWand` (copy)
   - macOS: `.dmg` arm64 · `.dmg` x86_64 · `brew install --cask tunnelwand` (copy)
   - Linux: AppImage x86_64 · `.deb` · `.rpm`
   Package-manager rows are **hidden until the package actually exists** (`data-channel` flag, see §7).
4. **Phone** — Android card (APK direct + QR to the APK URL; Google Play row hidden until listed) and a dashed **iOS** card: *Not available yet. Follow the repository…*
5. **Verify your download** (SHA-256 link to the release) and **Build from source** (link to repo README).

## 6. OS detection (`script.js`)

```
detectOS():
  UA contains "Android"                     -> android
  Platform/UA "Win"                          -> windows
  Platform "Mac" (and not touch/iPad)        -> mac
  UA contains "Linux" or "X11"               -> linux
  iPhone/iPad                                -> ios
  else                                       -> unknown
```
- Use `navigator.userAgentData.platform` first when available, then `navigator.platform` / UA.
- macOS arch: can't be detected reliably; default the primary button to **Apple Silicon** and show Intel as the alternate.
- `unknown` / `ios`: primary button becomes `All downloads` linking to `/download`; the recommended card shows all three desktop cards with no highlight.
- Detection only changes the label + href of the primary buttons and which card gets `.recommended`; all other links are always rendered (no JS required to download).

## 7. Release assets & data source

Releases live on GitHub Releases of the main repo (tag `vX.Y.Z`). Asset naming contract (Tauri bundle outputs renamed in CI):

```
TunnelWand_{ver}_x64-setup.msi
TunnelWand_{ver}_x64-portable.exe
TunnelWand_{ver}_aarch64.dmg
TunnelWand_{ver}_x64.dmg
TunnelWand_{ver}_amd64.AppImage
TunnelWand_{ver}_amd64.deb
TunnelWand_{ver}_x86_64.rpm
TunnelWand_{ver}_android.apk
SHA256SUMS.txt
```

The site reads `frontend/releases.json`, regenerated by CI on each release (no client-side GitHub API calls → no rate limits, works offline-cached):

```json
{
  "version": "0.3.0",
  "date": "2026-08-20",
  "notes": "https://github.com/{org}/tunnelwand/releases/tag/v0.3.0",
  "checksums": "https://github.com/{org}/tunnelwand/releases/download/v0.3.0/SHA256SUMS.txt",
  "assets": {
    "windows-msi":   {"url": "...", "size_mb": 48},
    "windows-exe":   {"url": "...", "size_mb": 46},
    "mac-arm64":     {"url": "...", "size_mb": 40},
    "mac-x64":       {"url": "...", "size_mb": 42},
    "linux-appimage":{"url": "...", "size_mb": 45},
    "linux-deb":     {"url": "...", "size_mb": 44},
    "linux-rpm":     {"url": "...", "size_mb": 44},
    "android-apk":   {"url": "...", "size_mb": 18}
  },
  "channels": {"winget": false, "homebrew": false, "play": false}
}
```

`script.js` fills every `[data-asset="<key>"]` element's `href`, `[data-size]`
and `[data-version]`, and hides any `[data-channel="<name>"]` row whose flag is
false. If `releases.json` fails to load, links fall back to the
`/releases/latest` page so nothing is a dead `#`.

## 8. Non-functional

- No analytics, no third-party scripts, no cookies (matches "no telemetry" claim).
- Lighthouse ≥ 95 on performance/accessibility; total page weight < 300 KB excluding fonts.
- Responsive breakpoints: 1200 / 900 / 600 px. At ≤ 600 px: single-column, full-width CTAs, hero illustration collapses to the small desktop→phone glyph (see phone artboard).
- Keyboard-navigable nav and mobile menu; visible focus rings using `#9A86D4`.
- `<meta>` OG/Twitter tags with a 1200×630 card in brand colors.
- Respect `prefers-reduced-motion` for the reveal animations.

## 9. Out of scope for v1

Hosted docs, blog, newsletter, screencast/remote-input marketing, iOS/Play
store badges, localisation, light theme.

## 10. Acceptance checklist

- [ ] Every download button resolves to a real asset or `/releases/latest` (no `#`)
- [ ] OS detection verified on Windows, macOS, Linux, Android, iPhone, and a UA with no match
- [ ] Copy contains no screencast / WebRTC / remote-input / iOS-availability claims
- [ ] Brand tokens match `app.css`; Inter/Space Grotesk served locally
- [ ] `releases.json` generated by the release workflow and committed/deployed
- [ ] Phone layout checked at 390 px; no horizontal scroll
- [ ] `docs/architecture.md` feature status unchanged (site makes no new product claims)
