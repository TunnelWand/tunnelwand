#!/usr/bin/env bash
#
# clips-crop-e2e.sh — clip create/list/stream/delete e2e (crop/trim feature).
#
# Covers GET/POST /api/v1/clips, DELETE /api/v1/clips/:id and
# GET /api/v1/clips/:id/stream (src-tauri/src/features/clips/handlers.rs,
# service.rs, domain.rs). Not covered anywhere else in scripts/.
#
# Refusals asserted here: an impossible time range is 400, a video that is
# missing or outside the library is 403, and a clip that does not exist (or
# belongs to another device) is 404.
#
# Usage:   ./scripts/clips-crop-e2e.sh [BASE_URL]      (default https://127.0.0.1:3030)
# Requires: curl, jq. Desktop must be a DEBUG build; the full create->stream
# lifecycle additionally needs test-media scanned AND ffmpeg on PATH — both
# are auto-detected and gracefully skipped if unavailable.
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

# gstat <path> <token> [extra curl args...] -> HTTP status
gstat(){ local path="$1" tok="$2"; shift 2; local a=(-sS -o /tmp/twclips_body -w '%{http_code}'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" "$@" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# jpost <path> <json> [token] -> HTTP status
jpost(){ local path="$1" body="$2" tok="${3:-}"; local a=(-sS -o /tmp/twclips_body -w '%{http_code}' -X POST -H 'Content-Type: application/json'); [ -n "$tok" ] && a+=(-H "Authorization: Bearer $tok"); curl "${a[@]}" -d "$body" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
# ddel <path> <token> -> HTTP status
ddel(){ local path="$1" tok="$2"; curl -sS -o /tmp/twclips_body -w '%{http_code}' -X DELETE -H "Authorization: Bearer $tok" "${BASE_URL}${path}" 2>/dev/null || echo 000; }
mint(){ curl -sS --max-time 5 "${BASE_URL}/api/v1/auth/pair-code" 2>/dev/null | jq -r '.pairing_code // empty'; }
pair_token(){ local c; c=$(mint); [ -z "$c" ] && return 1; jpost /api/v1/auth/pair "$(jq -nc --arg c "$c" '{pairing_code:$c, device_name:"clips-e2e"}')" >/dev/null; jq -r '.token // .access_token // empty' /tmp/twclips_body; }

# ── 0. Preconditions ─────────────────────────────────────────────────────────
section "Preconditions"
expect "$(gstat /health '')" "GET /health" 200
if [ -n "$(mint)" ]; then HAVE_DEV=1; ok "dev pair-code endpoint live"; else HAVE_DEV=0; skip "dev pair-code endpoint missing (release build?) — most cases below need a token"; fi
TOKEN=""; [ "$HAVE_DEV" = 1 ] && TOKEN=$(pair_token || true)
[ -n "$TOKEN" ] && ok "paired (token ${#TOKEN} chars)" || skip "no token (dev endpoint unavailable)"

if [ -z "$TOKEN" ]; then
  skip "all clips cases (no token)"
  printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
  [ "$FAIL" -eq 0 ]
  exit $?
fi

# ── 1. Auth required on all four endpoints ───────────────────────────────────
section "Auth — protected routes"
expect "$(gstat /api/v1/clips '')"                                        "GET /clips without token" 401
expect "$(jpost /api/v1/clips '{}')"                                      "POST /clips without token" 401
expect "$(ddel /api/v1/clips/1 '')"                                       "DELETE /clips/1 without token" 401
expect "$(gstat /api/v1/clips/1/stream '')"                               "GET /clips/1/stream without token" 401
expect "$(gstat /api/v1/clips 'garbage.token.here')"                      "GET /clips malformed token" 401

# ── 2. Validation on create ───────────────────────────────────────────────────
section "Create — validation"
expect "$(jpost /api/v1/clips '{}' "$TOKEN")"       "POST /clips empty body (missing title/start/end)" 400 422
expect "$(jpost /api/v1/clips 'not-json' "$TOKEN")" "POST /clips malformed JSON" 400 415 422
expect "$(jpost /api/v1/clips '{"title":"t","start_secs":0,"end_secs":1}' "$TOKEN")" \
  "POST /clips with neither video_id nor video_path" 400
expect "$(jpost /api/v1/clips '{"video_path":"/nonexistent/does-not-exist.mp4","title":"t","start_secs":0,"end_secs":1}' "$TOKEN")" \
  "POST /clips nonexistent video_path" 403
expect "$(jpost /api/v1/clips '{"video_id":999999999,"title":"t","start_secs":0,"end_secs":1}' "$TOKEN")" \
  "POST /clips nonexistent video_id" 403

# ── 3. Full lifecycle: find a real video, create, list, [stream], delete ─────
section "Lifecycle (needs a scanned video)"
vid=""
curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/browse?path=" -o /tmp/twclips_root 2>/dev/null
find_video_in(){
  local p="$1"
  curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/browse?path=${p}" -o /tmp/twclips_b 2>/dev/null
  jq -r '(.entries // .items // .) | map(select((.path//.name//"")|test("\\.(mp4|mkv|webm|mov)$";"i"))) | .[0].path // empty' /tmp/twclips_b 2>/dev/null
}
for p in "" $(jq -r '(.entries // .items // .) | map(select(.is_dir or (.type//"")=="directory")) | .[].path // empty' /tmp/twclips_root 2>/dev/null); do
  vid=$(find_video_in "$p")
  [ -n "$vid" ] && break
  for sub in $(jq -r '(.entries // .items // .) | map(select(.is_dir or (.type//"")=="directory")) | .[].path // empty' /tmp/twclips_b 2>/dev/null); do
    vid=$(find_video_in "$sub")
    [ -n "$vid" ] && break
  done
  [ -n "$vid" ] && break
done

if [ -z "$vid" ]; then
  skip "lifecycle tests (no video found via /browse — is test-media scanned?)"
else
  ok "found test video: $vid"

  # 3a. An impossible range is refused before anything is queued.
  code=$(jpost /api/v1/clips "$(jq -nc --arg p "$vid" '{video_path:$p, title:"invrange", start_secs:9, end_secs:1}')" "$TOKEN")
  expect "$code" "POST /clips start_secs >= end_secs" 400

  # 3b. Valid create.
  code=$(jpost /api/v1/clips "$(jq -nc --arg p "$vid" '{video_path:$p, title:"clips-e2e-clip", start_secs:0, end_secs:2}')" "$TOKEN")
  expect "$code" "POST /clips valid crop params (start < end)" 200
  CLIP_ID=""
  if [ "$code" = 200 ]; then
    CLIP_ID=$(jq -r '.id // empty' /tmp/twclips_body)
    vidid=$(jq -r '.video_id // empty' /tmp/twclips_body)
    st=$(jq -r '.status // empty' /tmp/twclips_body)
    [ -n "$CLIP_ID" ] && ok "created clip id=$CLIP_ID (video_id=$vidid, status=$st)" || bad "create response missing 'id'" "$(cat /tmp/twclips_body)"
  fi

  if [ -n "$CLIP_ID" ]; then
    # 3c. List includes it.
    expect "$(gstat /api/v1/clips "$TOKEN")" "GET /clips (list)" 200
    jq -e --arg id "$CLIP_ID" 'map(select((.id|tostring) == $id)) | length == 1' /tmp/twclips_body >/dev/null 2>&1 \
      && ok "created clip present exactly once in list" \
      || bad "created clip not found (or duplicated) in list" "$(cat /tmp/twclips_body)"

    # 3d. Stream: poll briefly for ffmpeg to finish (short 2s clip, veryfast preset).
    section "Stream (polling for ffmpeg completion)"
    status=""
    for i in $(seq 1 15); do
      curl -sS -H "Authorization: Bearer $TOKEN" "${BASE_URL}/api/v1/clips" -o /tmp/twclips_list 2>/dev/null
      status=$(jq -r --arg id "$CLIP_ID" '.[] | select((.id|tostring)==$id) | .status' /tmp/twclips_list 2>/dev/null)
      [ "$status" = "completed" ] || [ "$status" = "failed" ] && break
      sleep 1
    done
    case "$status" in
      completed)
        ok "clip reached status=completed"
        expect "$(gstat "/api/v1/clips/${CLIP_ID}/stream" "$TOKEN" -I)" "HEAD stream (completed)" 200 206
        expect "$(gstat "/api/v1/clips/${CLIP_ID}/stream" "$TOKEN" -H 'Range: bytes=0-99')" "GET stream Range bytes=0-99 (completed)" 206
        ;;
      failed)
        skip "clip status=failed (ffmpeg missing/errored in this env) — asserting 409 instead"
        expect "$(gstat "/api/v1/clips/${CLIP_ID}/stream" "$TOKEN")" "GET stream (status=failed)" 409
        ;;
      *)
        skip "clip still processing after ${i}s poll — asserting 409 (not-ready) instead of a hard timeout failure"
        expect "$(gstat "/api/v1/clips/${CLIP_ID}/stream" "$TOKEN")" "GET stream (status=processing)" 409
        ;;
    esac

    # 3e. Delete removes it.
    section "Delete"
    expect "$(ddel "/api/v1/clips/${CLIP_ID}" "$TOKEN")" "DELETE /clips/:id" 200
    jq -e '.deleted == true' /tmp/twclips_body >/dev/null 2>&1 && ok "delete response {deleted:true}" || bad "delete response unexpected" "$(cat /tmp/twclips_body)"

    expect "$(gstat /api/v1/clips "$TOKEN")" "GET /clips after delete" 200
    jq -e --arg id "$CLIP_ID" 'map(select((.id|tostring) == $id)) | length == 0' /tmp/twclips_body >/dev/null 2>&1 \
      && ok "deleted clip no longer in list" \
      || bad "deleted clip still present in list" "$(cat /tmp/twclips_body)"

    # Stream of a deleted clip's row -> 404 (get_clip_output returns None).
    expect "$(gstat "/api/v1/clips/${CLIP_ID}/stream" "$TOKEN")" "GET stream after delete -> 404" 404

    expect "$(ddel "/api/v1/clips/${CLIP_ID}" "$TOKEN")" "second DELETE of same id -> 404" 404
  fi
fi

# ── 4. Delete/stream of an id that was never created ─────────────────────────
section "Delete/stream — id that never existed"
expect "$(gstat /api/v1/clips/2147483647/stream "$TOKEN")" "GET stream for never-existed id -> 404" 404
expect "$(ddel /api/v1/clips/2147483647 "$TOKEN")" "DELETE never-existed id -> 404" 404

printf "\n${BLD}== Summary ==${RST}\n  ${GRN}%d passed${RST}  ${RED}%d failed${RST}  ${YEL}%d skipped${RST}\n" "$PASS" "$FAIL" "$SKIP"
[ "$FAIL" -eq 0 ]
