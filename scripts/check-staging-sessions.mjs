import { pathToFileURL } from 'node:url';
import { validateConfig } from './check-hosted-backend.mjs';

export function validateStaging(url, key, tokens, ticketId) {
  const origin = validateConfig(url, key);
  if (new URL(origin).hostname === 'jvuhiqltwufzsjxhadga.supabase.co') throw new Error('Original project is prohibited');
  if (tokens.length !== 2 || tokens.some(t => !t || t.split('.').length !== 3) || tokens[0] === tokens[1]) {
    throw new Error('Two distinct staging user access tokens are required');
  }
  if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(ticketId ?? '')) {
    throw new Error('A staging ticket UUID owned by the second user is required');
  }
  return origin;
}

export async function checkSessions(origin, key, tokens, ticketId, fetcher = fetch) {
  const checks = [];
  async function request(path, token) {
    const response = await fetcher(`${origin}${path}`, {
      headers: { apikey: key, Authorization: `Bearer ${token}` },
      redirect: 'error', signal: AbortSignal.timeout(15000),
    });
    let data = null;
    if (response.ok) data = await response.json();
    return { status: response.status, ok: response.ok, data };
  }
  try {
    const identities = await Promise.all(tokens.map(t => request('/auth/v1/user', t)));
    const valid = identities.every(r => r.ok && r.data?.id && r.data?.phone_confirmed_at) &&
      identities[0].data.id !== identities[1].data.id;
    checks.push({ name: 'Distinct verified phone identities', ok: Boolean(valid) });
    if (!valid) return checks;
    const profiles = await Promise.all(tokens.map(t => request('/functions/v1/partner-profile', t)));
    const distinct = profiles.every(r => r.ok && r.data?.partner?.id && r.data?.user?.id) &&
      profiles[0].data.partner.id !== profiles[1].data.partner.id;
    checks.push({ name: 'Distinct partner profiles', ok: Boolean(distinct) });
    if (!distinct) return checks;
    for (const [index, token] of tokens.entries()) {
      for (const [endpoint, shape] of [['partner-jobs', d => Array.isArray(d?.active) && Array.isArray(d?.requests) && Array.isArray(d?.completed)],
        ['partner-earnings', d => !!d?.summary && Array.isArray(d?.jobs)],
        ['partner-inbox', d => Array.isArray(d?.notifications)], ['partner-support', d => Array.isArray(d?.tickets)]]) {
        const result = await request(`/functions/v1/${endpoint}`, token);
        checks.push({ name: `${endpoint} account ${index + 1}`, ok: result.ok && shape(result.data) });
      }
    }
    const owner = await request(`/functions/v1/partner-support?ticketId=${ticketId}`, tokens[1]);
    const other = await request(`/functions/v1/partner-support?ticketId=${ticketId}`, tokens[0]);
    checks.push({ name: 'Support ticket ownership isolation', ok: owner.ok && owner.data?.ticket?.id === ticketId && other.status === 404 });
    const direct = await request(`/rest/v1/worker_profiles?id=eq.${encodeURIComponent(profiles[1].data.partner.id)}&select=id`, tokens[0]);
    checks.push({ name: 'Direct cross-worker read denied', ok: direct.status === 403 || direct.ok && Array.isArray(direct.data) && direct.data.length === 0 });
  } catch { checks.push({ name: 'Staging request failed', ok: false }); }
  return checks;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const tokens = [process.env.STAGING_USER_A_TOKEN, process.env.STAGING_USER_B_TOKEN];
    const ticket = process.env.STAGING_USER_B_TICKET_ID;
    const origin = validateStaging(process.env.SUPABASE_URL, process.env.SUPABASE_ANON_KEY, tokens, ticket);
    const checks = await checkSessions(origin, process.env.SUPABASE_ANON_KEY, tokens, ticket);
    for (const c of checks) console.log(`${c.ok ? 'PASS' : 'FAIL'} ${c.name}`);
    if (checks.some(c => !c.ok)) process.exitCode = 1;
  } catch (e) { console.error(e.message); process.exitCode = 1; }
}
