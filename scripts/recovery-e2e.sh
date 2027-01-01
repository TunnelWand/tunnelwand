#!/usr/bin/env bash
#
# recovery-e2e.sh — desktop recovery-challenge API e2e.
#
# Complements scripts/api-edge-cases.sh (which does not touch the recovery
# endpoints). Covers GET /api/v1/recovery/challenges and
# POST /api/v1/recovery/approve (src-tauri/src/features/server/router.rs —
# recovery_challenges_handler / recovery_approve_handler, both defined inline
# in that file, plus PendingDesktopRecoveryChallenge in
# src-tauri/src/features/settings/domain.rs for the challenge shape).
#
# NOTE: nothing in the public HTTP surface seeds a pending
# desktop-recovery-challenge (those are created out-of-band, e.g. via a
# mobile-initiated recovery flow that is not exposed over this REST API), so
# the "list challenges" case in a fresh test run is expected to return an
# EMPTY list, not a populated one. This script does not attempt to seed one.
#
# Pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed.
#
# Usage:   ./scripts/recovery-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build.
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
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twrec_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status (body in /tmp/twrec_body)
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twrec_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"recovery-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twrec_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — token cases limited"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

# ── 1. Auth required ─────────────────────────────────────────────────────────
section "Auth — protected routes"
expect "$(gstat /api/v1/recovery/challenges '')"                                          "GET /recovery/challenges without token" 401
expect "$(gstat /api/v1/recovery/challenges 'garbage.token.here')"                        "GET /recovery/challenges malformed token" 401
expect "$(jpost /api/v1/recovery/approve '{"challenge_id":"whatever"}')"                  "POST /recovery/approve without token" 401
expect "$(jpost /api/v1/recovery/approve '{"challenge_id":"whatever"}' 'garbage.token')"  "POST /recovery/approve malformed token" 401

# ── 2. List challenges ───────────────────────────────────────────────────────
section "List challenges"
if [ -n "$TOKEN" ]; then
  expect "$(gstat /api/v1/recovery/challenges "$TOKEN")" "GET /recovery/challenges with token" 200
  cnt=$(jq -r '.challenges | length' /tmp/twrec_body 2>/dev/null)
  if [ "$cnt" = "0" ]; then
    ok "challenges list is empty (expected — nothing seeds a pending challenge over HTTP)"
  elif [ -n "$cnt" ] && [ "$cnt" != "null" ]; then
    ok "challenges list has $cnt entries"
    jq -e '.challenges[0] | has("challenge_id") and has("code") and has("expires_at")' /tmp/twrec_body >/dev/null 2>&1 \
      && ok "challenge entry has expected shape (challenge_id, code, expires_at)" \
      || bad "challenge entry missing expected fields" "$(cat /tmp/twrec_body)"
  else
    bad "response missing 'challenges' array" "$(cat /tmp/twrec_body)"
  fi
else
  skip "list challenges (no token)"
fi

# ── 3. Approve: a new phone has no recovery permission → 403 ───────────────────────────────
section "Approve — not permitted"
if [ -n "$TOKEN" ]; then
  expect "$(jpost /api/v1/recovery/approve '{"challenge_id":"does-not-exist-xyz"}' "$TOKEN")" "approve from a phone the owner has not allowed" 403
  jq -e '.error' /tmp/twrec_body >/dev/null 2>&1 && ok "403 body has 'error' field" || bad "403 body missing 'error' field" "$(cat /tmp/twrec_body)"
else
  skip "approve nonexistent challenge (no token)"
fi

# ── 4. Approve: validation — missing/malformed body ──────────────────────────
section "Approve — validation"
if [ -n "$TOKEN" ]; then
  expect "$(jpost /api/v1/recovery/approve '{}' "$TOKEN")"         "approve missing challenge_id field" 400 422
  expect "$(jpost /api/v1/recovery/approve 'not-json' "$TOKEN")"   "approve malformed JSON" 400 415 422
  expect "$(jpost /api/v1/recovery/approve '{"challenge_id":""}' "$TOKEN")" "approve empty challenge_id" 403
else
  skip "approve validation (no token)"
fi

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
