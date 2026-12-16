#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
ddl="${1:?Pass Prisma-generated SQL as the first argument}"
container="sevam-prisma-test-$$"
docker run -d --name "$container" -e POSTGRES_HOST_AUTH_METHOD=trust postgres:16-alpine >/dev/null
trap 'docker rm -f "$container" >/dev/null' EXIT
for attempt in $(seq 1 60); do
  if docker exec "$container" pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; then break; fi
  sleep 1
done
sql() {
  docker exec -i -e 'PGOPTIONS=-c client_min_messages=warning' "$container" psql -U postgres -q -v ON_ERROR_STOP=1
}
sql < "$root/supabase/tests/fixtures/prisma_prerequisites.sql"
sql < "$ddl"
preflight="$(sql -t < "$root/supabase/tests/schema_preflight.sql")"
if [[ $preflight == *MISSING* || $preflight == *TYPE_MISMATCH* || $preflight != *OK* ]]; then
  echo 'Shared schema preflight failed' >&2
  exit 1
fi
for migration in "$root"/supabase/migrations/*.sql; do
  if ! sql < "$migration" >/dev/null; then
    echo "Migration failed: $(basename "$migration")" >&2
    exit 1
  fi
done
printf "select public.partner_readiness_report();\n" | sql >/dev/null
