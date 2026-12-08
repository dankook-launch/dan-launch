#!/usr/bin/env bash
# Same IC-1..4 SQL as the application, in one read-only repeatable snapshot.
set -euo pipefail
DB_HOST=${DB_HOST:-${PGHOST:-localhost}}
DB_PORT=${DB_PORT:-${PGPORT:-5432}}
DB_USER=${DB_USER:-${PGUSER:-launch}}
DB_NAME=${DB_NAME:-launch}
script_dir=$(cd "$(dirname "$0")" && pwd -P)
sql="$script_dir/../backend/src/main/resources/settle/integrity.sql"
command -v psql >/dev/null
command -v awk >/dev/null
[[ -r "$sql" ]] || { printf 'Cannot read integrity SQL: %s\n' "$sql" >&2; exit 1; }

result=$(
  awk 'BEGIN { RS=";"; print "BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;" }
       /[^[:space:]]/ { n++; printf "SELECT '\''IC-%d'\'', COUNT(*) FROM (\n%s\n) violation;\n", n, $0 }
       END { print "COMMIT;"; if (n != 4) exit 1 }' "$sql" |
    psql --no-psqlrc --no-password --quiet --tuples-only --no-align --set=ON_ERROR_STOP=1 \
      --host="$DB_HOST" --port="$DB_PORT" --username="$DB_USER" --dbname="$DB_NAME"
)
printf '%s\n' "$result"
failed=0
index=0
while IFS='|' read -r code count; do
  index=$((index + 1))
  [[ "$code" == "IC-$index" && "$count" == 0 ]] || failed=1
done <<< "$result"
[[ "$index" == 4 && "$failed" == 0 ]]
