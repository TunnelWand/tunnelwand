# TunnelWand Android Testing

## Unit Tests And Lint

What CI runs (`.github/workflows/android.yml`; it also minifies the release build
and runs `scripts/check_r8_release.py`):

```sh
./gradlew testDebugUnitTest lint
```

## Compose Instrumentation Tests

Not run in CI. Some are out of date with the current UI; see the note at the top
of [`docs/testing/e2e-android.md`](../../../docs/testing/e2e-android.md).

Run on a connected Android device or emulator:

```sh
./gradlew :app:connectedDebugAndroidTest
```

Run only the debug android-test compile check:

```sh
./gradlew :app:compileDebugAndroidTestKotlin
```

## Maestro Smoke Tests

Maestro must be installed separately before these flows can run.

Install:

```sh
curl -Ls "https://get.maestro.mobile.dev" | bash
```

Run the whole folder against a connected device or emulator (`.maestro/disabled/`
is not descended into):

```bash
maestro test .maestro
```

Run one flow:

```bash
maestro test .maestro/qr-scanner-entry-smoke.yaml
```

The account smokes are in `.maestro/disabled/` while accounts are off. The
Connect Hub has no backend-free smoke, because a clean install goes through
onboarding; see `mobile/android/maestro/README.md`. Google sign-in has no
Maestro flow for the same reason as the account smokes. Only
`download-location-picker-entry.yaml` remains in `.maestro-optional/`.
