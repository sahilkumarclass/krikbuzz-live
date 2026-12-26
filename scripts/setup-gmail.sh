#!/usr/bin/env bash
# Run on the machine that hosts the API. Never pass the app password as a command-line argument.
set -euo pipefail
set +x
cd "$(dirname "$0")/.."
umask 077
[[ -f .env ]] || ./scripts/setup-env.sh
read -r -p 'Gmail sender address: ' sender
if [[ ! "$sender" =~ ^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$ ]]; then
  echo 'Enter the full email address of the sending Google account.' >&2
  exit 1
fi
read -rs -p 'Google app password (hidden): ' secret
printf '\n'
secret=${secret//[[:space:]]/}
if [[ ! "$secret" =~ ^[a-zA-Z0-9]{16}$ ]]; then
  echo 'Use the 16-character app password from your Google account.' >&2
  exit 1
fi
tmp=$(mktemp ./.env.gmail.XXXXXXXX)
trap 'rm -f "$tmp"' EXIT
sed -e '/^GMAIL_ADDRESS=/d' -e '/^GMAIL_APP_PASSWORD=/d' .env > "$tmp"
printf '\nGMAIL_ADDRESS=%s\nGMAIL_APP_PASSWORD=%s\n' "$sender" "$secret" >> "$tmp"
mv "$tmp" .env
echo 'Saved Gmail settings in .env. Restart the backend to load them.'
