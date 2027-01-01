#!/usr/bin/env bash
#
# tw-backup.sh — capture TunnelWand's own state for replication on another machine.
#
# The database holds the accounts: emails, password hashes and sessions. Treat a
# bundle as personal data and never commit it.
#
# Output: backups/tunnelwand-backup-<timestamp>.tar.gz
#
# Note: uploaded media on disk is NOT included (replicate that separately if used).
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

PG_CONTAINER="${PG_CONTAINER:-tunnelwand-db}"
PG_SUPERUSER="${PG_SUPERUSER:-tunnelwand}"
TW_DB="${TW_DB:-tunnelwand}"
TW_DB_ROLE="${TW_DB_ROLE:-tunnelwand}"
OUT_DIR="${OUT_DIR:-$REPO_ROOT/backups}"

if [ -t 1 ]; then
  C_OK=$'\033[32m'; C_WARN=$'\033[33m'; C_ERR=$'\033[31m'; C_DIM=$'\033[2m'; C_RST=$'\033[0m'
else
  C_OK=''; C_WARN=''; C_ERR=''; C_DIM=''; C_RST=''
fi
step() { printf '\n%s==>%s %s\n' "$C_OK" "$C_RST" "$*"; }
ok()   { printf '  %s✓%s %s\n' "$C_OK" "$C_RST" "$*"; }
warn() { printf '  %s!%s %s\n' "$C_WARN" "$C_RST" "$*"; }
die()  { printf '\n%serror:%s %s\n' "$C_ERR" "$C_RST" "$*" >&2; exit 1; }

# ── 1. Preconditions ─────────────────────────────────────────────────────────
step "Checking Postgres"
command -v docker >/dev/null 2>&1 || die "docker not found on PATH."
docker ps --format '{{.Names}}' | grep -qx "$PG_CONTAINER" \
  || die "Postgres container '$PG_CONTAINER' is not running (start it: docker compose up -d postgres in web/backend)."
docker exec "$PG_CONTAINER" psql -U "$PG_SUPERUSER" -Atc \
  "SELECT 1 FROM pg_database WHERE datname='$TW_DB'" | grep -q 1 \
  || die "database '$TW_DB' not found — start the backend once first."
ok "container '$PG_CONTAINER' up, database '$TW_DB' present"

# ── 2. Dump ──────────────────────────────────────────────────────────────────
TS="$(date -u +%Y%m%d-%H%M%S)"
STAGE="$(mktemp -d)"; trap 'rm -rf "$STAGE"' EXIT
BUNDLE="$STAGE/tunnelwand-backup-$TS"
mkdir -p "$BUNDLE/dumps"

step "Dumping '$TW_DB' (pg_dump -Fc)"
docker exec "$PG_CONTAINER" pg_dump -Fc -U "$PG_SUPERUSER" "$TW_DB" > "$BUNDLE/dumps/$TW_DB.dump"
size="$(du -h "$BUNDLE/dumps/$TW_DB.dump" | cut -f1)"
ok "$TW_DB ($size)"
accounts="$(docker exec "$PG_CONTAINER" psql -U "$PG_SUPERUSER" -d "$TW_DB" -Atc \
  "SELECT count(*) FROM auth_users" 2>/dev/null || echo '?')"
ok "accounts: $accounts"

# ── 3. Manifest + bundle ─────────────────────────────────────────────────────
{
  echo "created_at=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "source_host=$(hostname)"
  echo "database=$TW_DB"
  echo "db_role=$TW_DB_ROLE"
} >"$BUNDLE/manifest.txt"

step "Packaging"
mkdir -p "$OUT_DIR"
OUT_FILE="$OUT_DIR/tunnelwand-backup-$TS.tar.gz"
tar -czf "$OUT_FILE" -C "$STAGE" "tunnelwand-backup-$TS"
ok "wrote $(du -h "$OUT_FILE" | cut -f1) → ${OUT_FILE#"$REPO_ROOT"/}"

cat <<EOF

${C_OK}=========================================${C_RST}
  TunnelWand backup complete
${C_OK}=========================================${C_RST}

  Bundle   : ${OUT_FILE#"$REPO_ROOT"/}
  Database : $TW_DB (role $TW_DB_ROLE)

  Restore on another machine:
    bash scripts/tw-restore.sh "$(basename "$OUT_FILE")"
  Copy PASETO_SYMMETRIC_KEY separately if signed-in clients should stay valid.
EOF
