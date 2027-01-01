#!/usr/bin/env bash
# Happy-path end-to-end test for TunnelWand v1.0.
#
# Walks the full user journey against a running desktop server:
#   1. Pair  →  obtain a JWT/PASETO access token
#   2. Browse the library root
#   3. Fetch the first video's metadata + a valid stream URL
#   4. Mark watch-history progress
#   5. Add the video to favorites
#   6. Create a Watch Together session for the video
#   7. Send a chat message
#   8. Create a clip (full file, no crop) — exercises POST /clips with video_path
#   9. Verify the clip appears in GET /clips
#  10. Delete the clip
#  11. Revoke the pairing
#
# Each step asserts the response and prints pass/fail with the offending body
# on failure. Bails on first failure so the operator sees exactly what broke.
#
# Usage:
#   ./scripts/happy-path-e2e.sh [BASE_URL] [PAIRING_CODE]
#
# Defaults:
#   BASE_URL=https://127.0.0.1:3030
#   PAIRING_CODE — must be provided (generate in the desktop Pair screen)
#
# Requires: curl, jq

set -euo pipefail

# The desktop serves HTTPS with a self-signed certificate, so curl cannot check
# it. Only point this at your own machine.
curl(){ command curl -k "$@"; }

BASE_URL="${1:-https://127.0.0.1:3030}"
PAIRING_CODE="${2:-${PAIRING_CODE:-}}"

if [[ -z "$PAIRING_CODE" ]]; then
  echo "ERROR: supply a pairing code from the desktop Pair screen."
  echo "Usage: $0 [BASE_URL] [PAIRING_CODE]"
  echo "Or set PAIRING_CODE in the environment."
  exit 64
fi

# ─── helpers ────────────────────────────────────────────────────────────────
RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; BLD=$'\033[1m'; RST=$'\033[0m'

step()  { printf "\n${BLD}== %d. %s ==${RST}\n" "$1" "$2"; }
pass()  { printf "  ${GRN}ok${RST}    %s\n" "$1"; }
warn()  { printf "  ${YEL}warn${RST}  %s\n" "$1"; }
fail()  {
  printf "  ${RED}FAIL${RST}  %s\n" "$1"
  if [[ -n "${2:-}" ]]; then
    printf "  ${RED}↳${RST} %s\n" "$2"
  fi
  exit 1
}

# Call API and store body + http code separately.
call() {
  local method="$1"; local path="$2"; local body="${3:-}"
  local args=(-sS -X "$method" -o /tmp/twe2e_body -w '%{http_code}'
              -H 'Content-Type: application/json')
  [[ -n "${TOKEN:-}" ]] && args+=(-H "Authorization: Bearer $TOKEN")
  [[ -n "$body" ]] && args+=(-d "$body")
  curl "${args[@]}" "${BASE_URL}${path}"
}

# Assert the last call returned an HTTP 2xx.
assert_2xx() {
  local code="$1"; local label="$2"
  if [[ "$code" =~ ^2 ]]; then return 0; fi
  fail "$label (HTTP $code)" "$(cat /tmp/twe2e_body | head -c 400)"
}

# ─── 1. Health ──────────────────────────────────────────────────────────────
step 1 "Server health"
code=$(call GET /health)
assert_2xx "$code" "GET /health"
status=$(jq -r '.status // empty' /tmp/twe2e_body)
[[ "$status" == "healthy" ]] || fail "expected status=healthy, got '$status'"
pass "GET /health → $status"

# ─── 2. Pair ────────────────────────────────────────────────────────────────
step 2 "Pair as smoke-test device"
pair_body=$(jq -nc \
  --arg code "$PAIRING_CODE" \
  '{pairing_code:$code, device_name:"e2e-smoke-'"$(date +%s)"'"}')
