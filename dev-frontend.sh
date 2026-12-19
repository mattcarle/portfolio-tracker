#!/usr/bin/env bash
# Runs the Vite dev server on port 5176 over HTTPS (certificate in certs/), proxying /portfolio-tracker/api to the
# backend from ./dev-backend.sh. Open https://localhost:5176/portfolio-tracker/
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$repo_root/frontend"

if (echo >/dev/tcp/127.0.0.1/5176) 2>/dev/null; then
  echo "Port 5176 is already in use (frontend already running?). Stop it, then run this again." >&2
  exit 1
fi
[ -d node_modules ] || npm install

echo "Frontend: https://localhost:5176/portfolio-tracker/"
exec npm run dev
