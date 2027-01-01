# TunnelWand

Distributed video streaming platform: desktop server (Rust + Tauri) streams to Android client (Kotlin + Compose) via a REST API over HTTP range requests.

## Rules

- After making any code changes (new files, new routes, new features, schema changes, dependency changes, etc.), update the relevant doc files:
  - `docs/architecture.md` -- if APIs, protocols, data flows, or feature status changed
  - `docs/reference/desktop.md` -- if desktop directory structure, types, schema, dependencies, or key files changed
  - `docs/reference/android.md` -- if Android directory structure, Room schema, nav routes, dependencies, or key files changed
- Mark completed features in the "Feature Status" / "Planned" sections when done

## Docs

Read these before working on the codebase:

- `docs/architecture.md` -- system overview, API reference, signaling protocol, data flows, feature status
- `docs/reference/desktop.md` -- Rust/Tauri/SvelteKit backend: directory structure, types, DB schema, key files
- `docs/reference/android.md` -- Kotlin/Compose mobile: directory structure, Room schema, nav routes, key files
- `docs/testing/e2e-flow-catalog.md` -- central backlog of Android, desktop, API, and cross-device E2E flows
- `docs/release/play-store-compliance.md` -- Google Play requirements, data safety answers, permission rationale; update when permissions, data handling, or account features change
- `web/tunnelwand.com/frontend/` -- static marketing site plus `/privacy`, `/terms`, `/licenses`, `/delete-account`; the Android app links to these paths
- `docs/skills/maestro-e2e/SKILL.md` -- Maestro Android E2E workflow and YAML conventions

## Project Structure

- `desktop/` -- Tauri app (Rust backend + SvelteKit frontend)
- `mobile/android/tunnelwand-stream/` -- Android app (Kotlin + Jetpack Compose)
- `web/backend/` -- Go backend (Hertz + pgx + PASETO auth, Clean Architecture)

## E2E / Maestro

- Use `docs/skills/maestro-e2e/SKILL.md` when adding, reviewing, or debugging Android Maestro flows.
- Canonical server-backed Maestro flows live in `mobile/android/maestro/`.
- Backend-free component smokes live in `mobile/android/tunnelwand-stream/.maestro/`.
- Optional nondeterministic flows live in `mobile/android/tunnelwand-stream/.maestro-optional/`.
- After adding or renaming a Maestro flow, update `mobile/android/maestro/README.md`, `docs/testing/e2e-android.md`, and `docs/testing/e2e-flow-catalog.md`.

## Key Paths

- Desktop entry: `desktop/tunnelwand-desktop/src-tauri/src/lib.rs`
- Desktop routes: `desktop/tunnelwand-desktop/src-tauri/src/features/server/router.rs`
- Android entry: `mobile/android/tunnelwand-stream/app/src/main/java/com/tunnelwand/TunnelWandApp.kt`
- Android nav: `mobile/android/tunnelwand-stream/app/src/main/java/com/tunnelwand/navigation/TunnelWandNavHost.kt`
- Backend entry: `web/backend/cmd/main.go`
- Backend router: `web/backend/internal/app/router.go`
- Backend auth feature: `web/backend/internal/app/features/auth/`
