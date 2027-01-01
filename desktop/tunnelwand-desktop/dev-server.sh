#!/bin/bash

# Dev server management for TunnelWand UI verification.
#
# Usage:
#   ./dev-server.sh start    # Start vite dev server on port 1420
#   ./dev-server.sh stop     # Stop the server
#   ./dev-server.sh restart  # Restart the server
#   ./dev-server.sh status   # Check if server is running
#
# The server runs in the background. PID is saved to /tmp/tw-dev-server.pid

PORT=1420
PID_FILE="/tmp/tw-dev-server.pid"
LOG_FILE="/tmp/tw-dev-server.log"
DIR="$(cd "$(dirname "$0")" && pwd)"

start_server() {
  # Kill any existing process on the port
  local existing=$(lsof -t -i:$PORT 2>/dev/null)
  if [ -n "$existing" ]; then
    echo "Killing existing process on port $PORT (PID: $existing)"
    kill $existing 2>/dev/null
    sleep 1
  fi

  cd "$DIR"
  npx vite dev --port $PORT > "$LOG_FILE" 2>&1 &
  local pid=$!
  echo $pid > "$PID_FILE"

  # Wait for server to be ready
  echo "Starting dev server on port $PORT..."
  for i in $(seq 1 15); do
    if curl -s -o /dev/null -w "%{http_code}" "http://localhost:$PORT/" 2>/dev/null | grep -q "200"; then
      echo "✓ Server running on http://localhost:$PORT (PID: $pid)"
      return 0
    fi
    sleep 1
  done

  echo "✗ Server failed to start. Check $LOG_FILE"
  return 1
}

stop_server() {
  # Kill by PID file
  if [ -f "$PID_FILE" ]; then
    local pid=$(cat "$PID_FILE")
    if kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null
      echo "✓ Stopped server (PID: $pid)"
    fi
    rm -f "$PID_FILE"
  fi

  # Also kill anything on the port
  local existing=$(lsof -t -i:$PORT 2>/dev/null)
  if [ -n "$existing" ]; then
    kill $existing 2>/dev/null
    echo "✓ Killed process on port $PORT"
  fi
}

check_status() {
  local code=$(curl -s -o /dev/null -w "%{http_code}" "http://localhost:$PORT/" 2>/dev/null)
  if [ "$code" = "200" ]; then
    local pid=$(lsof -t -i:$PORT 2>/dev/null | head -1)
    echo "✓ Server running on http://localhost:$PORT (PID: $pid)"
    return 0
  else
    echo "✗ Server not running"
    return 1
  fi
}

case "${1:-status}" in
  start)
    start_server
    ;;
  stop)
    stop_server
    ;;
  restart)
    stop_server
    sleep 1
    start_server
    ;;
  status)
    check_status
    ;;
  *)
    echo "Usage: $0 {start|stop|restart|status}"
    exit 1
    ;;
esac
