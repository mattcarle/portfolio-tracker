#!/usr/bin/env bash
# Dumps the Portfolio Tracker database to ~/docker-backup/portfolio-tracker and deletes daily dumps older than 14 days.
# The app keeps running. Run it daily, e.g.:
#   35 3 * * * $HOME/portfolio-tracker/backup.sh >> $HOME/docker-backup/portfolio-tracker/backup.log 2>&1
#
# Restore (the roles must exist, as they do once the db container has started on its volume):
#   docker compose stop app
#   gunzip -c <dump> | docker compose exec -T db psql -v ON_ERROR_STOP=1 -U postgres portfolio_tracker
#   docker compose start app
set -euo pipefail
umask 077

cd "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
dest="$HOME/docker-backup/portfolio-tracker"
mkdir -p "$dest"
out="$dest/daily-portfolio_tracker-$(date +%Y%m%d-%H%M%S).sql.gz"

trap 'rm -f "$out.part"' EXIT
docker compose exec -T db pg_dump -U postgres --clean --if-exists portfolio_tracker | gzip > "$out.part"
# pg_dump ends a complete dump with this line
gunzip -c "$out.part" | tail -n 10 | grep -q "PostgreSQL database dump complete" || { echo "dump is incomplete" >&2; exit 1; }
mv "$out.part" "$out"
find "$dest" -name 'daily-portfolio_tracker-*.sql.gz' -mtime +14 -delete
echo "wrote $out"
