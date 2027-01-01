#!/usr/bin/env bash
#
# maestro-pair.sh — autonomously pair an Android device/emulator with the desktop
# for Maestro e2e, with no human reading the desktop Pair screen.
#
# It fetches a fresh pairing code and the certificate fingerprint from the
# desktop's DEV-ONLY, loopback-only endpoint (GET /api/v1/auth/pair-code —
# compiled into debug builds only) and runs flow 166, which goes through
# onboarding and pairs by manual entry. After this, the device stays paired, so
# the server-backed flows just relaunch into the app — no code.
#
# Clears the app's data on the device first (166 uses clearState: true).
#
# Usage:
#   scripts/maestro-pair.sh <device-serial> [device-server] [code-endpoint]
#
#   device-serial   adb serial, e.g. emulator-5554 (see `adb devices`)
#   device-server   host:port the DEVICE uses to reach the desktop
#                   (default 10.0.2.2:5697 — the emulator's alias for the host;
#                    for a physical device use the desktop's LAN IP:port)
#   code-endpoint   base URL THIS host uses to fetch the code
#                   (default https://127.0.0.1:5697)
#
# Requires: maestro, adb, curl, python3. Desktop must be a debug build (so the
# pair-code endpoint exists) with the test-media library scanned.
set -euo pipefail

DEVICE="${1:?usage: maestro-pair.sh <device-serial> [device-server] [code-endpoint]}"
SERVER="${2:-10.0.2.2:5697}"
CODE_EP="${3:-https://127.0.0.1:5697}"
FLOW="$(dirname "$0")/../mobile/android/maestro/166-onboarding-first-run-pair.yaml"

# -k: the desktop certificate is self-signed, and this is a loopback call.
INFO=$(curl -fsSk --max-time 5 "$CODE_EP/api/v1/auth/pair-code")
read -r CODE CERT < <(python3 -c \
  "import sys,json;d=json.load(sys.stdin);print(d['pairing_code'],d['cert_sha256'])" <<<"$INFO")
echo "paired-code: $CODE   device=$DEVICE   server=$SERVER"

maestro --device "$DEVICE" test \
  --env SERVER="$SERVER" --env PAIRING_CODE="$CODE" --env CERT_SHA256="$CERT" "$FLOW"
