import { pathToFileURL } from 'node:url';

const required = ['requiredObjectsPresent', 'earningsPolicyConfigured', 'privateKycBucket',
  'superAdminConfigured', 'assignmentApprovalGuard', 'multiCategoryCoverage', 'unicodeLocationGuard', 'jobMetadataContract', 'accountSuspensionGuard', 'customerJobTypes', 'suspendedJobGuard', 'serviceRatesConfigured'];

export function validateOperatorConfig(rawUrl, key) {
  let url;
  try { url = new URL(rawUrl); } catch { throw new Error('Invalid SUPABASE_URL'); }
  if (url.protocol !== 'https:' || !/^[a-z0-9]+\.supabase\.co$/.test(url.hostname) ||
      url.username || url.password || url.pathname !== '/' || url.search || url.hash) {
    throw new Error('Use an HTTPS Supabase project URL');
  }
  let privileged = /^sb_secret_[A-Za-z0-9_-]{16,}$/.test(key ?? '');
  if (!privileged) {
    try {
      const parts = key.split('.');
      const claims = parts.length === 3 ? JSON.parse(Buffer.from(parts[1], 'base64url').toString()) : {};
      privileged = claims.role === 'service_role' && claims.ref === url.hostname.split('.')[0];
    } catch { privileged = false; }
  }
  if (!privileged) throw new Error('A matching server-only service key is required');
  return url.origin;
}

export async function checkDatabase(url, key, fetcher = fetch) {
  const response = await fetcher(`${url}/rest/v1/rpc/partner_readiness_report`, {
    method: 'POST', headers: { apikey: key, ...(key.startsWith('sb_secret_') ? {} : { Authorization: `Bearer ${key}` }),
      'Content-Type': 'application/json' },
    body: '{}', redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (!response.ok) throw new Error(`Readiness RPC unavailable (${response.status})`);
  const report = await response.json();
  return [{ name: 'schemaVersion', ok: report?.schemaVersion === '202612160059' },
    ...required.map(name => ({ name, ok: report?.[name] === true }))];
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
    const url = validateOperatorConfig(process.env.SUPABASE_URL, key);
    const checks = await checkDatabase(url, key);
    for (const check of checks) console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name}`);
    if (checks.some(check => !check.ok)) process.exitCode = 1;
  } catch (error) {
    // Network errors can contain request details; never print them.
    console.error(error instanceof TypeError ? 'Readiness endpoint unreachable' : error.message);
    process.exitCode = 1;
  }
}
