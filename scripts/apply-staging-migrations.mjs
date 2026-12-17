import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { validateTarget } from './bootstrap-staging.mjs';

export async function applyStaging(env = process.env, request = fetch) {
  const ref = env.STAGING_PROJECT_REF;
  validateTarget(ref, env.CONFIRM_STAGING_REF);
  if (!env.SUPABASE_ACCESS_TOKEN) throw new Error('Staging access token required.');
  const query = async (sql, readOnly = false) => {
    const response = await request(`https://api.supabase.com/v1/projects/${ref}/database/query${readOnly ? '/read-only' : ''}`, {
      method: 'POST',
      headers: { authorization: `Bearer ${env.SUPABASE_ACCESS_TOKEN}`, 'content-type': 'application/json' },
      body: JSON.stringify({ query: sql }),
    });
    if (!response.ok) throw new Error(`Staging SQL failed (HTTP ${response.status}): ${(await response.text()).slice(0, 500)}`);
    return response.json();
  };
  const tables = await query("select table_name from information_schema.tables where table_schema = 'public' and table_name in ('users','jobs','worker_profiles','booking_assignments','services','service_categories')", true);
  if (tables.length !== 6) throw new Error('Shared schema prerequisites missing.');
  await query('create schema if not exists supabase_migrations; create table if not exists supabase_migrations.schema_migrations (version text primary key, statements text[], name text);');
  const history = await query('select version from supabase_migrations.schema_migrations', true);
  const applied = new Set(history.map(row => row.version));
  const dir = env.MIGRATIONS_DIR || 'supabase/migrations';
  const files = (await readdir(dir)).filter(name => /^\d+_[a-z0-9_]+\.sql$/.test(name)).sort();
  const versions = new Set(files.map(name => name.split('_')[0]));
  if ([...applied].some(version => !versions.has(version))) throw new Error('Unexpected remote migration history.');
  for (const file of files) {
    const version = file.split('_')[0];
    if (applied.has(version)) continue;
    const name = file.slice(version.length + 1, -4);
    const sql = await readFile(join(dir, file), 'utf8');
    await query(`begin;\nselect pg_advisory_xact_lock(74539022);\n${sql}\ninsert into supabase_migrations.schema_migrations(version,name) values ('${version}','${name}');\ncommit;`);
    console.log(`Applied ${file}`);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) await applyStaging();
