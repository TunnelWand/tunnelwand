#!/usr/bin/env bash
#
# tw-restore.sh — replicate TunnelWand's database from a tw-backup.sh bundle.
#
# Usage:
#   bash scripts/tw-restore.sh <bundle.tar.gz> [--force]
#
# Creates the 'tunnelwand' role (if missing) and restores the dump into a fresh
# 'tunnelwand' database, preserving ownership so the backend (which connects as
# the tunnelwand role) works. DESTRUCTIVE — replaces the tunnelwand DB.
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

PG_CONTAINER="${PG_CONTAINER:-tunnelwand-db}"
PG_SUPERUSER="${PG_SUPERUSER:-tunnelwand}"
TW_DB="${TW_DB:-tunnelwand}"
TW_DB_ROLE="${TW_DB_ROLE:-tunnelwand}"
TW_DB_PASSWORD="${TW_DB_PASSWORD:-tunnelwand@dev}"
FORCE="${TW_RESTORE_FORCE:-0}"

BUNDLE_ARG=""
for a in "$@"; do
  case "$a" in
    --force) FORCE=1 ;;
    *) BUNDLE_ARG="$a" ;;
  esac
done

if [ -t 1 ]; then
  C_OK=$'\033[32m'; C_WARN=$'\033[33m'; C_ERR=$'\033[31m'; C_DIM=$'\033[2m'; C_RST=$'\033[0m'
else
  C_OK=''; C_WARN=''; C_ERR=''; C_DIM=''; C_RST=''
fi
step() { printf '\n%s==>%s %s\n' "$C_OK" "$C_RST" "$*"; }
ok()   { printf '  %s✓%s %s\n' "$C_OK" "$C_RST" "$*"; }
warn() { printf '  %s!%s %s\n' "$C_WARN" "$C_RST" "$*"; }
die()  { printf '\n%serror:%s %s\n' "$C_ERR" "$C_RST" "$*" >&2; exit 1; }

# ── 1. Locate bundle ─────────────────────────────────────────────────────────
[ -n "$BUNDLE_ARG" ] || die "usage: bash scripts/tw-restore.sh <bundle.tar.gz> [--force]"
if [ -f "$BUNDLE_ARG" ]; then BUNDLE_FILE="$BUNDLE_ARG"
elif [ -f "$REPO_ROOT/backups/$BUNDLE_ARG" ]; then BUNDLE_FILE="$REPO_ROOT/backups/$BUNDLE_ARG"
else die "bundle not found: $BUNDLE_ARG"; fi
BUNDLE_FILE="$(cd "$(dirname "$BUNDLE_FILE")" && pwd)/$(basename "$BUNDLE_FILE")"

step "Checking target Postgres"
command -v docker >/dev/null 2>&1 || die "docker not found on PATH."
docker ps --format '{{.Names}}' | grep -qx "$PG_CONTAINER" \
  || die "Postgres container '$PG_CONTAINER' is not running (start it: docker compose up -d postgres in web/backend)."
ok "container '$PG_CONTAINER' is up"

# ── 2. Unpack ────────────────────────────────────────────────────────────────
STAGE="$(mktemp -d)"; trap 'rm -rf "$STAGE"' EXIT
tar -xzf "$BUNDLE_FILE" -C "$STAGE"
BUNDLE="$(find "$STAGE" -maxdepth 1 -type d -name 'tunnelwand-backup-*' | head -1)"
[ -n "$BUNDLE" ] || die "bundle layout unexpected (no tunnelwand-backup-* dir)."
DUMP="$(find "$BUNDLE/dumps" -name '*.dump' | head -1)"
[ -n "$DUMP" ] || die "no .dump in bundle."
[ -f "$BUNDLE/manifest.txt" ] && { step "Bundle manifest"; sed 's/^/  /' "$BUNDLE/manifest.txt"; }

# ── 3. Confirm (destructive) ─────────────────────────────────────────────────
if [ "$FORCE" != "1" ]; then
  printf '\n%sThis DROPS and replaces database "%s" in %s. Type "yes" to proceed: %s' \
    "$C_WARN" "$TW_DB" "$PG_CONTAINER" "$C_RST"
  read -r reply
  [ "$reply" = "yes" ] || die "aborted."
fi

# ── 4. Ensure role, then drop + recreate + restore (ownership preserved) ──────
step "Ensuring role '$TW_DB_ROLE'"
if [ "$(docker exec "$PG_CONTAINER" psql -U "$PG_SUPERUSER" -Atc "SELECT 1 FROM pg_roles WHERE rolname='$TW_DB_ROLE'")" != "1" ]; then
  docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_SUPERUSER" -d postgres \
    -c "CREATE ROLE \"$TW_DB_ROLE\" LOGIN PASSWORD '$TW_DB_PASSWORD'" >/dev/null
  ok "created role '$TW_DB_ROLE'"
else
  ok "role '$TW_DB_ROLE' exists"
fi

step "Restoring '$TW_DB'"
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_SUPERUSER" -d postgres >/dev/null <<SQL
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname='$TW_DB' AND pid<>pg_backend_pid();
DROP DATABASE IF EXISTS "$TW_DB";
CREATE DATABASE "$TW_DB" OWNER "$TW_DB_ROLE";
SQL
# No --no-owner: the dump records the tunnelwand owner, and the superuser can set
# it, so restored objects belong to the role the backend connects as.
docker exec -i "$PG_CONTAINER" pg_restore --no-privileges -U "$PG_SUPERUSER" -d "$TW_DB" < "$DUMP"
accounts="$(docker exec "$PG_CONTAINER" psql -U "$PG_SUPERUSER" -d "$TW_DB" -Atc "SELECT count(*) FROM auth_users" 2>/dev/null || echo '?')"
ok "restored $TW_DB (accounts: $accounts)"

cat <<EOF

${C_OK}=========================================${C_RST}
  TunnelWand restore complete
${C_OK}=========================================${C_RST}

  Database : $TW_DB (role $TW_DB_ROLE)

  Next: start the backend (go run ./cmd in web/backend).
EOF
