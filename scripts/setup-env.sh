#!/usr/bin/env sh
# Creates .env with random secrets and a VAPID key pair. Never overwrites an existing file.
set -eu
cd "$(dirname "$0")/.."
[ -e .env ] && { echo ".env already exists; leaving it alone."; exit 0; }

b64url() { base64 | tr -d '\n=' | tr '/+' '_-'; }
key=$(mktemp); trap 'rm -f "$key"' EXIT
openssl ecparam -name prime256v1 -genkey -noout -out "$key" 2>/dev/null
# DER offsets are fixed for P-256: 32-byte private scalar at 7, 65-byte uncompressed point at the end.
private=$(openssl ec -in "$key" -outform DER 2>/dev/null | dd bs=1 skip=7 count=32 2>/dev/null | b64url)
public=$(openssl ec -in "$key" -pubout -outform DER 2>/dev/null | tail -c 65 | b64url)

umask 077
sed -e "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(openssl rand -hex 24)|" \
    -e "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 48)|" \
    -e "s|^ADMIN_EMAIL=.*|ADMIN_EMAIL=admin@krikbuzz.local|" \
    -e "s|^ADMIN_PASSWORD=.*|ADMIN_PASSWORD=$(openssl rand -hex 12)|" \
    -e "s|^VAPID_PUBLIC_KEY=.*|VAPID_PUBLIC_KEY=$public|" \
    -e "s|^VAPID_PRIVATE_KEY=.*|VAPID_PRIVATE_KEY=$private|" \
    -e "s|^GRAFANA_PASSWORD=.*|GRAFANA_PASSWORD=$(openssl rand -hex 12)|" \
    .env.example > .env
echo "Created .env. The admin password is in it. Set CRICKET_DATA_API_KEY for matches. Add GEMINI_API_KEY to enable chat posting."
