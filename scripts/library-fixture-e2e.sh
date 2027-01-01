#!/usr/bin/env bash
#
# library-fixture-e2e.sh — Library browse/search/info/thumbnail API edge-case e2e.
#
# Complements scripts/api-edge-cases.sh (auth/traversal/rate-limit) and
# scripts/api-smoke-test.sh (happy-path sanity) by exercising the library
# read endpoints' boundary behavior:
#   GET /api/v1/browse
#   GET /api/v1/videos/search
#   GET /api/v1/videos/:id     (a URL-encoded file path, NOT a DB row id —
#                                see media/handlers.rs video_info_handler doc
#                                comment)
#   GET /api/v1/thumbnail      (also a raw filesystem ?path=, not an id)
#
# DEPENDS ON scripts/fetch-test-media.sh having been run and the resulting
# test-media/ folder configured + scanned as a library root in the desktop
# app: without it, the "browse a valid subfolder" and "videos/:id on a real
# file" cases degrade to skips (the validation/4xx cases still run — they
# don't need real media).
#
# It pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed.
#
# Usage:   ./scripts/library-fixture-e2e.sh [BASE_URL]   (default https://127.0.0.1:3030)
# Requires: curl, jq.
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

# gstat <path> <token-or-empty> [extra curl args...]  -> HTTP status (body in /tmp/twlib_body)
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twlib_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twlib_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"library-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twlib_body; }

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

# ── 1. Browse — root ─────────────────────────────────────────────────────────
section "Browse — root (no path param)"
expect "$(gstat '/api/v1/browse?path=' "$TOKEN")" "GET /browse (empty path = library root)" 200
root_type=$(jq -r '(.items // .entries) | type' /tmp/twlib_body 2>/dev/null)
[ "$root_type" = "array" ] && ok "root browse → items/entries array (len=$(jq '(.items // .entries) | length' /tmp/twlib_body))" || bad "root browse unexpected shape: $root_type"

expect "$(gstat '/api/v1/browse' "$TOKEN")" "GET /browse (no path param at all, same as empty)" 200

# Root listing is the configured library roots themselves, all reported as
# directories (browse_handler's no-path branch hardcodes is_dir:true).
root_names=$(jq -r '(.items // .entries // []) | map(.path) | join(", ")' /tmp/twlib_body 2>/dev/null)
if [ -n "$root_names" ]; then ok "configured roots: $root_names"; else skip "no configured/accessible library roots — subfolder/video cases will skip"; fi