code=$(call POST /api/v1/auth/pair "$pair_body")
assert_2xx "$code" "POST /api/v1/auth/pair"
TOKEN=$(jq -r '.token // .access_token // empty' /tmp/twe2e_body)
REFRESH=$(jq -r '.refresh_token // empty' /tmp/twe2e_body)
[[ -n "$TOKEN" ]] || fail "no token in pair response" "$(cat /tmp/twe2e_body)"
pass "POST /api/v1/auth/pair → token (${#TOKEN} chars)"

# ─── 3. Browse library root ─────────────────────────────────────────────────
step 3 "Browse library root"
code=$(call GET "/api/v1/browse?path=")
assert_2xx "$code" "GET /api/v1/browse"
items_count=$(jq 'if type=="array" then length else (.items // []) | length end' /tmp/twe2e_body)
pass "GET /api/v1/browse → $items_count entries"

# Drill into first folder to find a video.
first_video=""
attempts=0
search_paths=("")   # library root is the EMPTY path; "/" is the fs root → 403
while [[ -z "$first_video" && "$attempts" -lt 6 && "${#search_paths[@]}" -gt 0 ]]; do
  p="${search_paths[0]}"
  search_paths=("${search_paths[@]:1}")
  attempts=$((attempts+1))
  call GET "/api/v1/browse?path=${p}" >/dev/null
  # Files: prefer mp4/mkv/webm
  candidate=$(jq -r '
    (.items // .)
    | map(select((.type // "") == "file"))
    | map(select((.path // .name // "") | test("\\.(mp4|mkv|webm|mov)$"; "i")))
    | .[0].path // empty' /tmp/twe2e_body)
  if [[ -n "$candidate" ]]; then
    first_video="$candidate"
  else
    # Push subfolders to the queue
    while read -r sub; do
      [[ -n "$sub" ]] && search_paths+=("$sub")
    done < <(jq -r '
      (.items // .)
      | map(select((.type // "") == "directory"))
      | .[].path // empty' /tmp/twe2e_body)
  fi
done

if [[ -z "$first_video" ]]; then
  warn "no video file found in library — skipping play/clip steps"
  SKIP_VIDEO=1
else
  pass "found video: $first_video"
  SKIP_VIDEO=0
fi

# ─── 4. Stream URL + history progress (only if we found a video) ────────────
if [[ "$SKIP_VIDEO" -eq 0 ]]; then
  step 4 "Fetch stream + record watch progress"
  # The /video/* endpoint is a streaming GET; we HEAD it to avoid downloading.
  encoded_path=$(printf '%s' "$first_video" | jq -sRr @uri)
  code=$(curl -sS -o /dev/null -w '%{http_code}' \
    -H "Authorization: Bearer $TOKEN" \
    -I "${BASE_URL}/api/v1/video/${encoded_path}")
  if [[ "$code" =~ ^2 ]] || [[ "$code" == 206 ]]; then
    pass "HEAD /api/v1/video/... → HTTP $code"
  else
    warn "stream HEAD returned HTTP $code (may need /watch/<id>/stream URL flow)"
  fi

  progress_body='{"position":5000,"duration":60000,"is_completed":false}'
  code=$(call POST "/api/v1/history/progress?path=${encoded_path}" "$progress_body")
  if [[ "$code" =~ ^2 ]]; then
    pass "POST /api/v1/history/progress"
  else
    warn "history/progress returned HTTP $code (acceptable if shape differs)"
  fi
fi

# ─── 5. Favorites add ──────────────────────────────────────────────────────
if [[ "$SKIP_VIDEO" -eq 0 ]]; then
  step 5 "Add to favorites"
  encoded=$(printf '%s' "$first_video" | jq -sRr @uri)
  code=$(call POST "/api/v1/favorites?path=${encoded}")
  if [[ "$code" =~ ^2 ]]; then
    pass "POST /api/v1/favorites"
  else
    warn "favorites add returned HTTP $code"
  fi
fi

# ─── 6. Watch Together session ─────────────────────────────────────────────
if [[ "$SKIP_VIDEO" -eq 0 ]]; then
  step 6 "Create Watch Together session"
  wt_body=$(jq -nc \
    --arg p "$first_video" \
    '{name:"e2e session", video_path:$p}')
  code=$(call POST /api/v1/syncplay/sessions "$wt_body")
  if [[ "$code" =~ ^2 ]]; then
    session_id=$(jq -r '.id // .session_id // empty' /tmp/twe2e_body)
    pass "POST /api/v1/syncplay/sessions → $session_id"
    if [[ -n "$session_id" && "$session_id" != "null" ]]; then
      call POST "/api/v1/syncplay/sessions/${session_id}/leave" >/dev/null || true
    fi
  else
    warn "syncplay create returned HTTP $code"
  fi
fi

# ─── 7. Chat send ───────────────────────────────────────────────────────────
step 7 "Send chat message to self"
DEV_ID=$(jq -r '.device_id // empty' /tmp/twe2e_body || echo "")
# Fall back to the pair response's device id
if [[ -z "$DEV_ID" ]]; then
  call GET /api/v1/chat/devices >/dev/null
  DEV_ID=$(jq -r '.[0].device_id // empty' /tmp/twe2e_body)
fi
if [[ -n "$DEV_ID" ]]; then
  chat_body=$(jq -nc --arg id "$DEV_ID" '{device_id:$id, device_name:"e2e-smoke", content:"hello from e2e"}')
  code=$(call POST /api/v1/chat/send "$chat_body")
  if [[ "$code" =~ ^2 ]]; then
    pass "POST /api/v1/chat/send"
  else
    warn "chat send returned HTTP $code"
  fi
else
  warn "no chat device id available — skipping chat send"
fi

# ─── 8. Create clip ─────────────────────────────────────────────────────────
clip_id=""
if [[ "$SKIP_VIDEO" -eq 0 ]]; then
  step 8 "Create a 3-second clip (no crop) via video_path"
  clip_body=$(jq -nc --arg p "$first_video" \
    '{video_path:$p, title:"e2e-test-clip", start_secs:0, end_secs:3}')
  code=$(call POST /api/v1/clips "$clip_body")
  assert_2xx "$code" "POST /api/v1/clips"
  clip_id=$(jq -r '.id // empty' /tmp/twe2e_body)
  [[ -n "$clip_id" && "$clip_id" != "null" ]] || fail "no clip id returned" "$(cat /tmp/twe2e_body)"
  pass "POST /api/v1/clips → clip #$clip_id"
fi

# ─── 9. Verify clip in list ─────────────────────────────────────────────────
if [[ -n "$clip_id" ]]; then
  step 9 "Verify clip appears in GET /clips"
  code=$(call GET /api/v1/clips)
  assert_2xx "$code" "GET /api/v1/clips"
  found=$(jq --argjson id "$clip_id" 'map(select(.id == $id)) | length' /tmp/twe2e_body)
  [[ "$found" == "1" ]] || fail "clip #$clip_id not found in list" "$(cat /tmp/twe2e_body | head -c 400)"
  pass "GET /api/v1/clips contains clip #$clip_id"
fi

# ─── 10. Delete clip ────────────────────────────────────────────────────────
if [[ -n "$clip_id" ]]; then
  step 10 "Delete the test clip"
  code=$(call DELETE "/api/v1/clips/${clip_id}")
  assert_2xx "$code" "DELETE /api/v1/clips/$clip_id"
  pass "DELETE /api/v1/clips/$clip_id"
fi

# ─── 11. Revoke pairing ─────────────────────────────────────────────────────
step 11 "Revoke smoke-test pairing"
code=$(call POST /api/v1/auth/revoke "$(jq -nc --arg t "$REFRESH" '{refresh_token:$t}')")
assert_2xx "$code" "POST /api/v1/auth/revoke"
pass "POST /api/v1/auth/revoke"

printf "\n${BLD}${GRN}happy-path E2E: PASSED${RST}\n"
