#!/usr/bin/env bash
#
# watchtogether-e2e.sh — desktop HTTP API e2e for the Watch Together
# (syncplay) feature.
#
# Covers GET/POST /api/v1/syncplay/sessions, GET /api/v1/syncplay/sessions/:id,
# POST /api/v1/syncplay/sessions/:id/leave, GET/POST
# /api/v1/syncplay/sessions/:id/messages, POST /api/v1/syncplay/join, and
# GET /api/v1/syncplay/devices (src-tauri/src/features/watchtogether/handlers.rs
# + service.rs). Follows the same style as scripts/api-edge-cases.sh: it pairs
# ITSELF via the dev-only loopback endpoint GET /api/v1/auth/pair-code
# (debug builds), so no manual pairing code is needed.
#
# NOTE: sessions live in an in-memory Vec<WatchSession> (no DB), and
# CreateSyncPlaySessionRequest has NO required fields — `name`, `video_id`
# and `video_path` are all Option<String>. An empty `{}` body still creates
# a session — an idle room: state "idle", video_path "" on the wire, named
# "<device>'s room" after the caller rather than a generic label — so there
# is no server-side "missing field" 4xx case to exercise for create.
# `leave_session` removes the LAST participant, which deletes the session
# entirely — the leave test therefore runs after the messaging assertions.
#
# Usage:    ./scripts/watchtogether-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build (dev pair-code endpoint).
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

