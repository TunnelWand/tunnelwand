#!/usr/bin/env bash
set -euo pipefail

DESKTOP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# Repo root is two levels up after the v1.0 restructure:
# tunnelwand/desktop/tunnelwand-desktop/  →  tunnelwand/
PROJECT_DIR="$(cd "$DESKTOP_DIR/../.." && pwd)"
TUNNELWAND_BACKEND_DIR="$PROJECT_DIR/web/backend"
TUNNELWAND_BACKEND_LOG="/tmp/tunnelwand-backend.log"
TUNNELWAND_DB_CONTAINER="tunnelwand-db"
TUNNELWAND_DB_SERVICE="postgres"
FRONTEND_URL="http://localhost:1420/"

started_pids=()

ensure_postgres() {
  if ! command -v docker >/dev/null 2>&1; then
    echo "docker not found; skipping Postgres auto-start." >&2
    return 0
  fi

  if [ ! -f "$TUNNELWAND_BACKEND_DIR/docker-compose.yml" ]; then
    echo "No docker-compose.yml in $TUNNELWAND_BACKEND_DIR; skipping Postgres auto-start." >&2
    return 0
  fi

  # `docker compose up -d` (rather than `docker start`) so that changes to the
  # compose files — most importantly the published Postgres port in
  # docker-compose.override.yml — are actually applied to the container.
  echo "Bringing up Postgres via docker compose ($TUNNELWAND_DB_SERVICE)..."
  if ! (cd "$TUNNELWAND_BACKEND_DIR" && docker compose up -d "$TUNNELWAND_DB_SERVICE"); then
    echo "docker compose up -d $TUNNELWAND_DB_SERVICE failed." >&2
    return 1
  fi

  for _ in $(seq 1 30); do
    if [ "$(docker inspect -f '{{.State.Health.Status}}' "$TUNNELWAND_DB_CONTAINER" 2>/dev/null || true)" = "healthy" ]; then
      echo "Postgres ready: $TUNNELWAND_DB_CONTAINER ($(docker port "$TUNNELWAND_DB_CONTAINER" 5432/tcp 2>/dev/null | head -1))"
      return 0
    fi
    sleep 1
  done

  echo "Postgres container '$TUNNELWAND_DB_CONTAINER' did not become healthy in time." >&2
  docker logs --tail 40 "$TUNNELWAND_DB_CONTAINER" >&2 2>/dev/null || true
  return 1
}

health_ok() {
  curl -fsS --max-time 2 "$1" >/dev/null 2>&1
}

wait_for_health() {
  local name="$1"
  local url="$2"
  local log_file="$3"

  for _ in $(seq 1 30); do
    if health_ok "$url"; then
      echo "$name ready: $url"
      return 0
    fi
    sleep 1
  done

  echo "$name failed to become ready. Last log lines from $log_file:" >&2
  tail -80 "$log_file" >&2 || true
  return 1
}

start_go_service() {
  local name="$1"
  local dir="$2"
  local health_url="$3"
  local log_file="$4"

  if health_ok "$health_url"; then
    echo "$name already running: $health_url"
    return 0
  fi

  if [ ! -d "$dir" ]; then
    echo "$name directory not found: $dir" >&2
    return 1
  fi

  echo "Starting $name..."
  (
    cd "$dir"
    GOCACHE="${GOCACHE:-/tmp/tunnelwand-go-build-cache}" go run ./cmd
  ) >"$log_file" 2>&1 &

  started_pids+=("$!")
  wait_for_health "$name" "$health_url" "$log_file"
}

cleanup() {
  for pid in "${started_pids[@]}"; do
    if kill -0 "$pid" >/dev/null 2>&1; then
      kill "$pid" >/dev/null 2>&1 || true
    fi
  done
}
trap cleanup EXIT INT TERM

ensure_postgres
start_go_service "TunnelWand backend" "$TUNNELWAND_BACKEND_DIR" "http://localhost:8188/health" "$TUNNELWAND_BACKEND_LOG"

cd "$DESKTOP_DIR"
if health_ok "$FRONTEND_URL"; then
  echo "Vite already running: $FRONTEND_URL"
  echo "Keeping backend services attached for this Tauri dev session."
  while true; do
    sleep 3600
  done
fi

exec npm run dev
