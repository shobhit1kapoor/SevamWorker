import { readFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';

export function validateTarget(ref, confirmation) {
  if (!/^[a-z0-9]{20}$/.test(ref ?? '') || ref === 'jvuhiqltwufzsjxhadga' || confirmation !== ref) {
    throw new Error('Confirm the exact separate staging project reference.');
  }
}

export function buildBootstrapSql(schema) {
  if (!schema.includes('CREATE TABLE "users"') || !schema.includes('CREATE TABLE "jobs"')) {
    throw new Error('Expected the generated customer schema.');
  }
  return `begin;
select pg_advisory_xact_lock(74539021);
do $$ begin
  if exists (select 1 from pg_class c join pg_namespace n on n.oid = c.relnamespace
             where n.nspname = 'public' and c.relkind in ('r', 'p')) then
    raise exception 'Bootstrap requires an empty public schema';
  end if;
end $$;
${schema}
do $$ declare t record; begin
  for t in select tablename from pg_tables where schemaname = 'public' loop
    execute format('alter table public.%I enable row level security', t.tablename);
    execute format('revoke all on table public.%I from anon, authenticated', t.tablename);
  end loop;
end $$;
commit;`;
}

export async function bootstrap(env = process.env, request = fetch) {
  const ref = env.STAGING_PROJECT_REF;
  validateTarget(ref, env.CONFIRM_STAGING_REF);
  if (!env.SUPABASE_ACCESS_TOKEN || !env.CUSTOMER_SCHEMA_PATH) {
    throw new Error('Staging access token and generated schema path are required.');
  }
  const query = buildBootstrapSql(await readFile(env.CUSTOMER_SCHEMA_PATH, 'utf8'));
  const response = await request(`https://api.supabase.com/v1/projects/${ref}/database/query`, {
    method: 'POST',
    headers: { authorization: `Bearer ${env.SUPABASE_ACCESS_TOKEN}`, 'content-type': 'application/json' },
    body: JSON.stringify({ query }),
  });
  if (!response.ok) throw new Error(`Staging bootstrap failed (HTTP ${response.status}); inspect staging before retrying.`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  await bootstrap();
  console.log('Staging customer schema initialized.');
}
