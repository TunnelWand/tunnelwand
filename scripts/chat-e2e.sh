#!/usr/bin/env bash
#
# chat-e2e.sh — desktop HTTP API e2e for the chat feature.
#
# Covers GET /api/v1/chat/devices, GET /api/v1/chat/messages, and
# POST /api/v1/chat/send (src-tauri/src/features/chat/handlers.rs +
# service.rs). Follows the same style as scripts/api-edge-cases.sh: it pairs
# ITSELF via the dev-only loopback endpoint GET /api/v1/auth/pair-code
# (debug builds), so no manual pairing code is needed.
#
# NOTE: GET /chat/messages requires a `device_id` QUERY param (it is a
# mandatory field on ChatMessagesQuery, not Option<String>) — omitting it
# fails axum's Query extractor before the handler body runs. `device_id` in
# chat_messages/chat_send does not have to reference a real paired device;
# send_chat_message() just inserts a row keyed by whatever device_id/name
# are given, so an arbitrary id is usable end-to-end without ever pairing a
# second device.
#
# Usage:    ./scripts/chat-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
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
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twchat_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status (body in /tmp/twchat_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twchat_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"chat-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twchat_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — most cases skipped"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

# ── 1. Auth required ──────────────────────────────────────────────────────────
section "Auth — protected routes"
expect "$(gstat /api/v1/chat/devices '')"                    "GET /chat/devices without token" 401
expect "$(gstat '/api/v1/chat/messages?device_id=x' '')"     "GET /chat/messages without token" 401
expect "$(jpost /api/v1/chat/send '{}')"                     "POST /chat/send without token" 401

if [ -z "$TOKEN" ]; then
  skip "remaining chat cases (no token)"
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 2. Devices list ────────────────────────────────────────────────────────────
section "Devices"
expect "$(gstat /api/v1/chat/devices "$TOKEN")" "GET /chat/devices" 200
jq -e 'type == "array"' /tmp/twchat_body >/dev/null 2>&1 && ok "devices response is a JSON array" || bad "devices response not an array"

# ── 3. Send — valid body ───────────────────────────────────────────────────────
DEVICE_ID="chat-e2e-device-$$"
section "Send message"
SEND_STATUS=$(jpost /api/v1/chat/send "$(jq -nc --arg d "$DEVICE_ID" '{device_id:$d, device_name:"E2E Device", content:"hello from chat-e2e"}')" "$TOKEN")
expect "$SEND_STATUS" "POST /chat/send valid body" 200
jq -e '.content == "hello from chat-e2e" and .direction == "inbound"' /tmp/twchat_body >/dev/null 2>&1 && ok "send response echoes content, direction=inbound" || bad "send response shape unexpected" "$(cat /tmp/twchat_body)"

# ── 4. Send — missing required field ──────────────────────────────────────────
section "Send — validation"
expect "$(jpost /api/v1/chat/send '{}' "$TOKEN")"                                                     "POST /chat/send empty body" 400 422
expect "$(jpost /api/v1/chat/send "$(jq -nc --arg d "$DEVICE_ID" '{device_id:$d, content:"x"}')" "$TOKEN")" "POST /chat/send without device_name (the token names the sender)" 200
expect "$(jpost /api/v1/chat/send "$(jq -nc --arg d "$DEVICE_ID" '{device_id:$d, device_name:"E2E"}')" "$TOKEN")" "POST /chat/send missing content" 400 422
expect "$(jpost /api/v1/chat/send 'not-json' "$TOKEN")"                                               "POST /chat/send malformed JSON" 400 415 422

# ── 5. Messages — the thread comes from the token ──────────────────────────────
section "Messages — the caller's own thread"
expect "$(gstat '/api/v1/chat/messages' "$TOKEN")" "GET /chat/messages without device_id" 200

MSG_STATUS=$(gstat "/api/v1/chat/messages?device_id=${DEVICE_ID}" "$TOKEN")
expect "$MSG_STATUS" "GET /chat/messages?device_id=<sent-to-id>" 200
jq -e --arg c "hello from chat-e2e" '(map(select(.content == $c)) | length) >= 1' /tmp/twchat_body >/dev/null 2>&1 && ok "sent message appears in filtered list" || bad "sent message missing from filtered list"

expect "$(gstat "/api/v1/chat/messages?device_id=nonexistent-device-xyz" "$TOKEN")" "GET /chat/messages naming another device (ignored)" 200
jq -e --arg c "hello from chat-e2e" '(map(select(.content == $c)) | length) >= 1' /tmp/twchat_body >/dev/null 2>&1 && ok "another device_id still returns only the caller's thread" || bad "device_id was not ignored" "$(cat /tmp/twchat_body)"

expect "$(gstat "/api/v1/chat/messages?device_id=${DEVICE_ID}&limit=1" "$TOKEN")" "GET /chat/messages?device_id=...&limit=1" 200
jq -e '(length) <= 1' /tmp/twchat_body >/dev/null 2>&1 && ok "limit=1 respected" || bad "limit=1 not respected" "$(cat /tmp/twchat_body)"

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
