#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
  export JAVA_HOME="$(/usr/libexec/java_home -F -v 21 2>/dev/null || /usr/libexec/java_home -F -v 23 2>/dev/null || /usr/libexec/java_home)"
fi

if [[ ! -x frontend/node_modules/.bin/vite ]]; then npm --prefix frontend ci; fi
npm --prefix frontend run build
(cd backend && ./mvnw -ntp -Pserver-jar clean package)

build=backend/target/server
"${JAVA_HOME:+$JAVA_HOME/bin/}jar" tf "$build/krikbuzz.jar" > "$build/contents.txt"
for resource in static/index.html application.yml db/migration/V3__cricket_data.sql db/migration/V4__email_verification.sql; do
  grep -Fxq "BOOT-INF/classes/$resource" "$build/contents.txt" || {
    echo "Missing server resource: $resource" >&2
    exit 1
  }
done
mkdir -p dist
cp "$build/krikbuzz.jar" dist/krikbuzz.jar
chmod 644 dist/krikbuzz.jar

# Use an explicit file list so local configuration and VM keys stay on this machine.
COPYFILE_DISABLE=1 tar -czf dist/krikbuzz-server.tar.gz \
  -C "$PWD/dist" krikbuzz.jar \
  -C "$PWD/infrastructure/server" compose.yaml SERVER.md \
  -C "$PWD" .env.example scripts/setup-env.sh scripts/setup-gmail.sh
echo "Built dist/krikbuzz.jar and dist/krikbuzz-server.tar.gz"
