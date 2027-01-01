# Building Standalone TunnelWand Packages

How to build the desktop app as a distributable AppImage, DEB, or RPM package.

For dev mode (hot reload, no packaging) see the root `README.md`.

Install the frontend dependencies once (`npm install` in
`desktop/tunnelwand-desktop/`). The build runs `npm run build` first, which fails
if `VITE_BACKEND_URL` is set to an origin not listed in `connect-src` in
`tauri.conf.json`. Output paths below are relative to `src-tauri/`.

---

## Build AppImage (universal Linux, portable)

```bash
cd desktop/tunnelwand-desktop
npm run tauri build -- --bundles appimage
```

Output: `target/release/bundle/appimage/TunnelWand_0.2.0_amd64.AppImage`

Users just `chmod +x` and run — no install required.

## Build DEB (Ubuntu/Debian)

```bash
cd desktop/tunnelwand-desktop
npm run tauri build -- --bundles deb
```

Output: `target/release/bundle/deb/TunnelWand_0.2.0_amd64.deb`

Install: `sudo dpkg -i TunnelWand_0.2.0_amd64.deb` (or `sudo apt install ./TunnelWand_0.2.0_amd64.deb`).

## Build RPM (Fedora/RHEL)

```bash
cd desktop/tunnelwand-desktop
npm run tauri build -- --bundles rpm
```

Output: `target/release/bundle/rpm/TunnelWand-0.2.0-1.x86_64.rpm`

Install: `sudo rpm -i TunnelWand-0.2.0-1.x86_64.rpm` (or `sudo dnf install ./TunnelWand-0.2.0-1.x86_64.rpm`).

---

## Customising the Bundle

Edit `desktop/tunnelwand-desktop/src-tauri/tauri.conf.json` for app name, identifier, icons, deb dependencies, etc. The identifier also names the data directory (it is repeated in
`features/settings/persistence.rs`).

```json
{
  "productName": "TunnelWand",
  "identifier": "com.tunnelwand.desktop",
  "bundle": {
    "linux": {
      "deb": { "depends": [] }
    }
  }
}
```

---

## File Locations After Install

**AppImage** — portable, runs from wherever you put it.

**DEB / RPM (system install)**
- Binary: `/usr/bin/tunnelwand-desktop`
- Desktop entry: `/usr/share/applications/TunnelWand.desktop`
- Icon: `/usr/share/icons/hicolor/*/apps/tunnelwand-desktop.png`

Data (all install types): `~/.local/share/com.tunnelwand.desktop/` — settings,
SQLite database, TLS key, thumbnails, scans and clips. The token signing key is
in the OS keyring.

---

## Uninstall

- **AppImage** — delete the `.AppImage` file
- **DEB** — `sudo apt remove tunnel-wand`
- **RPM** — `sudo dnf remove TunnelWand`
