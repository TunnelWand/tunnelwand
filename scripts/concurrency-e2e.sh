#!/usr/bin/env bash
#
# concurrency-e2e.sh — multi-client / concurrency e2e for pairing, auth, and
# read endpoints.
#
# Complements scripts/api-edge-cases.sh (single-client auth/traversal/rate
# limit coverage) by asserting *multi-device* and *concurrent-request*
# behavior:
#   - two independently-paired devices get independent, mutually-valid tokens
#   - revoking one device's refresh token does not affect the other device's
#     tokens (revocation is scoped per-refresh-token / per-device, not global)
#   - a burst of concurrent GETs against read endpoints all succeed, no 5xx,
#     no corrupted/truncated JSON bodies
#   - the rate limiter (RateLimiter::new(10, 60) in router.rs) is wired ONLY
#     onto POST /api/v1/auth/pair (see rate_limiter.check() call site in
#     auth/handlers.rs::pair_handler — it is the only caller). It is
#     per-IP (keyed by the caller's socket IP, not per-device/token). This
#     script demonstrates: (a) hammering /pair past the limit from one IP
#     gets 429s, and (b) unrelated routes (/health, /api/v1/browse with a
#     valid token) are completely unaffected by that same IP being
#     rate-limited on /pair, since the limiter is never consulted for them.
#
# It pairs itself via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed. Run this LAST relative to other e2e scripts against the same
# server instance if you care about a clean rate-limit window — it
# deliberately exhausts /api/v1/auth/pair's 60s window.
#
# Usage:   ./scripts/concurrency-e2e.sh [BASE_URL]   (default https://127.0.0.1:3030)
# Requires: curl, jq, bash 4+ (arrays), a few concurrent sockets available.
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

TMPDIR="${TMPDIR:-/tmp}"
WORKDIR="$(mktemp -d "${TMPDIR}/twconc.XXXXXX")"
trap 'rm -rf "$WORKDIR"' EXIT

