import test from 'node:test';
import assert from 'node:assert/strict';
import { testStaging, testStagingLifecycle } from './test-hosted-staging.mjs';

test('lifecycle test requires exact staging confirmation and submits rollback-only fixture', async () => {
  let calls = 0;
  const fetcher = async (url, options) => {
    calls++;
    assert.match(url, /\/kzpawzcqtxynalhsncvw\/database\/query$/);
    assert.match(JSON.parse(options.body).query, /rollback synthetic fixture/);
    return new Response('[]');
  };
  const env = { STAGING_PROJECT_REF: 'kzpawzcqtxynalhsncvw', CONFIRM_STAGING_REF: 'wrong', SUPABASE_ACCESS_TOKEN: 'test' };
  await assert.rejects(testStagingLifecycle(env, fetcher));
  assert.equal(calls, 0);
  await testStagingLifecycle({ ...env, CONFIRM_STAGING_REF: env.STAGING_PROJECT_REF }, fetcher);
  assert.equal(calls, 1);
});

test('synthetic smoke refuses any unconfirmed or production target', async () => {
  let calls = 0;
  for (const ref of ['jvuhiqltwufzsjxhadga', 'kzpawzcqtxynalhsncvw']) {
    await assert.rejects(testStaging({ STAGING_PROJECT_REF: ref, CONFIRM_STAGING_REF: 'wrong',
      SUPABASE_SERVICE_ROLE_KEY: 'test', SUPABASE_ANON_KEY: 'test', SUPABASE_ACCESS_TOKEN: 'test' },
    () => { calls++; }));
  }
  assert.equal(calls, 0);
});

test('synthetic identity is cleaned up when login fails', async () => {
  const id = '12345678-1234-1234-1234-123456789abc';
  const calls = [];
  const response = (status, data) => new Response(JSON.stringify(data), { status });
  await assert.rejects(testStaging({ STAGING_PROJECT_REF: 'kzpawzcqtxynalhsncvw',
    CONFIRM_STAGING_REF: 'kzpawzcqtxynalhsncvw', SUPABASE_SERVICE_ROLE_KEY: 'test',
    SUPABASE_ANON_KEY: 'test', SUPABASE_ACCESS_TOKEN: 'test' }, async (url, options) => {
    calls.push({ url, options });
    if (url.endsWith('/admin/users')) return response(200, { id });
    if (url.includes('/token?')) return response(400, {});
    if (url.includes('/rest/v1/worker_profiles')) return response(200, []);
    return response(200, {});
  }));
  assert.ok(calls.some(c => c.url.endsWith(`/admin/users/${id}`) && c.options.method === 'DELETE'));
  assert.ok(calls.some(c => c.url.includes('/database/query') && JSON.parse(c.options.body).query.includes(id)));
  const cleanup = calls.find(c => c.url.includes('/database/query'));
  assert.match(JSON.parse(cleanup.options.body).query, /delete from public\.partner_payout_verifications/);
  assert.match(JSON.parse(cleanup.options.body).query, /delete from public\.partner_bank_access_audit/);
});
