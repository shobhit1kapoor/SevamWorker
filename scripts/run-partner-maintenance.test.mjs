import test from 'node:test';
import assert from 'node:assert/strict';
import { maintenanceConfig, runMaintenance } from './run-partner-maintenance.mjs';

const env = { PARTNER_PROJECT_REF: 'abcdefghijklmnopqrst', CONFIRM_PARTNER_PROJECT_REF: 'abcdefghijklmnopqrst',
  PARTNER_PUSH_WEBHOOK_SECRET: 'push', SUPABASE_SERVICE_ROLE_KEY: `header.${Buffer.from(JSON.stringify({ role: 'service_role', ref: 'abcdefghijklmnopqrst' })).toString('base64url')}.signature` };

test('requires exact target and all enabled task credentials', () => {
  assert.throws(() => maintenanceConfig({ ...env, CONFIRM_PARTNER_PROJECT_REF: 'wrong' }));
  assert.throws(() => maintenanceConfig({ ...env, PARTNER_RECONCILE_ENABLED: 'true' }));
  assert.equal(maintenanceConfig(env).tasks.length, 2);
});

test('reports provider failures without exposing credentials', async () => {
  const calls = [];
  const results = await runMaintenance({ ...env, PARTNER_RECONCILE_ENABLED: 'true', CASHFREE_RECONCILE_SECRET: 'cron' },
    async (url, options) => { calls.push({ url, options }); return Response.json({ failed: 1 }); });
  assert.equal(calls.length, 4);
  assert.equal(calls[1].options.headers.Authorization, `Bearer ${env.SUPABASE_SERVICE_ROLE_KEY}`);
  assert.equal(calls[1].options.headers.apikey, env.SUPABASE_SERVICE_ROLE_KEY);
  assert.ok(results.every(result => !result.ok));
  assert.ok(!JSON.stringify(results).includes('server'));
});

test('drains multiple batches and rejects malformed responses', async () => {
  let calls = 0;
  const results = await runMaintenance(env, async url => {
    calls++;
    if (url.endsWith('partner-push-drain')) return Response.json({ completed: calls === 1 ? 5 : 0, failed: 0 });
    return Response.json({ unexpected: true });
  });
  assert.equal(calls, 4);
  assert.equal(results[0].ok, true);
  assert.equal(results[1].ok, false);
});

test('fails health checks on backlog without exposing identifiers', async () => {
  const results = await runMaintenance(env, async url => url.includes('/rpc/')
    ? Response.json({ deadPushes: 1, overduePushes: 0, overdueKyc: 0, payoutExceptions: 0, privateId: 'secret' })
    : url.endsWith('partner-push-drain') ? Response.json({ completed: 0, failed: 0 }) : Response.json({ removed: 0 }));
  assert.equal(results.at(-1).ok, false);
  assert.ok(!JSON.stringify(results).includes('privateId'));
});
