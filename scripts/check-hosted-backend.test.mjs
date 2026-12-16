import test from 'node:test';
import assert from 'node:assert/strict';
import { validateConfig, checkBackend } from './check-hosted-backend.mjs';

test('rejects insecure URLs and privileged keys', () => {
  const anon = `x.${Buffer.from(JSON.stringify({ role: 'anon' })).toString('base64url')}.x`;
  const service = `x.${Buffer.from(JSON.stringify({ role: 'service_role' })).toString('base64url')}.x`;
  assert.equal(validateConfig('https://example.supabase.co', anon), 'https://example.supabase.co');
  assert.throws(() => validateConfig('http://example.supabase.co', anon));
  assert.throws(() => validateConfig('https://example.supabase.co', service));
});

test('checks auth and uses the correct methods without a user token', async () => {
  const calls = [];
  const checks = await checkBackend('https://example.supabase.co', 'public', async (url, options) => {
    calls.push({ url, options });
    return url.endsWith('/settings') ? Response.json({ external: { phone: true } }) : new Response(null, { status: 401 });
  });
  assert.ok(checks.every(check => check.ok));
  assert.equal(calls.find(call => call.url.endsWith('/partner-job-action')).options.method, 'POST');
  assert.ok(calls.every(call => !('Authorization' in call.options.headers)));
});
