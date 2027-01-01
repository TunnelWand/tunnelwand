#!/usr/bin/env bash
#
# system-stats-e2e.sh — desktop /health and /api/v1/system/stats e2e.
#
# Complements scripts/api-edge-cases.sh (which only checks that /health
# returns 200 as a precondition, without inspecting the body). Covers the
# full /health response shape (health_handler, inline in
# src-tauri/src/features/server/router.rs) and the auth-gated
# /api/v1/system/stats endpoint (system_stats_handler, same file).
#
# Pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed.
#
# Usage:   ./scripts/system-stats-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build for the token cases.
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
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twstats_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token]  -> HTTP status
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twstats_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"stats-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twstats_body; }

# ── 1. /health — public, no auth required ────────────────────────────────────
section "GET /health (public)"
code=$(gstat /health '')
expect "$code" "GET /health status" 200 503
cp /tmp/twstats_body /tmp/twstats_health

# /health can legitimately be 503 ("degraded") if the DB is unhealthy, but the
# body shape must still be present either way.
jq -e '.status' /tmp/twstats_health >/dev/null 2>&1 && ok "body has 'status'" || bad "body missing 'status'" "$(cat /tmp/twstats_health)"
jq -e '.app == "TunnelWand"' /tmp/twstats_health >/dev/null 2>&1 && ok "body has app == TunnelWand" || bad "body missing/incorrect 'app'" "$(cat /tmp/twstats_health)"
# /health is public, so it says nothing else about the machine.
jq -e 'keys == ["app","status"]' /tmp/twstats_health >/dev/null 2>&1 && ok "body has nothing beyond app and status" || bad "unexpected extra fields" "$(cat /tmp/twstats_health)"

# ── 2. /api/v1/system/stats — auth required ──────────────────────────────────
section "Preconditions (pairing)"
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — token cases limited"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

section "GET /api/v1/system/stats"
expect "$(gstat /api/v1/system/stats '')"                  "without token" 401
expect "$(gstat /api/v1/system/stats 'garbage.token.here')" "malformed token" 401
if [ -n "$TOKEN" ]; then
  expect "$(gstat /api/v1/system/stats "$TOKEN")" "with token" 200
  jq -e 'has("cpu_usage")'    /tmp/twstats_body >/dev/null 2>&1 && ok "body has 'cpu_usage'"    || bad "body missing 'cpu_usage'"    "$(cat /tmp/twstats_body)"
  jq -e 'has("memory_used")'  /tmp/twstats_body >/dev/null 2>&1 && ok "body has 'memory_used'"  || bad "body missing 'memory_used'"  "$(cat /tmp/twstats_body)"
  jq -e 'has("memory_total")' /tmp/twstats_body >/dev/null 2>&1 && ok "body has 'memory_total'" || bad "body missing 'memory_total'" "$(cat /tmp/twstats_body)"
  # memory_used/memory_total here are raw sysinfo bytes (unlike /health's *_mb
  # variants) — sanity check total > used and both are positive numbers.
  used=$(jq -r '.memory_used // 0' /tmp/twstats_body)
  total=$(jq -r '.memory_total // 0' /tmp/twstats_body)
  if [ "${total:-0}" -gt 0 ] 2>/dev/null && [ "${used:-0}" -le "${total:-0}" ] 2>/dev/null; then
    ok "memory_used ($used) <= memory_total ($total), both positive"
  else
    bad "memory sanity check failed" "used=$used total=$total"
  fi
else
  skip "GET /api/v1/system/stats with token (no token)"
fi

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
