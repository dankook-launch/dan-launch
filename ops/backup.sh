#!/usr/bin/env bash
# PostgreSQL custom-format backup. Passwords use libpq (PGPASSFILE/PGPASSWORD), never command arguments.
set -euo pipefail
umask 077

DB_HOST=${DB_HOST:-${PGHOST:-localhost}}
DB_PORT=${DB_PORT:-${PGPORT:-5432}}
DB_USER=${DB_USER:-${PGUSER:-launch}}
DB_NAME=${DB_NAME:-launch}
BACKUP_DIR=${BACKUP_DIR:-/backup}
for tool in pg_dump pg_restore mktemp find; do command -v "$tool" >/dev/null; done
mkdir -p -- "$BACKUP_DIR"
BACKUP_DIR=$(cd "$BACKUP_DIR" && pwd -P)
temporary=$(mktemp "$BACKUP_DIR/.launch_$(date -u +%Y%m%dT%H%M%SZ)_XXXXXX")
trap 'rm -f -- "$temporary"' EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
name=${temporary##*/}
archive="$BACKUP_DIR/${name#.}.dump"

pg_dump --no-password --host="$DB_HOST" --port="$DB_PORT" --username="$DB_USER" \
  --dbname="$DB_NAME" --format=custom --file="$temporary"
pg_restore --list "$temporary" >/dev/null
# Publish atomically without replacing any existing archive, even on a filename collision.
ln "$temporary" "$archive"
rm -f -- "$temporary"

# Delete only this script's completed archives, and only after a new backup succeeds.
# -mtime +13 means at least 14 complete 24-hour periods; .partial/other files are excluded.
find "$BACKUP_DIR" -maxdepth 1 -type f -name 'launch_????????T??????Z_??????.dump' -mtime +13 -delete
printf '%s\n' "$archive"
