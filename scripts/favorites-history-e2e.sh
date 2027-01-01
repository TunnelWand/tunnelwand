#!/usr/bin/env bash
#
# favorites-history-e2e.sh — Favorites + History API edge-case e2e.
#
# Complements scripts/api-edge-cases.sh (which covers auth/pairing/traversal)
# and scripts/api-smoke-test.sh (happy-path sanity GETs) by exercising the
# unhappy / boundary paths of the Favorites and History endpoints:
#   Favorites: GET/POST/DELETE /api/v1/favorites, GET /api/v1/favorites/status
#   History:   GET /api/v1/history, /history/recent, /history/continue,
#              POST /history/progress, DELETE /history/:id
#
# It pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed. Some cases (favorite/history against a REAL video) are skipped
# gracefully if no video is found in the configured library — run
# scripts/fetch-test-media.sh and scan it in the desktop app first if you
# want full coverage of those cases.
#
# Usage:   ./scripts/favorites-history-e2e.sh [BASE_URL]   (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build with test-media scanned
#           for full coverage (best-effort otherwise).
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

# gstat <path> <token-or-empty> [extra curl args...]  -> HTTP status (body in /tmp/twfh_body)
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twfh_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> <token>  -> HTTP status (body in /tmp/twfh_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twfh_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# npost <path> <token>  -> HTTP status, no body
npost(){ local path="$1" tok="$2"; curl -sS -o /tmp/twfh_body -w '%{http_code}' -X POST -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# ndelete <path> <token>  -> HTTP status, no body
ndelete(){ local path="$1" tok="$2"; curl -sS -o /tmp/twfh_body -w '%{http_code}' -X DELETE -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"fav-hist-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twfh_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — most cases require a token, will skip"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

if [ -z "$TOKEN" ]; then
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# Try to find a real video path in the library for the cases that need one.
VIDEO=""
gstat '/api/v1/browse?path=' "$TOKEN" >/dev/null
for root in $(jq -r '(.items // .entries // []) | .[].path // empty' /tmp/twfh_body 2>/dev/null); do
  gstat "/api/v1/browse?path=${root}" "$TOKEN" >/dev/null
  cand=$(jq -r '(.items // .entries // []) | map(select((.is_dir|not))) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twfh_body 2>/dev/null)
  if [ -n "$cand" ]; then VIDEO="$cand"; break; fi
  for sub in $(jq -r '(.items // .entries // []) | map(select(.is_dir)) | .[].path // empty' /tmp/twfh_body 2>/dev/null); do
    gstat "/api/v1/browse?path=${sub}" "$TOKEN" >/dev/null
    cand=$(jq -r '(.items // .entries // []) | map(select((.is_dir|not))) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twfh_body 2>/dev/null)
    [ -n "$cand" ] && { VIDEO="$cand"; break; }
  done
  [ -n "$VIDEO" ] && break
done
if [ -n "$VIDEO" ]; then ok "found library video for fixture: $VIDEO"; else skip "no video found in library — run scripts/fetch-test-media.sh + scan, some cases will skip"; fi
VENC=""; [ -n "$VIDEO" ] && VENC=$(printf '%s' "$VIDEO" | jq -sRr @uri)

# ── 1. Favorites — validation ────────────────────────────────────────────────
section "Favorites — validation"
expect "$(gstat '/api/v1/favorites/status' "$TOKEN")" "favorites/status missing path/video_id" 400 422
expect "$(gstat '/api/v1/favorites/status?path=' "$TOKEN")" "favorites/status empty path" 400 422
# adding a favorite for a nonexistent/invalid path: canonicalize fails -> 400
expect "$(jpost '/api/v1/favorites?path=%2Fdoes%2Fnot%2Fexist_xyz.mp4' '' "$TOKEN")" "add favorite for nonexistent path" 400 403 404
# a path that is syntactically odd (no leading slash, garbage) is also rejected
expect "$(jpost '/api/v1/favorites?path=not-a-real-path-at-all' '' "$TOKEN")" "add favorite for garbage path" 400 403 404
# removing a favorite never added is idempotent 200 (handler returns
# success:true / is_favorited:false whether or not the video/favorite exists)
expect "$(ndelete '/api/v1/favorites?path=%2Fdoes%2Fnot%2Fexist_xyz.mp4' "$TOKEN")" "remove favorite never added (idempotent)" 200

# ── 2. Favorites — real video lifecycle (only if we found one) ──────────────
if [ -n "$VIDEO" ]; then
  section "Favorites — lifecycle against a real video"
  expect "$(gstat "/api/v1/favorites/status?path=${VENC}" "$TOKEN")" "status before add" 200
  is_fav=$(jq -r '.is_favorited' /tmp/twfh_body)
  ok "status before add → is_favorited=$is_fav"

  expect "$(jpost "/api/v1/favorites?path=${VENC}" '' "$TOKEN")" "add favorite" 200
  expect "$(gstat "/api/v1/favorites/status?path=${VENC}" "$TOKEN")" "status after add" 200
  expect "$(jq -r '.is_favorited' /tmp/twfh_body)" "is_favorited true after add" true

  expect "$(jpost "/api/v1/favorites?path=${VENC}" '' "$TOKEN")" "add favorite AGAIN (idempotent, no duplicate/unique-violation error)" 200

  expect "$(gstat /api/v1/favorites "$TOKEN")" "GET /favorites lists it" 200
  found=$(jq --arg p "$VIDEO" '[.[] | select(.video_path == $p)] | length' /tmp/twfh_body 2>/dev/null || echo 0)
  [ "${found:-0}" -ge 1 ] && ok "favorite appears in list" || bad "favorite missing from list" "$(cat /tmp/twfh_body | head -c 300)"

  expect "$(ndelete "/api/v1/favorites?path=${VENC}" "$TOKEN")" "remove favorite" 200
  expect "$(gstat "/api/v1/favorites/status?path=${VENC}" "$TOKEN")" "status after remove" 200
  expect "$(jq -r '.is_favorited' /tmp/twfh_body)" "is_favorited false after remove" false

  expect "$(ndelete "/api/v1/favorites?path=${VENC}" "$TOKEN")" "remove favorite AGAIN (idempotent)" 200
else
  skip "favorites lifecycle (no video)"
fi

# ── 3. History — empty state ────────────────────────────────────────────────
section "History — empty / graceful responses"
expect "$(gstat /api/v1/history/recent "$TOKEN")" "GET /history/recent (never errors, empty ok)" 200
recent_type=$(jq -r 'type' /tmp/twfh_body 2>/dev/null)
[ "$recent_type" = "array" ] && ok "history/recent → array (len=$(jq 'length' /tmp/twfh_body))" || bad "history/recent unexpected shape: $recent_type"

expect "$(gstat /api/v1/history/continue "$TOKEN")" "GET /history/continue (never errors, empty ok)" 200
cont_type=$(jq -r 'type' /tmp/twfh_body 2>/dev/null)
[ "$cont_type" = "array" ] && ok "history/continue → array (len=$(jq 'length' /tmp/twfh_body))" || bad "history/continue unexpected shape: $cont_type"

expect "$(gstat /api/v1/history "$TOKEN")" "GET /history" 200
ok "history entries=$(jq -r '.total // (.entries|length) // 0' /tmp/twfh_body 2>/dev/null)"

# ── 4. History — progress validation ─────────────────────────────────────────
section "History — progress validation"
expect "$(jpost '/api/v1/history/progress' '{"position":1000,"duration":60000}' "$TOKEN")" "progress missing path/video_id" 400 422
if [ -n "$VIDEO" ]; then
  # Handler clamps negative position/duration to 0 via .max(0) rather than
  # rejecting them outright — NOT a 400/422. Assert the observed (lenient)
  # behavior so a future tightening of validation is caught as a diff here.
  expect "$(jpost "/api/v1/history/progress?path=${VENC}" '{"position":-5000,"duration":60000,"is_completed":false}' "$TOKEN")" "progress negative position (clamped to 0, not rejected)" 200
  # progress > duration: handler does not validate this relationship at all
  expect "$(jpost "/api/v1/history/progress?path=${VENC}" '{"position":999999999,"duration":1000,"is_completed":false}' "$TOKEN")" "progress > duration (not validated, accepted)" 200
  expect "$(jpost "/api/v1/history/progress?path=${VENC}" '{"position":5000,"duration":60000,"is_completed":false}' "$TOKEN")" "progress normal write" 200
else
  skip "progress boundary cases (no video)"
fi
expect "$(jpost '/api/v1/history/progress?path=%2Fdoes%2Fnot%2Fexist_xyz.mp4' '{"position":1000,"duration":60000}' "$TOKEN")" "progress for nonexistent video path" 400 403 404

# ── 5. History — delete ──────────────────────────────────────────────────────
section "History — delete"
# NOTE: delete_history_entry issues a plain DELETE with no rowcount check, so
# deleting a nonexistent history id is NOT a 404 — it succeeds (204) whether
# or not a row existed. Assert the observed (idempotent) behavior.
expect "$(ndelete /api/v1/history/999999999 "$TOKEN")" "delete nonexistent history id (idempotent, not 404)" 204
expect "$(ndelete /api/v1/history/not-an-integer "$TOKEN")" "delete history with non-numeric id" 400 404 422

if [ -n "$VIDEO" ]; then
  jpost "/api/v1/history/progress?path=${VENC}" '{"position":3000,"duration":60000,"is_completed":false}' "$TOKEN" >/dev/null
  gstat "/api/v1/history/recent" "$TOKEN" >/dev/null
  entry_id=$(jq -r --arg p "$VIDEO" '[.[] | select(.video_path == $p)][0].id // empty' /tmp/twfh_body 2>/dev/null)
  if [ -n "$entry_id" ] && [ "$entry_id" != "null" ]; then
    expect "$(ndelete "/api/v1/history/${entry_id}" "$TOKEN")" "delete real history entry" 204
  else
    skip "delete real history entry (couldn't resolve entry id)"
  fi
else
  skip "delete real history entry (no video)"
fi

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
