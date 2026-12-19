#!/usr/bin/env bash
# Runs the backend for local development on port 8083 over HTTPS (certificate in certs/, matching the frontend dev server).
# Needs PostgreSQL on localhost:5432 (see DB_URL in application.yml) and src/main/resources/portfolio-tracker-secret.properties.
# Reminder links are also written to the log (MAIL_LOG_LINKS=true), so no mail server is needed.
# Anything you set in the environment wins, e.g. APP_BASE_URL=https://192.168.1.20:5176/portfolio-tracker to use it from a phone.
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$repo_root"
port="${SERVER_PORT:-8083}"

if (echo >"/dev/tcp/127.0.0.1/$port") 2>/dev/null; then
  echo "Port $port is already in use (an older backend still running?). Stop it, then run this again." >&2
  exit 1
fi
(echo >/dev/tcp/127.0.0.1/5432) 2>/dev/null \
  || echo "Warning: nothing is listening on localhost:5432 - start PostgreSQL first (the backend will fail to start without it)." >&2

export MAIL_LOG_LINKS="${MAIL_LOG_LINKS:-true}"
if [ -f certs/localhost.p12 ]; then
  scheme=https
else
  scheme=http
  export SSL_ENABLED="${SSL_ENABLED:-false}"
fi
export APP_BASE_URL="${APP_BASE_URL:-$scheme://localhost:5176/portfolio-tracker}"

echo "Backend on $scheme://localhost:$port  (app URL $APP_BASE_URL)"
exec ./mvnw spring-boot:run
