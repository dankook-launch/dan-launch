#!/usr/bin/env bash
# Restore to a NEW database only. Never drop, clean or overwrite an existing database.
set -euo pipefail
if [[ $# != 2 ]]; then printf 'Usage: %s ARCHIVE NEW_DATABASE\n' "$0" >&2; exit 2; fi
archive=$1
target=$2
DB_HOST=${DB_HOST:-${PGHOST:-localhost}}
DB_PORT=${DB_PORT:-${PGPORT:-5432}}
DB_USER=${DB_USER:-${PGUSER:-launch}}
DB_NAME=${DB_NAME:-launch}
script_dir=$(cd "$(dirname "$0")" && pwd -P)
[[ -f "$archive" ]] || { printf 'Archive not found\n' >&2; exit 2; }
archive="$(cd "$(dirname "$archive")" && pwd -P)/$(basename "$archive")"
[[ "$target" =~ ^[a-zA-Z_][a-zA-Z0-9_]*$ && ${#target} -le 63 ]] || {
  printf 'Use a database name of 1-63 ASCII letters, digits or underscores, starting with a letter or underscore\n' >&2; exit 2;
}
case "$target" in "$DB_NAME"|launch|postgres|template0|template1)
  printf 'Refusing source/reserved database: %s\n' "$target" >&2; exit 2;;
esac
for tool in createdb pg_restore psql awk; do command -v "$tool" >/dev/null; done
pg_restore --list "$archive" >/dev/null
createdb --no-password --host="$DB_HOST" --port="$DB_PORT" --username="$DB_USER" \
  --maintenance-db=postgres --template=template0 "$target"

# Portable isolated rehearsal: objects belong to DB_USER. Reapply C's production roles separately.
if ! pg_restore --no-password --host="$DB_HOST" --port="$DB_PORT" --username="$DB_USER" \
  --dbname="$target" --single-transaction --exit-on-error --no-owner --no-privileges "$archive"; then
  printf 'Restore failed. New database %s is left for inspection; no automatic deletion or app switch.\n' "$target" >&2
  exit 1
fi
DB_NAME="$target" bash "$script_dir/check-integrity.sh"
printf 'Restored and verified: %s. Application remains unchanged.\n' "$target"
