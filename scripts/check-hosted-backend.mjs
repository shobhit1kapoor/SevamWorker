import { pathToFileURL } from 'node:url';

export function validateConfig(rawUrl, key) {
  let url;
  try { url = new URL(rawUrl); } catch { throw new Error('SUPABASE_URL must be a valid URL'); }
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash || url.pathname !== '/' ||
      !/^[a-z0-9]+\.supabase\.co$/.test(url.hostname)) {
    throw new Error('SUPABASE_URL must be an HTTPS Supabase project URL');
  }
  let publicKey = /^sb_publishable_[A-Za-z0-9_-]+$/.test(key ?? '');
  if (!publicKey) {
    try {
      const parts = key.split('.');
      const claims = parts.length === 3 ? JSON.parse(Buffer.from(parts[1], 'base64url').toString()) : {};
      publicKey = claims.role === 'anon' && claims.ref === url.hostname.split('.')[0];
    } catch { publicKey = false; }
  }
  if (!publicKey) throw new Error('Use a matching project anon or publishable key, never a service-role key');
  return url.origin;
}

export async function checkBackend(url, key, fetcher = fetch) {
  const checks = [];
  async function check(name, path, verify, method = 'GET') {
    try {
      const response = await fetcher(`${url}${path}`, {
        method, headers: { apikey: key, ...(method === 'POST' ? { 'Content-Type': 'application/json' } : {}) },
        ...(method === 'POST' ? { body: '{}' } : {}), redirect: 'error', signal: AbortSignal.timeout(15000),
      });
      checks.push({ name, ok: await verify(response), status: response.status });
    } catch { checks.push({ name, ok: false, status: 'unreachable' }); }
  }
  await check('Auth phone provider enabled', '/auth/v1/settings', async r => {
    if (!r.ok) return false;
    const settings = await r.json();
    return settings.external?.phone === true;
  });
  await Promise.all(['partner-profile', 'partner-jobs', 'partner-job-action', 'partner-earnings',
    'partner-support', 'partner-support-admin', 'partner-admin-review', 'partner-kyc-upload',
    'partner-inbox', 'partner-device-token', 'partner-job-location', 'customer-job-otp'].map(async name => {
    // POST-only endpoints receive an empty, non-actionable body.
    const method = ['partner-job-action', 'partner-kyc-upload', 'partner-device-token', 'partner-job-location', 'customer-job-otp'].includes(name) ? 'POST' : 'GET';
    await check(`${name} rejects anonymous access`, `/functions/v1/${name}`,
      r => r.status === 401 || r.status === 403, method);
  }));
  // An unsigned webhook must be rejected before any transfer is processed.
  // A 503 indicates the webhook is not configured, which is also a failed gate.
  await check('Cashfree webhook rejects unsigned events', '/functions/v1/partner-cashfree-webhook',
    r => r.status === 401 || r.status === 403, 'POST');
  // These endpoints use server-only credentials instead of user JWTs.
  await Promise.all(['partner-push', 'partner-push-drain', 'partner-kyc-cleanup',
    'partner-cashfree-reconcile', 'partner-provider-readiness'].map(async name => {
    await check(`${name} rejects unauthenticated calls`, `/functions/v1/${name}`,
      r => r.status === 401 || r.status === 403, 'POST');
  }));
  return checks;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const key = process.env.SUPABASE_ANON_KEY;
    const url = validateConfig(process.env.SUPABASE_URL, key);
    const checks = await checkBackend(url, key);
    for (const check of checks) console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name} (${check.status})`);
    if (checks.some(check => !check.ok)) process.exitCode = 1;
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