# gstat <path> <token-or-empty> [outfile] -> HTTP status
gstat(){ local path="$1" tok="$2" out="${3:-$WORKDIR/last_body}"; local a=(-sS -o "$out" -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token] [outfile] -> HTTP status
jpost(){ local path="$1" body="$2" tok="${3:-}" out="${4:-$WORKDIR/last_body}"; local a=(-sS -o "$out" -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — this script needs it, exiting"; fi

if [ "$HAVE_DEV" != 1 ]; then
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 1. Two independent devices pair ──────────────────────────────────────────
# The desktop keeps one pairing code at a time (a new code withdraws the one
# before), so the two devices pair one after the other.
section "Two devices pairing"
CODE_A=$(mint)
if [ -z "$CODE_A" ]; then
  bad "could not mint a pairing code"
else
  pair_as(){ curl -sS -o "$WORKDIR/body_$1" -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
    -d "$(jq -nc --arg c "$2" --arg n "$3" '{pairing_code:$c,device_name:$n}')" \
    "${BASE_URL}/api/v1/auth/pair" > "$WORKDIR/status_$1" 2>/dev/null; }
  pair_as a "$CODE_A" conc-device-A
  CODE_B=$(mint)
  pair_as b "$CODE_B" conc-device-B

  STATUS_A=$(cat "$WORKDIR/status_a" 2>/dev/null || echo 000)
  STATUS_B=$(cat "$WORKDIR/status_b" 2>/dev/null || echo 000)
  expect "$STATUS_A" "device A pair" 200
  expect "$STATUS_B" "device B pair" 200

  TOKEN_A=$(jq -r '.token // .access_token // empty' "$WORKDIR/body_a" 2>/dev/null)
  REFRESH_A=$(jq -r '.refresh_token // empty' "$WORKDIR/body_a" 2>/dev/null)
  DEVICE_A=$(jq -r '.device_id // empty' "$WORKDIR/body_a" 2>/dev/null)
  TOKEN_B=$(jq -r '.token // .access_token // empty' "$WORKDIR/body_b" 2>/dev/null)
  REFRESH_B=$(jq -r '.refresh_token // empty' "$WORKDIR/body_b" 2>/dev/null)
  DEVICE_B=$(jq -r '.device_id // empty' "$WORKDIR/body_b" 2>/dev/null)

  if [ -n "$TOKEN_A" ] && [ -n "$TOKEN_B" ]; then
    [ "$TOKEN_A" != "$TOKEN_B" ] && ok "tokens are distinct" || bad "tokens A and B are identical!"
    [ -n "$DEVICE_A" ] && [ -n "$DEVICE_B" ] && [ "$DEVICE_A" != "$DEVICE_B" ] && ok "device ids are distinct ($DEVICE_A vs $DEVICE_B)" || skip "device id comparison (missing device_id in response)"

    expect "$(gstat '/api/v1/browse?path=' "$TOKEN_A")" "device A token works" 200
    expect "$(gstat '/api/v1/browse?path=' "$TOKEN_B")" "device B token works" 200
  else
    bad "missing token(s) from pairing" "A:${TOKEN_A:+set} B:${TOKEN_B:+set}"
  fi
fi

# ── 2. Revoking one device does not invalidate the other ────────────────────
section "Revocation isolation between devices"
if [ -n "${REFRESH_A:-}" ] && [ -n "${TOKEN_B:-}" ]; then
  expect "$(jpost /api/v1/auth/revoke "$(jq -nc --arg t "$REFRESH_A" '{refresh_token:$t}')")" "revoke device A's refresh token" 200
  # Revoking ends device A's session, so neither of its tokens works; device B
  # is unaffected.
  expect "$(gstat '/api/v1/browse?path=' "$TOKEN_A")" "device A's access token is refused after its revoke" 401
  expect "$(jpost /api/v1/auth/refresh "$(jq -nc --arg t "$REFRESH_A" '{refresh_token:$t}')")" "device A can no longer refresh after its own revoke" 401 403
  expect "$(gstat '/api/v1/browse?path=' "$TOKEN_B")" "device B's access token still works after A's revoke" 200
  if [ -n "${REFRESH_B:-}" ]; then
    expect "$(jpost /api/v1/auth/refresh "$(jq -nc --arg t "$REFRESH_B" '{refresh_token:$t}')")" "device B can still refresh after A's revoke" 200
  fi
else
  skip "revocation isolation (missing tokens from step 1)"
fi

# ── 3. Concurrent GET bursts ──────────────────────────────────────────────────
section "Concurrent GET bursts"
if [ -n "${TOKEN_B:-}" ]; then
  N=12
  pids=()
  for i in $(seq 1 "$N"); do
    curl -sS -o "$WORKDIR/burst_health_$i" -w '%{http_code}\n' "${BASE_URL}/health" > "$WORKDIR/burst_health_status_$i" 2>/dev/null &
    pids+=($!)
  done
  wait "${pids[@]}"
  fail_count=0
  for i in $(seq 1 "$N"); do
    st=$(tr -d '\n' < "$WORKDIR/burst_health_status_$i")
    if [ "$st" != "200" ]; then fail_count=$((fail_count+1)); fi
    if ! jq -e '.status' "$WORKDIR/burst_health_$i" >/dev/null 2>&1; then fail_count=$((fail_count+1)); fi
  done
  [ "$fail_count" -eq 0 ] && ok "$N concurrent GET /health all 200 with valid JSON" || bad "$fail_count/$N concurrent /health requests failed or had corrupt bodies"

  pids=()
  for i in $(seq 1 "$N"); do
    curl -sS -o "$WORKDIR/burst_browse_$i" -w '%{http_code}\n' -H "Authorization: Bearer $TOKEN_B" "${BASE_URL}/api/v1/browse?path=" > "$WORKDIR/burst_browse_status_$i" 2>/dev/null &
    pids+=($!)
  done
  wait "${pids[@]}"
  fail5xx=0; failcorrupt=0
  for i in $(seq 1 "$N"); do
    st=$(tr -d '\n' < "$WORKDIR/burst_browse_status_$i")
    case "$st" in 5*) fail5xx=$((fail5xx+1));; esac
    if [ "$st" = "200" ] && ! jq -e '(.items // .entries)' "$WORKDIR/burst_browse_$i" >/dev/null 2>&1; then
      failcorrupt=$((failcorrupt+1))
    fi
  done
  [ "$fail5xx" -eq 0 ] && ok "$N concurrent GET /api/v1/browse: no 5xx" || bad "$fail5xx/$N concurrent /browse requests returned 5xx"
  [ "$failcorrupt" -eq 0 ] && ok "$N concurrent GET /api/v1/browse: no corrupted JSON bodies" || bad "$failcorrupt/$N concurrent /browse responses had malformed bodies"
else
  skip "concurrent GET bursts (no valid token)"
fi

# ── 4. Rate limiter scope: /pair is limited, unrelated routes are not ───────
# LAST — deliberately exhausts the 10-req/60s-per-IP window on /pair. The
# limiter's check() call is wired ONLY into pair_handler (router.rs never
# passes state.rate_limiter to any other handler), so this must NOT affect
# /health or authenticated /browse from the same IP.
section "Rate limiting scope (/api/v1/auth/pair only, ~10 per 60s per IP)"
got429=0
for i in $(seq 1 16); do
  st=$(jpost /api/v1/auth/pair '{"pairing_code":"ZZZZ-ZZZZ","device_name":"rl-conc"}')
  [ "$st" = "429" ] && { got429=1; break; }
done
[ "$got429" = 1 ] && ok "rapid /pair attempts from this IP eventually return 429" || bad "no 429 after 16 rapid /pair attempts"

expect "$(gstat /health '')" "GET /health unaffected by /pair rate limit (same IP)" 200
if [ -n "${TOKEN_B:-}" ]; then
  expect "$(gstat '/api/v1/browse?path=' "$TOKEN_B")" "GET /browse unaffected by /pair rate limit (same IP)" 200
else
  skip "browse-unaffected check (no valid token)"
fi

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
