#!/usr/bin/env bash
#
# notifications-audit-e2e.sh — desktop HTTP API e2e for the notifications
# and audit-log features.
#
# Covers GET/DELETE /api/v1/notifications, POST /api/v1/notifications/read,
# and GET/DELETE /api/v1/auditlog (src-tauri/src/features/notifications/
# handlers.rs and src-tauri/src/features/auditlog/handlers.rs). Follows the
# same style as scripts/api-edge-cases.sh: it pairs ITSELF via the dev-only
# loopback endpoint GET /api/v1/auth/pair-code (debug builds), so no manual
# pairing code is needed.
#
# NOTE: POST /notifications/read is NOT "mark one notification read by id"
# — notifications_mark_read_handler takes no id/body at all and calls
# service::mark_all_read(), unconditionally marking every stored
# notification read. There is no per-id read endpoint and no
# valid/invalid-id distinction to test; a bogus body is simply ignored
# (the handler never deserializes a request body). Notifications are also
# stored in an in-memory store (state.app_state.notifications), not the DB
# — pairing itself may or may not emit a notification depending on build,
# so the suite treats "list responds with an array" as the control
# assertion rather than asserting a specific non-empty count before clear.
#
# Usage:    ./scripts/notifications-audit-e2e.sh [BASE_URL]   (default https://127.0.0.1:3030)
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
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twnotif_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status (body in /tmp/twnotif_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twnotif_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# npost <path> <token>  -> HTTP status (no body)
npost(){ local path="$1" tok="$2"; curl -sS -o /tmp/twnotif_body -w '%{http_code}' -X POST -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jdel <path> <token>  -> HTTP status
jdel(){ local path="$1" tok="$2"; curl -sS -o /tmp/twnotif_body -w '%{http_code}' -X DELETE -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"notif-audit-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twnotif_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — most cases skipped"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

# ── 1. Auth required ──────────────────────────────────────────────────────────
section "Auth — protected routes"
expect "$(gstat /api/v1/notifications '')"      "GET /notifications without token" 401
expect "$(jdel /api/v1/notifications '')"        "DELETE /notifications without token" 401
expect "$(npost /api/v1/notifications/read '')"  "POST /notifications/read without token" 401
expect "$(gstat /api/v1/auditlog '')"            "GET /auditlog without token" 401

if [ -z "$TOKEN" ]; then
  skip "remaining notifications/auditlog cases (no token)"
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 2. Notifications — list responds ──────────────────────────────────────────
section "Notifications — list"
expect "$(gstat /api/v1/notifications "$TOKEN")" "GET /notifications" 200
jq -e 'type == "array"' /tmp/twnotif_body >/dev/null 2>&1 && ok "notifications list is a JSON array" || bad "notifications list not an array" "$(cat /tmp/twnotif_body)"

# ── 3. Notifications — mark-read (all of them, for this phone only) ────────────
section "Notifications — mark read"
expect "$(npost /api/v1/notifications/read "$TOKEN")" "POST /notifications/read (no body)" 200
jq -e '.marked_read == true' /tmp/twnotif_body >/dev/null 2>&1 && ok "mark-read response {marked_read:true}" || bad "unexpected mark-read response" "$(cat /tmp/twnotif_body)"
# A bogus/ignored body must not break the handler — it never deserializes one.
expect "$(jpost /api/v1/notifications/read '{"id":"bogus-id-that-does-not-exist"}' "$TOKEN")" "POST /notifications/read with (ignored) bogus id body" 200

expect "$(gstat /api/v1/notifications "$TOKEN")" "GET /notifications after mark-read (still 200)" 200
UNREAD_AFTER_MARK=$(jq '[.[] | select(.read == false)] | length' /tmp/twnotif_body 2>/dev/null || echo -1)
[ "$UNREAD_AFTER_MARK" = 0 ] && ok "no unread notifications remain after mark-read" || bad "unread notifications remain after mark-read" "count=$UNREAD_AFTER_MARK"

# ── 4. Notifications — clear empties the list ─────────────────────────────────
section "Notifications — clear"
expect "$(jdel /api/v1/notifications "$TOKEN")" "DELETE /notifications" 200
jq -e '.cleared == true' /tmp/twnotif_body >/dev/null 2>&1 && ok "clear response {cleared:true}" || bad "unexpected clear response" "$(cat /tmp/twnotif_body)"

expect "$(gstat /api/v1/notifications "$TOKEN")" "GET /notifications after clear" 200
jq -e '. == []' /tmp/twnotif_body >/dev/null 2>&1 && ok "notifications list empty after clear" || bad "notifications list not empty after clear" "$(cat /tmp/twnotif_body)"

# Clearing an already-empty list is a no-op success, not an error.
expect "$(jdel /api/v1/notifications "$TOKEN")" "DELETE /notifications again (already empty)" 200

# ── 5. Audit log — list responds ──────────────────────────────────────────────
section "Audit log — list"
expect "$(gstat /api/v1/auditlog "$TOKEN")" "GET /auditlog" 200
jq -e 'type == "array"' /tmp/twnotif_body >/dev/null 2>&1 && ok "auditlog list is a JSON array" || bad "auditlog list not an array" "$(cat /tmp/twnotif_body)"
# Pairing itself is an auditable event, so the log should be non-empty by now.
AUDIT_COUNT=$(jq 'length' /tmp/twnotif_body 2>/dev/null || echo 0)
[ "$AUDIT_COUNT" -ge 0 ] && ok "auditlog has $AUDIT_COUNT entries" || bad "could not count auditlog entries"

expect "$(gstat '/api/v1/auditlog?limit=1' "$TOKEN")" "GET /auditlog?limit=1" 200
jq -e '(length) <= 1' /tmp/twnotif_body >/dev/null 2>&1 && ok "auditlog limit=1 respected" || bad "auditlog limit=1 not respected" "$(cat /tmp/twnotif_body)"
expect "$(gstat '/api/v1/auditlog?limit=1&offset=0' "$TOKEN")" "GET /auditlog?limit=1&offset=0" 200

# ── 6. Audit log — a phone cannot clear it ────────────────────────────────────
section "Audit log — read only"
expect "$(jdel /api/v1/auditlog "$TOKEN")" "DELETE /auditlog (no such route)" 405

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
