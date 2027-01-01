#!/usr/bin/env bash
#
# api-edge-cases.sh — desktop HTTP API edge-case / security e2e.
#
# Complements scripts/api-smoke-test.sh (happy-path GETs) and
# scripts/happy-path-e2e.sh (full journey) by asserting the *unhappy* paths:
# auth failures, path traversal, input validation, range requests, and rate
# limiting. It pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is needed.
#
# NOTE: the library root is browsed with an EMPTY path. `?path=/` is the
# filesystem root and is (correctly) denied as outside the library.
#
# Usage:   ./scripts/api-edge-cases.sh [BASE_URL]      (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build with test-media scanned.
# Reports every case; exits 1 if any FAIL.
set -uo pipefail

# The desktop serves HTTPS with a self-signed certificate, so curl cannot check
# it. Only point this at your own machine.
curl(){ command curl -k "$@"; }

BASE_URL="${1:-${BASE_URL:-https://127.0.0.1:3030}}"
RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; BLD=$'\033[1m'; RST=$'\033[0m'
PASS=0; FAIL=0; SKIP=0
section(){ printf "\n${BLD}== %s ==${RST}\n" "$1"; }
ok(){   printf "  ${GRN}ok${RST}    %s\n" "$1"; PASS=$((PASS+1)); }
bad(){  printf "  ${RED}FAIL${RST}  %s\n" "$1"; [ -n "${2:-}" ] && printf "        ↳ %s\n" "$2"; FAIL=$((FAIL+1)); }
skip(){ printf "  ${YEL}skip${RST}  %s\n" "$1"; SKIP=$((SKIP+1)); }
expect(){ local a="$1" l="$2"; shift 2; for c in "$@"; do [ "$a" = "$c" ] && { ok "$l → $a"; return; }; done; bad "$l (got '$a', want $*)"; }
refute(){ local a="$1" l="$2" f="$3"; [ "$a" != "$f" ] && ok "$l → $a (not $f)" || bad "$l returned forbidden $f"; }