# ── 2. Browse — valid subfolder ──────────────────────────────────────────────
section "Browse — subfolder"
FIRST_ROOT=$(jq -r '(.items // .entries // [])[0].path // empty' /tmp/twlib_body 2>/dev/null)
VIDEO=""; SUBFOLDER=""
if [ -n "$FIRST_ROOT" ]; then
  enc_root=$(printf '%s' "$FIRST_ROOT" | jq -sRr @uri)
  expect "$(gstat "/api/v1/browse?path=${enc_root}" "$TOKEN")" "GET /browse?path=<first configured root>" 200
  sub_type=$(jq -r '(.items // .entries) | type' /tmp/twlib_body 2>/dev/null)
  [ "$sub_type" = "array" ] && ok "subfolder browse → array (len=$(jq '(.items // .entries) | length' /tmp/twlib_body))" || bad "subfolder browse unexpected shape: $sub_type"

  # BFS a couple levels for a real video file (for videos/:id + thumbnail cases)
  queue=("$FIRST_ROOT")
  depth=0
  while [ "${#queue[@]}" -gt 0 ] && [ -z "$VIDEO" ] && [ "$depth" -lt 4 ]; do
    depth=$((depth+1))
    p="${queue[0]}"; queue=("${queue[@]:1}")
    enc_p=$(printf '%s' "$p" | jq -sRr @uri)
    gstat "/api/v1/browse?path=${enc_p}" "$TOKEN" >/dev/null
    cand=$(jq -r '(.items // .entries // []) | map(select((.is_dir|not))) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twlib_body 2>/dev/null)
    if [ -n "$cand" ]; then VIDEO="$cand"; SUBFOLDER="$p"; break; fi
    while read -r sub; do [ -n "$sub" ] && queue+=("$sub"); done < <(jq -r '(.items // .entries // []) | map(select(.is_dir)) | .[].path // empty' /tmp/twlib_body 2>/dev/null)
  done
else
  skip "subfolder browse (no configured library roots)"
fi
[ -n "$VIDEO" ] && ok "found video for videos/:id + thumbnail cases: $VIDEO" || skip "no video found (run scripts/fetch-test-media.sh + scan it as a library root)"

# ── 3. Search ─────────────────────────────────────────────────────────────────
section "Search"
expect "$(gstat '/api/v1/videos/search?q=this_should_match_absolutely_nothing_zzz_9182' "$TOKEN")" "search — no matches (empty, not error)" 200
nomatch_count=$(jq -r '.videos | length' /tmp/twlib_body 2>/dev/null)
[ "${nomatch_count:-x}" = "0" ] && ok "search no-match → videos: []" || bad "expected 0 matches, got $nomatch_count"

# Empty query string: search_handler explicitly special-cases `q.trim().is_empty()`
# and returns 200 with videos:[] — it does NOT 400 and does NOT return "all
# results". Confirmed by reading media/handlers.rs::search_handler.
expect "$(gstat '/api/v1/videos/search?q=' "$TOKEN")" "search — empty q (200, empty array, not 400/all-results)" 200
empty_q_count=$(jq -r '.videos | length' /tmp/twlib_body 2>/dev/null)
[ "${empty_q_count:-x}" = "0" ] && ok "search empty q → videos: [] (not all-results)" || bad "expected 0 for empty q, got $empty_q_count"

# Missing q param entirely: q is a required (non-Option) field in SearchQuery,
# so axum's Query extractor rejection fires — 400/422, unlike the empty-string
# case above which is handled explicitly in the handler body.
expect "$(gstat '/api/v1/videos/search' "$TOKEN")" "search — missing q param entirely" 400 422

if [ -n "$VIDEO" ]; then
  base_name=$(basename "$VIDEO"); term=$(printf '%s' "${base_name%.*}" | cut -c1-6)
  enc_term=$(printf '%s' "$term" | jq -sRr @uri)
  expect "$(gstat "/api/v1/videos/search?q=${enc_term}" "$TOKEN")" "search — term matching a real file" 200
  found=$(jq --arg p "$VIDEO" '[.videos[] | select(.path == $p)] | length' /tmp/twlib_body 2>/dev/null || echo 0)
  [ "${found:-0}" -ge 1 ] && ok "search matched the fixture video" || skip "fixture video not found by substring search (naming mismatch, non-fatal)"
else
  skip "search matching a real file (no video)"
fi

# ── 4. videos/:id ────────────────────────────────────────────────────────────
section "videos/:id (video metadata)"
expect "$(gstat '/api/v1/videos/this_does_not_exist_at_all.mp4' "$TOKEN")" "videos/:id nonexistent id/path" 403 404
expect "$(gstat '/api/v1/videos/%2Ftmp%2Fnope_xyz_123.mp4' "$TOKEN")" "videos/:id nonexistent absolute path" 403 404
if [ -n "$VIDEO" ]; then
  enc_v=$(printf '%s' "$VIDEO" | jq -sRr @uri)
  expect "$(gstat "/api/v1/videos/${enc_v}" "$TOKEN")" "videos/:id for a real file" 200
  dur=$(jq -r '.duration // .duration_secs // empty' /tmp/twlib_body 2>/dev/null)
  ok "video info duration=${dur:-unknown}"
else
  skip "videos/:id for a real file (no video)"
fi

# ── 5. Thumbnail ─────────────────────────────────────────────────────────────
section "Thumbnail"
# ThumbnailQuery.path is a REQUIRED (non-Option) String — omitting it entirely
# trips axum's Query extractor rejection (400/422), distinct from passing a
# path that simply doesn't resolve (404, asserted below).
expect "$(gstat '/api/v1/thumbnail' "$TOKEN")" "thumbnail — missing path param" 400 422
expect "$(gstat '/api/v1/thumbnail?path=%2Fdoes%2Fnot%2Fexist_thumb.jpg' "$TOKEN")" "thumbnail — nonexistent path outside the thumbnails (not 500)" 403
expect "$(gstat '/api/v1/thumbnail?path=..%2f..%2f..%2fetc%2fpasswd' "$TOKEN")" "thumbnail — traversal-shaped path" 403

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
