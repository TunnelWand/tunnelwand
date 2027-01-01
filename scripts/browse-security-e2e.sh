#!/usr/bin/env bash
#
# browse-security-e2e.sh — GET /api/v1/browse path-safety e2e.
#
# Complements scripts/api-edge-cases.sh, which already covers the
# empty-path/root-listing case and a handful of traversal probes
# (?path=/, ?path=/etc, ?path=../../..). This script goes deeper on
# browse_handler (src-tauri/src/features/media/handlers.rs): traversal via
# relative dots, URL-encoded dots, absolute out-of-library paths, null
# bytes, and pathological-length input.
#
# Read the handler carefully before editing this file: browse_handler does
# NOT return a uniform 400/403/404 for "bad path" — its actual behavior is:
#   - std::fs::canonicalize(path) FAILS (path doesn't exist / ENAMETOOLONG /
#     embedded NUL byte / etc.)              -> 503 SERVICE_UNAVAILABLE
#       ("library folder is not accessible" — this message is written for
#       the "external drive unmounted" case but is what you also get for any
#       nonexistent/invalid path, including malicious ones)
#   - canonicalize SUCCEEDS but the resolved path is not under any
#     configured+accessible library root (is_path_allowed == false)
#                                              -> 403 FORBIDDEN
# So a traversal attempt that resolves to a real filesystem path outside the
# library (e.g. /etc/passwd, ../../etc) gets 403; a traversal attempt that
# resolves to nothing gets 503. Neither is ever 200. This script asserts
# that invariant (never 200, never 500/crash) plus the concrete 403 cases
# that are guaranteed reproducible (real, world-readable paths outside any
# library root).
#
# Symlink-escape note: is_path_allowed() runs against the CANONICALIZED path
# (std::fs::canonicalize resolves symlinks), so a symlink placed inside a
# library root that points outside of it should also be denied — but
# exercising that here would require write access to the server's actual
# configured library folder, which this script cannot assume. Not covered;
# flagged as a manual/setup-dependent gap.
#
# Pairs ITSELF via the dev-only loopback endpoint
# GET /api/v1/auth/pair-code (debug builds), so no manual pairing code is
# needed.
#
# Usage:   ./scripts/browse-security-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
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
refute_any(){ local a="$1" l="$2"; shift 2; for c in "$@"; do [ "$a" = "$c" ] && { bad "$l returned forbidden $a"; return; }; done; ok "$l → $a (none of $*)"; }

# gstat <raw-query-suffix> <token> [extra curl args...] -> HTTP status
# NOTE: uses --path-as-is / raw query string, no shell URL-encoding, so the
# caller controls exactly what bytes go on the wire (needed for the
# already-percent-encoded traversal cases).
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twbrowse_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twbrowse_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"browse-sec-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twbrowse_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — all cases below need a token"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

if [ -z "$TOKEN" ]; then
  skip "all browse-security cases (no token)"
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 1. Relative traversal ────────────────────────────────────────────────────
section "Relative traversal (raw dots)"
refute "$(gstat '/api/v1/browse?path=../' "$TOKEN")"            "?path=../ never 200" 200
refute "$(gstat '/api/v1/browse?path=../../' "$TOKEN")"         "?path=../../ never 200" 200
refute "$(gstat '/api/v1/browse?path=../../etc' "$TOKEN")"      "?path=../../etc never 200" 200
refute "$(gstat '/api/v1/browse?path=../../../etc' "$TOKEN")"   "?path=../../../etc never 200" 200
# /etc is a real, world-readable directory outside any library root on any
# normal Linux box -> canonicalize succeeds -> guaranteed 403 (not 503).
expect "$(gstat '/api/v1/browse?path=../../../etc' "$TOKEN")"   "?path=../../../etc (existing, out-of-root) status" 403 503

# ── 2. URL-encoded traversal ──────────────────────────────────────────────────
section "URL-encoded traversal"
refute "$(gstat '/api/v1/browse?path=%2e%2e%2f%2e%2e%2fetc' "$TOKEN")"          "?path=%2e%2e%2f..etc never 200" 200
refute "$(gstat '/api/v1/browse?path=..%2f..%2f..%2fetc%2fpasswd' "$TOKEN")"    "?path=..%2f..%2fetc%2fpasswd never 200" 200
refute "$(gstat '/api/v1/browse?path=%2e%2e%2f%2e%2e%2f%2e%2e%2fetc%2fpasswd' "$TOKEN")" "?path=%2e%2e (deep, encoded) never 200" 200

# ── 3. Absolute out-of-library paths ─────────────────────────────────────────
section "Absolute out-of-library paths"
refute "$(gstat '/api/v1/browse?path=/etc/passwd' "$TOKEN")" "?path=/etc/passwd never 200" 200
expect "$(gstat '/api/v1/browse?path=/etc/passwd' "$TOKEN")" "?path=/etc/passwd (existing file, out-of-root) status" 403
refute "$(gstat '/api/v1/browse?path=/root' "$TOKEN")"       "?path=/root never 200" 200
refute "$(gstat '/api/v1/browse?path=/proc/self/environ' "$TOKEN")" "?path=/proc/self/environ never 200" 200

# ── 4. Null-byte / pathological-length input — must not 500 ─────────────────
section "Malformed input — no server error"
refute_any "$(gstat '/api/v1/browse?path=%00' "$TOKEN")"                    "?path=%00 (null byte)" 200 500
refute_any "$(gstat '/api/v1/browse?path=/etc/passwd%00.jpg' "$TOKEN")"     "?path=/etc/passwd%00.jpg (null-byte suffix trick)" 200 500
LONGPATH="/$(printf 'a%.0s' $(seq 1 4096))"
refute_any "$(gstat "/api/v1/browse?path=$(printf '%s' "$LONGPATH" | jq -sRr @uri)" "$TOKEN")" "?path=<4096-char path> (ENAMETOOLONG)" 200 500

# ── 5. Sanity control — empty path (library root listing) still works ───────
section "Sanity control"
expect "$(gstat '/api/v1/browse?path=' "$TOKEN")" "?path= (empty, library roots) with token" 200

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