# gstat <path> <token-or-empty> [extra curl args...]  -> HTTP status
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /dev/null -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status (body in /tmp/twedge_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twedge_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# npost <path> <token>  -> HTTP status (no body, like the smoke revoke)
npost(){ local path="$1" tok="$2"; curl -sS -o /tmp/twedge_body -w '%{http_code}' -X POST -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"edge-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twedge_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — token cases limited"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

# ── 1. Auth: protected routes reject missing/bad tokens ──────────────────────
section "Auth — protected routes"
expect "$(gstat '/api/v1/browse?path=' '')"                  "GET /browse without token" 401
expect "$(gstat '/api/v1/browse?path=' 'garbage.token.here')" "GET /browse malformed token" 401
expect "$(gstat /api/v1/history '')"                         "GET /history without token" 401
expect "$(gstat /api/v1/clips '')"                           "GET /clips without token" 401
[ -n "$TOKEN" ] && expect "$(gstat '/api/v1/browse?path=' "$TOKEN")" "GET /browse WITH token (control)" 200

# ── 2. Pairing edge cases ────────────────────────────────────────────────────
section "Pairing"
expect "$(jpost /api/v1/auth/pair '{"pairing_code":"ZZZZ-ZZZZ","device_name":"x"}')" "invalid code" 400 401 403
expect "$(jpost /api/v1/auth/pair '{"pairing_code":"","device_name":"x"}')"          "empty code"   400 401 403
expect "$(jpost /api/v1/auth/pair '{"device_name":"x"}')"                            "missing code" 400 422
expect "$(jpost /api/v1/auth/pair 'not-json')"                                       "malformed JSON" 400 415 422
if [ "$HAVE_DEV" = 1 ]; then
  r=$(mint)
  c1=$(jpost /api/v1/auth/pair "$(jq -nc --arg c "$r" '{pairing_code:$c,device_name:"reuse1"}')")
  c2=$(jpost /api/v1/auth/pair "$(jq -nc --arg c "$r" '{pairing_code:$c,device_name:"reuse2"}')")
  expect "$c1" "code consumed on 1st use" 200
  expect "$c2" "reused code rejected" 400 401 403
fi

# ── 3. Refresh + revoke (refresh-token lifecycle) ────────────────────────────
# /refresh and /revoke operate on REFRESH tokens. Refresh rotates (old token is
# invalidated); revoke kills the session, and its access token with it.
section "Refresh & revoke"
if [ "$HAVE_DEV" = 1 ]; then
  c=$(mint)
  jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c,device_name:"rt"}')" >/dev/null
  RT=$(jq -r '.refresh_token // empty' /tmp/twedge_body)
  AT=$(jq -r '.token // .access_token // empty' /tmp/twedge_body)
  if [ -n "$RT" ]; then
    rc=$(jpost /api/v1/auth/refresh "$(jq -nc --arg t "$RT" '{refresh_token:$t}')")
    expect "$rc" "refresh with valid token" 200
    RT2=$(jq -r '.refresh_token // empty' /tmp/twedge_body)
    expect "$(jpost /api/v1/auth/refresh "$(jq -nc --arg t "$RT" '{refresh_token:$t}')")" "reusing rotated (old) refresh token rejected" 401 403
    expect "$(npost /api/v1/auth/revoke "$AT")"                                          "revoke without body rejected" 415 422 400
    expect "$(jpost /api/v1/auth/revoke '{"refresh_token":"bogus-nonexistent"}')"        "revoke unknown refresh token" 200 204 404
    if [ -n "$RT2" ]; then
      expect "$(jpost /api/v1/auth/revoke "$(jq -nc --arg t "$RT2" '{refresh_token:$t}')")" "revoke valid refresh token" 200 204
      expect "$(jpost /api/v1/auth/refresh "$(jq -nc --arg t "$RT2" '{refresh_token:$t}')")" "refresh with revoked token rejected" 401 403
    fi
    expect "$(gstat '/api/v1/browse?path=' "$AT")" "access token dies with its revoked session" 401
  else skip "refresh/revoke (pair response has no refresh_token)"; fi
fi

# ── 4. Security: path traversal & out-of-library access (all must be denied) ──
section "Security — traversal / out-of-library"
if [ -n "$TOKEN" ]; then
  refute "$(gstat /api/v1/video/../../../../../../etc/passwd "$TOKEN" --path-as-is)" "video ../../etc/passwd (raw)" 200
  refute "$(gstat '/api/v1/video/..%2f..%2f..%2f..%2f..%2fetc%2fpasswd' "$TOKEN")"   "video ..%2f..%2fetc (encoded)" 200
  refute "$(gstat '/api/v1/video/%2e%2e%2f%2e%2e%2fetc%2fpasswd' "$TOKEN")"          "video %2e%2e traversal" 200
  expect "$(gstat '/api/v1/browse?path=/' "$TOKEN")"        "browse?path=/ (fs root) denied" 403
  expect "$(gstat '/api/v1/browse?path=/etc' "$TOKEN")"     "browse?path=/etc denied" 403
  expect "$(gstat '/api/v1/browse?path=../../..' "$TOKEN")" "browse?path=../../.. denied" 403
  refute "$(gstat '/api/v1/thumbnail/..%2f..%2f..%2fetc%2fpasswd' "$TOKEN")" "thumbnail traversal" 200
else skip "traversal cases (no token)"; fi

# ── 5. Streaming: range / HEAD / 404 ─────────────────────────────────────────
section "Streaming — range / HEAD / 404"
if [ -n "$TOKEN" ]; then
  vid=""
  curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/browse?path=" -o /tmp/twedge_root 2>/dev/null
  for p in "" $(jq -r '(.entries // .items // .) | map(select(.is_dir or (.type//"")=="directory")) | .[].path // empty' /tmp/twedge_root 2>/dev/null); do
    curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/browse?path=${p}" -o /tmp/twedge_b 2>/dev/null
    vid=$(jq -r '(.entries // .items // .) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twedge_b 2>/dev/null)
    [ -n "$vid" ] && break
    for sub in $(jq -r '(.entries // .items // .) | map(select(.is_dir or (.type//"")=="directory")) | .[].path // empty' /tmp/twedge_b 2>/dev/null); do
      curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/browse?path=${sub}" -o /tmp/twedge_b2 2>/dev/null
      vid=$(jq -r '(.entries // .items // .) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twedge_b2 2>/dev/null)
      [ -n "$vid" ] && break
    done
    [ -n "$vid" ] && break
  done
  if [ -n "$vid" ]; then
    enc=$(printf '%s' "$vid" | jq -sRr @uri)
    expect "$(gstat "/api/v1/video/$enc" "$TOKEN" -I)"                              "HEAD valid video" 200 206
    expect "$(gstat "/api/v1/video/$enc" "$TOKEN" -H 'Range: bytes=0-99')"          "GET Range bytes=0-99" 206
    expect "$(gstat "/api/v1/video/$enc" "$TOKEN" -H 'Range: bytes=999999999-1000000000')" "Range beyond EOF" 416 206 200
  else skip "range tests (no video found — is test-media scanned?)"; fi
  expect "$(gstat '/api/v1/video/this_does_not_exist_xyz.mp4' "$TOKEN")" "GET nonexistent video" 403 404
else skip "streaming (no token)"; fi

# ── 6. Validation: bad bodies ────────────────────────────────────────────────
section "Validation"
if [ -n "$TOKEN" ]; then
  expect "$(jpost /api/v1/clips '{}' "$TOKEN")"       "POST /clips empty body" 400 422
  expect "$(jpost /api/v1/clips 'not-json' "$TOKEN")" "POST /clips malformed JSON" 400 415 422
  expect "$(jpost /api/v1/clips '{"video_path":"/x.mp4","start_ms":9000,"end_ms":1000}' "$TOKEN")" "POST /clips start>end" 400 422 404
else skip "validation (no token)"; fi

# ── 7. Rate limiting on /pair (10 / 60s) — LAST, it exhausts the window ──────
section "Rate limiting (/api/v1/auth/pair, ~10 per 60s)"
got429=0
for i in $(seq 1 16); do
  [ "$(jpost /api/v1/auth/pair '{"pairing_code":"ZZZZ-ZZZZ","device_name":"rl"}')" = 429 ] && { got429=1; break; }
done
[ "$got429" = 1 ] && ok "rapid pair attempts eventually return 429" || bad "no 429 after 16 rapid pair attempts"

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
