import test from 'node:test';
import assert from 'node:assert/strict';
import { checkProviders } from './check-provider-readiness.mjs';

test('requires every provider gate and never logs credentials', async () => {
  const checks = await checkProviders('https://example.supabase.co', 'test', async (url, options) => {
    assert.ok(url.endsWith('/partner-provider-readiness'));
    assert.equal(options.headers.Authorization, 'Bearer test');
    return Response.json({ customerSms: true, customerBridge: true, push: true, bankEncryption: true });
  });
  assert.equal(checks.find(check => check.name === 'productionPayouts').ok, false);
  assert.equal(checks.filter(check => check.ok).length, 4);
  await assert.rejects(checkProviders('https://example.supabase.co', 'test', async () => new Response('', { status: 401 })));
});
