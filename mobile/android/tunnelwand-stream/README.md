# TunnelWand Android

## Run On Android Device

Run these from this directory (`mobile/android/tunnelwand-stream`). The build
needs JDK 17 and an Android SDK (`ANDROID_HOME` or `local.properties`).

See [`docs/reference/android.md`](../../../docs/reference/android.md) for the
module layout. Besides `:app` there is `:app-files` (TunnelWand Files).

Check the connected devices:

```bash
adb devices
```

Build the debug APK:

```bash
./gradlew :app:assembleDebug
```

Install on device `<device-serial>`:

```bash
adb -s <device-serial> install -r app/build/outputs/apk/debug/app-debug.apk
```

Launch the app:

```bash
adb -s <device-serial> shell am start -n com.tunnelwand/.MainActivity
```

If the app is already installed and you only want to open it, run only the launch command.

## Reset App Data

Use this when you want to test first-time login, onboarding, permissions, or pairing again:

```bash
adb -s <device-serial> shell pm clear com.tunnelwand
```

Then launch the app again:

```bash
adb -s <device-serial> shell am start -n com.tunnelwand/.MainActivity
```

## Network Note

The app talks to the desktop over HTTPS, trusting only the certificate
fingerprint learned at pairing; cleartext traffic is disabled in
`network_security_config.xml`. Accounts (the only use of `web/backend`) are off
in this release (`ACCOUNTS_ENABLED = false`).

## Maestro Smoke Tests

See [`TESTING.md`](TESTING.md). After installing the app, run the smokes that
match the current UI:

```bash
maestro test .maestro/onboarding-smoke.yaml
maestro test .maestro/qr-scanner-entry-smoke.yaml
```

`.maestro/disabled/` holds the account smokes; they move back when accounts are on.

Optional tests, which open nondeterministic system UI, are stored separately:

```bash
maestro test .maestro-optional
```
