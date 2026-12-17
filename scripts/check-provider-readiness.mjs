import { pathToFileURL } from 'node:url';
import { validateOperatorConfig } from './check-database-readiness.mjs';

export async function checkProviders(url, key, fetcher = fetch) {
  const response = await fetcher(`${url}/functions/v1/partner-provider-readiness`, {
    method: 'POST', headers: { apikey: key, ...(key.startsWith('sb_secret_') ? {} : { Authorization: `Bearer ${key}` }) },
    redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (!response.ok) throw new Error(`Provider readiness unavailable (${response.status})`);
  const data = await response.json();
  return ['customerSms', 'customerBridge', 'push', 'bankEncryption', 'productionPayouts']
    .map(name => ({ name, ok: data?.[name] === true }));
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
    const url = validateOperatorConfig(process.env.SUPABASE_URL, key);
    const checks = await checkProviders(url, key);
    for (const check of checks) console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name}`);
    if (checks.some(check => !check.ok)) process.exitCode = 1;
  } catch (error) {
    console.error(error instanceof TypeError ? 'Provider readiness endpoint unreachable' : error.message);
    process.exitCode = 1;
  }
}