# gstat <path> <token-or-empty> [extra curl args...]  -> HTTP status
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twwt_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status (body in /tmp/twwt_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twwt_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# npost <path> <token>  -> HTTP status (no body)
npost(){ local path="$1" tok="$2"; curl -sS -o /tmp/twwt_body -w '%{http_code}' -X POST -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"watchtogether-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twwt_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — most cases skipped"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

# ── 1. Auth required ──────────────────────────────────────────────────────────
section "Auth — protected routes"
expect "$(gstat /api/v1/syncplay/sessions '')"                "GET /syncplay/sessions without token" 401
expect "$(jpost /api/v1/syncplay/sessions '{}')"               "POST /syncplay/sessions without token" 401
expect "$(gstat /api/v1/syncplay/devices '')"                 "GET /syncplay/devices without token" 401
expect "$(jpost /api/v1/syncplay/join '{"invite_code":"x"}')" "POST /syncplay/join without token" 401

if [ -z "$TOKEN" ]; then
  skip "remaining watchtogether cases (no token)"
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 2. Create session — valid body ────────────────────────────────────────────
section "Create session"
CREATE_STATUS=$(jpost /api/v1/syncplay/sessions '{"name":"Movie Night"}' "$TOKEN")
expect "$CREATE_STATUS" "POST /syncplay/sessions valid body" 200
SESSION_ID=$(jq -r '.id // empty' /tmp/twwt_body)
INVITE_CODE=$(jq -r '.invite_code // empty' /tmp/twwt_body)
[ -n "$SESSION_ID" ] && ok "session id present ($SESSION_ID)" || bad "no session id in create response"
[ -n "$INVITE_CODE" ] && ok "invite_code present ($INVITE_CODE)" || bad "no invite_code in create response"
jq -e '.video_name == ""' /tmp/twwt_body >/dev/null 2>&1 && ok "a room without a video is idle" || bad "expected an empty video_name" "$(cat /tmp/twwt_body)"
jq -e '(.participants | length) == 1 and .participants[0].is_host == true' /tmp/twwt_body >/dev/null 2>&1 && ok "creator is sole host participant" || bad "unexpected participants shape"
expect "$(jpost /api/v1/syncplay/sessions '{"video_path":"/nonexistent/demo.mp4"}' "$TOKEN")" "POST session with a video outside the library" 403

# ── 3. List includes the created session ──────────────────────────────────────
section "List sessions"
expect "$(gstat /api/v1/syncplay/sessions "$TOKEN")" "GET /syncplay/sessions" 200
if [ -n "$SESSION_ID" ]; then
  jq -e --arg id "$SESSION_ID" '.[] | select(.id == $id)' /tmp/twwt_body >/dev/null 2>&1 && ok "created session present in list" || bad "created session missing from list"
fi

# ── 4. Get by id ───────────────────────────────────────────────────────────────
section "Get session by id"
if [ -n "$SESSION_ID" ]; then
  expect "$(gstat "/api/v1/syncplay/sessions/$SESSION_ID" "$TOKEN")" "GET /syncplay/sessions/:id (exists)" 200
fi
expect "$(gstat '/api/v1/syncplay/sessions/nonexistent-session-id' "$TOKEN")" "GET /syncplay/sessions/:id (nonexistent)" 404

# ── 5. Chat: send + list messages in the session ──────────────────────────────
section "Session messages"
if [ -n "$SESSION_ID" ]; then
  SEND_STATUS=$(jpost "/api/v1/syncplay/sessions/$SESSION_ID/messages" '{"text":"hello from e2e"}' "$TOKEN")
  expect "$SEND_STATUS" "POST /syncplay/sessions/:id/messages valid text" 200
  jq -e '.text == "hello from e2e"' /tmp/twwt_body >/dev/null 2>&1 && ok "sent message echoes text" || bad "sent message text mismatch"

  expect "$(jpost "/api/v1/syncplay/sessions/$SESSION_ID/messages" '{"text":""}' "$TOKEN")" "POST message empty text rejected" 400
  expect "$(jpost "/api/v1/syncplay/sessions/$SESSION_ID/messages" '{}' "$TOKEN")" "POST message missing text field" 400 422

  expect "$(gstat "/api/v1/syncplay/sessions/$SESSION_ID/messages" "$TOKEN")" "GET /syncplay/sessions/:id/messages" 200
  jq -e '(map(select(.text == "hello from e2e")) | length) >= 1' /tmp/twwt_body >/dev/null 2>&1 && ok "sent message appears in list" || bad "sent message missing from list"

  expect "$(jpost '/api/v1/syncplay/sessions/nonexistent-session-id/messages' '{"text":"x"}' "$TOKEN")" "POST message to nonexistent session" 400 404
  expect "$(gstat '/api/v1/syncplay/sessions/nonexistent-session-id/messages' "$TOKEN")" "GET messages for nonexistent session" 404
else
  skip "message tests (no session id)"
fi

# ── 6. Join — bad/nonexistent invite code ─────────────────────────────────────
section "Join — invalid codes"
expect "$(jpost /api/v1/syncplay/join '{"invite_code":"000000"}' "$TOKEN")" "join nonexistent invite code" 404
expect "$(jpost /api/v1/syncplay/join '{"invite_code":""}' "$TOKEN")" "join empty invite code" 400
expect "$(jpost /api/v1/syncplay/join '{}' "$TOKEN")" "join missing invite_code field" 400 422

# ── 7. Linked devices ─────────────────────────────────────────────────────────
section "Linked devices"
expect "$(gstat /api/v1/syncplay/devices "$TOKEN")" "GET /syncplay/devices" 200
jq -e 'type == "array"' /tmp/twwt_body >/dev/null 2>&1 && ok "devices response is a JSON array" || bad "devices response not an array"

# ── 8. Leave session (removes the last/only participant, deleting it) ────────
# leave_session() drops the caller from `participants`; when that empties
# the list the session itself is removed from the store, so a follow-up GET
# by id must 404.
section "Leave session"
if [ -n "$SESSION_ID" ]; then
  expect "$(npost "/api/v1/syncplay/sessions/$SESSION_ID/leave" "$TOKEN")" "POST /syncplay/sessions/:id/leave" 200
  expect "$(gstat "/api/v1/syncplay/sessions/$SESSION_ID" "$TOKEN")" "GET session after leaving (host was sole participant → session gone)" 404
  expect "$(npost "/api/v1/syncplay/sessions/$SESSION_ID/leave" "$TOKEN")" "leave already-gone session" 404
else
  skip "leave test (no session id)"
fi
expect "$(npost '/api/v1/syncplay/sessions/nonexistent-session-id/leave' "$TOKEN")" "leave nonexistent session" 404

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
