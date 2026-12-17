import { pathToFileURL } from 'node:url';

const stagingRef = 'kzpawzcqtxynalhsncvw';

export async function scheduleStagingRetention(env = process.env, fetcher = fetch) {
  if (env.STAGING_PROJECT_REF !== stagingRef || env.CONFIRM_STAGING_REF !== stagingRef || !env.SUPABASE_ACCESS_TOKEN) {
    throw new Error('Exact staging confirmation and access token required.');
  }
  // The named cron job is idempotent and contains no credentials or coordinates.
  const query = `create extension if not exists pg_cron;
select cron.schedule('partner-location-retention', '17 * * * *', 'select public.partner_expire_job_locations()');`;
  const response = await fetcher(`https://api.supabase.com/v1/projects/${stagingRef}/database/query`, {
    method: 'POST', headers: { Authorization: `Bearer ${env.SUPABASE_ACCESS_TOKEN}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ query }), redirect: 'error', signal: AbortSignal.timeout(30000),
  });
  if (!response.ok) throw new Error(`Staging scheduler setup failed (${response.status}).`);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try { await scheduleStagingRetention(); console.log('Staging location retention scheduled hourly.'); }
  catch (error) { console.error(error.message); process.exitCode = 1; }
}
