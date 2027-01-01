#!/usr/bin/env bash
# API smoke test for TunnelWand v1.0 HTTP endpoints.
#
# Hits every endpoint added during the v1.0 wiring pass against a running
# desktop server. Useful as a sanity check after deploying a new build,
# and as a starting point for full end-to-end testing.
#
# Usage:
#   ./scripts/api-smoke-test.sh [BASE_URL] [PAIRING_CODE]
#
# Defaults:
#   BASE_URL=https://127.0.0.1:3030
#   PAIRING_CODE=<must be supplied>
#
# Requires: curl, jq

set -euo pipefail

# The desktop serves HTTPS with a self-signed certificate, so curl cannot check
# it. Only point this at your own machine.
curl(){ command curl -k "$@"; }

BASE_URL="${1:-https://127.0.0.1:3030}"
PAIRING_CODE="${2:-${PAIRING_CODE:-}}"

if [[ -z "$PAIRING_CODE" ]]; then
  echo "ERROR: supply a pairing code. Generate one via the desktop Pair screen."
  echo "Usage: $0 [BASE_URL] [PAIRING_CODE]"
  exit 1
fi

pass() { printf '  \033[32mok\033[0m  %s\n' "$1"; }
fail() { printf '  \033[31mFAIL\033[0m %s\n' "$1"; exit 1; }
section() { printf '\n\033[1m== %s ==\033[0m\n' "$1"; }

# ----------------------------------------------------------------------
# Health
# ----------------------------------------------------------------------
section "Server health"
curl -fsS "$BASE_URL/health" >/dev/null && pass "GET /health"

# ----------------------------------------------------------------------
# Auth
# ----------------------------------------------------------------------
section "Auth (device pairing)"
PAIR_RESP=$(curl -fsS -X POST "$BASE_URL/api/v1/auth/pair" \
  -H 'Content-Type: application/json' \
  -d "{\"pairing_code\":\"$PAIRING_CODE\",\"device_name\":\"smoke-test\"}")
TOKEN=$(echo "$PAIR_RESP" | jq -r '.token // .access_token // empty')
REFRESH=$(echo "$PAIR_RESP" | jq -r '.refresh_token // empty')
[[ -n "$TOKEN" ]] || fail "POST /api/v1/auth/pair (no token)"
pass "POST /api/v1/auth/pair"

AUTH=(-H "Authorization: Bearer $TOKEN")

# ----------------------------------------------------------------------
# New v1.0 endpoints (wired during cleanup pass)
# ----------------------------------------------------------------------
section "Audit log"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/auditlog?limit=5" | jq '. | length' >/dev/null \
  && pass "GET /api/v1/auditlog"

section "Notifications"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/notifications" >/dev/null \
  && pass "GET /api/v1/notifications"
curl -fsS "${AUTH[@]}" -X POST "$BASE_URL/api/v1/notifications/read" >/dev/null \
  && pass "POST /api/v1/notifications/read"

section "Downloads"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/downloads" >/dev/null \
  && pass "GET /api/v1/downloads"

section "Clips"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/clips" >/dev/null \
  && pass "GET /api/v1/clips"

section "Chat"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/chat/devices" >/dev/null \
  && pass "GET /api/v1/chat/devices"

section "Video info (duration/subtitles/chapters)"
# Best-effort: only runs if test-media/video is present and scanned (see
# scripts/README-test-media.md). Skips quietly otherwise so this script
# still passes on a bare checkout.
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CHAPTERED="$REPO_ROOT/test-media/video/chaptered.mkv"
PLAIN_MP4="$REPO_ROOT/test-media/video/bbb_h264_720p_2mb.mp4"
urlencode() { python3 -c "import sys,urllib.parse;print(urllib.parse.quote(sys.argv[1], safe=''))" "$1"; }
if [[ -f "$CHAPTERED" ]]; then
  RESP=$(curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/videos/$(urlencode "$CHAPTERED")")
  CHAPTER_COUNT=$(echo "$RESP" | jq '.chapters | length')
  [[ "$CHAPTER_COUNT" -gt 0 ]] || fail "GET /api/v1/videos/{id} (chaptered.mkv) — expected chapters, got $CHAPTER_COUNT"
  pass "GET /api/v1/videos/{id} (chaptered.mkv) — $CHAPTER_COUNT chapter(s)"
else
  echo "  skip  chaptered.mkv not found (run scripts/fetch-test-media.sh)"
fi
if [[ -f "$PLAIN_MP4" ]]; then
  RESP=$(curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/videos/$(urlencode "$PLAIN_MP4")")
  CHAPTER_COUNT=$(echo "$RESP" | jq '.chapters | length')
  [[ "$CHAPTER_COUNT" -eq 0 ]] || fail "GET /api/v1/videos/{id} (no-chapter fixture) — expected empty chapters, got $CHAPTER_COUNT"
  pass "GET /api/v1/videos/{id} (no-chapter fixture) — empty chapters array, no error"
else
  echo "  skip  bbb_h264_720p_2mb.mp4 not found (run scripts/fetch-test-media.sh)"
fi

# ----------------------------------------------------------------------
# Already-working v1.0 endpoints (sanity)
# ----------------------------------------------------------------------
section "Favorites / History / Library (sanity)"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/favorites" >/dev/null && pass "GET /api/v1/favorites"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/history" >/dev/null && pass "GET /api/v1/history"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/browse?path=" >/dev/null && pass "GET /api/v1/browse"

section "Watch Together"
curl -fsS "${AUTH[@]}" "$BASE_URL/api/v1/syncplay/sessions" >/dev/null \
  && pass "GET /api/v1/syncplay/sessions"

# ----------------------------------------------------------------------
# Cleanup (optional): revoke the smoke-test pairing
# ----------------------------------------------------------------------
section "Cleanup"
curl -fsS "${AUTH[@]}" -X POST "$BASE_URL/api/v1/auth/revoke" \
  -H 'Content-Type: application/json' \
  -d "{\"refresh_token\":\"$REFRESH\"}" >/dev/null \
  && pass "POST /api/v1/auth/revoke (smoke-test device)"

printf '\n\033[1;32mAll smoke tests passed.\033[0m\n'
