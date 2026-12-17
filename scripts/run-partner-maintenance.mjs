import { pathToFileURL } from 'node:url';

export function maintenanceConfig(env) {
  const ref = env.PARTNER_PROJECT_REF;
  if (!/^[a-z0-9]{20}$/.test(ref ?? '') || env.CONFIRM_PARTNER_PROJECT_REF !== ref) {
    throw new Error('Exact project confirmation required');
  }
  const tasks = [
    ['partner-push-drain', 'x-sevam-webhook-secret', env.PARTNER_PUSH_WEBHOOK_SECRET],
    ['partner-kyc-cleanup', 'apikey', env.SUPABASE_SERVICE_ROLE_KEY],
  ];
  if (env.PARTNER_RECONCILE_ENABLED === 'true') {
    tasks.push(['partner-cashfree-reconcile', 'x-reconcile-secret', env.CASHFREE_RECONCILE_SECRET]);
  }
  if (tasks.some(([, , secret]) => !secret)) throw new Error('Maintenance credentials missing');
  // Legacy service-role JWTs carry the project reference; reject mismatched targets.
  const key = env.SUPABASE_SERVICE_ROLE_KEY;
  if (!key.startsWith('sb_secret_')) {
    let claims;
    try { claims = JSON.parse(Buffer.from(key.split('.')[1], 'base64url').toString()); } catch { /* rejected below */ }
    if (claims?.role !== 'service_role' || claims.ref !== ref) throw new Error('Service credential does not match target');
  }
  return { ref, tasks };
}

export async function runMaintenance(env, fetcher = fetch) {
  const { ref, tasks } = maintenanceConfig(env);
  const results = [];
  for (const [name, header, secret] of tasks) {
    try {
      let ok = false, status = 'unreachable';
      // Drain a bounded number of push batches without letting one run monopolize the scheduler.
      for (let batch = 0; batch < (name === 'partner-push-drain' ? 20 : 1); batch++) {
        const response = await fetcher(`https://${ref}.supabase.co/functions/v1/${name}`, {
          method: 'POST', headers: { [header]: secret,
            ...(name === 'partner-kyc-cleanup' && !secret.startsWith('sb_secret_') ? { Authorization: `Bearer ${secret}` } : {}) },
          redirect: 'error', signal: AbortSignal.timeout(90000),
        });
        const data = response.ok ? await response.json() : null;
        status = response.status;
        const valid = name === 'partner-push-drain' ? Number.isInteger(data?.completed) && Number.isInteger(data?.failed) :
          name === 'partner-kyc-cleanup' ? Number.isInteger(data?.removed) :
          Number.isInteger(data?.reconciled) && Number.isInteger(data?.failed);
        ok = response.ok && valid && !(Number(data.failed) > 0);
        if (!ok || name !== 'partner-push-drain' || !Number(data.completed)) break;
        // Surface a potentially growing backlog instead of silently declaring it drained.
        if (batch === 19) { ok = false; status = 'batch limit reached'; }
      }
      results.push({ name, ok, status });
    } catch { results.push({ name, ok: false, status: 'unreachable' }); }
  }
  try {
    const key = env.SUPABASE_SERVICE_ROLE_KEY;
    const response = await fetcher(`https://${ref}.supabase.co/rest/v1/rpc/partner_operations_health`, {
      method: 'POST', headers: { apikey: key, ...(key.startsWith('sb_secret_') ? {} : { Authorization: `Bearer ${key}` }),
        'Content-Type': 'application/json' }, body: '{}', redirect: 'error', signal: AbortSignal.timeout(15000),
    });
    const data = response.ok ? await response.json() : null;
    const counts = ['deadPushes', 'overduePushes', 'overdueKyc', 'payoutExceptions'];
    const valid = counts.every(name => Number.isSafeInteger(data?.[name]) && data[name] >= 0);
    results.push({ name: 'operations-health', ok: response.ok && valid && counts.every(name => data[name] === 0),
      status: response.status, ...(valid ? { counts: Object.fromEntries(counts.map(name => [name, data[name]])) } : {}) });
  } catch { results.push({ name: 'operations-health', ok: false, status: 'unreachable' }); }
  return results;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const results = await runMaintenance(process.env);
    for (const result of results) console.log(`${result.ok ? 'PASS' : 'FAIL'} ${result.name} (${result.status})${result.counts ? ` ${JSON.stringify(result.counts)}` : ''}`);
    if (results.some(result => !result.ok)) process.exitCode = 1;
  } catch (error) { console.error(error.message); process.exitCode = 1; }
}
