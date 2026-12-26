#!/usr/bin/env bash
# Run the full local stack. Only stop processes started here.
set -euo pipefail
cd "$(dirname "$0")/.."
./scripts/setup-env.sh
docker compose -f docker-compose.dev.yml up -d

backend_pid=
stop_backend() {
  if [[ -n "$backend_pid" ]]; then
    kill -TERM "$backend_pid" 2>/dev/null || true
    wait "$backend_pid" 2>/dev/null || true
  fi
}
trap stop_backend EXIT
trap 'exit 130' INT TERM

has_backend() {
  curl -fsS --max-time 2 "http://127.0.0.1:$1/api/health" 2>/dev/null | grep -q '"status":"ok"'
}

port=${SERVER_PORT:-8088}
if [[ -z "${SERVER_PORT:-}" ]] && ! has_backend 8088 && has_backend 8080; then port=8080; fi
if has_backend "$port"; then
  echo "Using the running backend on port $port"
else
  if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
    export JAVA_HOME="$(/usr/libexec/java_home -F -v 21 2>/dev/null || /usr/libexec/java_home -F -v 23 2>/dev/null || /usr/libexec/java_home)"
  fi
  (cd backend && ./mvnw -q -DskipTests package)
  (
    set -a
    source .env
    set +a
    export REDIS_HOST=127.0.0.1 SERVER_PORT="$port"
    exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar backend/target/krikbuzz.jar
  ) &
  backend_pid=$!
  for ((i=0; i<90; i++)); do
    if has_backend "$port"; then break; fi
    if ! kill -0 "$backend_pid" 2>/dev/null; then echo "Backend stopped during startup." >&2; exit 1; fi
    sleep 1
  done
  has_backend "$port" || { echo "Backend startup timed out." >&2; exit 1; }
fi

if curl -fsS --max-time 2 http://localhost:5173/ 2>/dev/null | grep -q 'Krikbuzz'; then
  echo "Frontend already running at http://localhost:5173"
  if [[ -n "$backend_pid" ]]; then wait "$backend_pid"; fi
else
  if [[ ! -x frontend/node_modules/.bin/vite ]]; then npm --prefix frontend ci; fi
  API_TARGET="http://127.0.0.1:$port" npm --prefix frontend run dev
fi
