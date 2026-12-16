#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d)"
project="sevam-gateway-test"
db="supabase_db_${project}"

# Never stop an existing stack belonging to someone else.
if docker ps -a --format '{{.Names}}' | grep -Fxq "$db"; then
  rmdir "$work"
  echo "Local test project already exists: $project" >&2
  exit 1
fi

cleanup() {
  supabase stop --workdir "$work" --no-backup >/dev/null 2>&1 || true
  rm -rf -- "$work"
}
trap cleanup EXIT
mkdir -p "$work/supabase"
cp "$root/supabase/tests/local_gateway_config.toml" "$work/supabase/config.toml"
cp -R "$root/supabase/functions" "$work/supabase/functions"
supabase start --workdir "$work" --exclude studio,realtime,imgproxy,logflare,vector,supavisor,postgres-meta,mailpit >/dev/null
docker exec -i "$db" psql -U postgres -q -v ON_ERROR_STOP=1 < "$root/supabase/tests/fixtures/local_shared_schema.sql"
for migration in "$root"/supabase/migrations/*.sql; do
  docker exec -i "$db" psql -U postgres -q -v ON_ERROR_STOP=1 < "$migration" >/dev/null 2>&1 || {
    echo "Migration failed: $(basename "$migration")" >&2
    exit 1
  }
done
status="$(supabase status --workdir "$work" -o json 2>/dev/null)"
export LOCAL_SUPABASE_URL="$(printf '%s' "$status" | node -p 'JSON.parse(require("fs").readFileSync(0, "utf8")).API_URL')"
export LOCAL_SUPABASE_ANON_KEY="$(printf '%s' "$status" | node -p 'JSON.parse(require("fs").readFileSync(0, "utf8")).ANON_KEY')"
export LOCAL_SUPABASE_SERVICE_KEY="$(printf '%s' "$status" | node -p 'JSON.parse(require("fs").readFileSync(0, "utf8")).SERVICE_ROLE_KEY')"
deno test --allow-env=LOCAL_SUPABASE_URL,LOCAL_SUPABASE_ANON_KEY,LOCAL_SUPABASE_SERVICE_KEY \
  --allow-net=127.0.0.1:54321 "$root/supabase/tests/local_gateway_test.ts"
