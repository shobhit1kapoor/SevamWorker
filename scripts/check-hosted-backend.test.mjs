import test from 'node:test';
import assert from 'node:assert/strict';
import { validateConfig, checkBackend } from './check-hosted-backend.mjs';

test('rejects insecure URLs and privileged keys', () => {
  const anon = `x.${Buffer.from(JSON.stringify({ role: 'anon', ref: 'example' })).toString('base64url')}.x`;
  const service = `x.${Buffer.from(JSON.stringify({ role: 'service_role' })).toString('base64url')}.x`;
  assert.equal(validateConfig('https://example.supabase.co', anon), 'https://example.supabase.co');
  assert.throws(() => validateConfig('http://example.supabase.co', anon));
  assert.throws(() => validateConfig('https://example.supabase.co', service));
  assert.throws(() => validateConfig('https://other.supabase.co', anon));
  assert.equal(validateConfig('https://example.supabase.co', 'sb_publishable_example'), 'https://example.supabase.co');
});

test('checks auth and uses the correct methods without a user token', async () => {
  const calls = [];
  const checks = await checkBackend('https://example.supabase.co', 'public', async (url, options) => {
    calls.push({ url, options });
    return url.endsWith('/settings') ? Response.json({ external: { phone: true } }) : new Response(null, { status: 401 });
  });
  assert.ok(checks.every(check => check.ok));
  assert.equal(calls.find(call => call.url.endsWith('/partner-job-action')).options.method, 'POST');
  for (const name of ['partner-support-admin', 'customer-job-otp', 'partner-push-drain', 'partner-kyc-cleanup', 'partner-cashfree-reconcile', 'partner-cashfree-webhook', 'partner-provider-readiness']) {
    assert.ok(calls.some(call => call.url.endsWith(`/${name}`)), `Missing preflight for ${name}`);
  }
  assert.equal(calls.find(call => call.url.endsWith('/customer-job-otp')).options.method, 'POST');
  assert.ok(calls.every(call => !('Authorization' in call.options.headers)));
});

test('fails when an endpoint is missing or permits anonymous access', async () => {
  const checks = await checkBackend('https://example.supabase.co', 'public', async url => {
    if (url.endsWith('/settings')) return Response.json({ external: { phone: true } });
    if (url.endsWith('/partner-push-drain')) return new Response(null, { status: 404 });
    if (url.endsWith('/partner-cashfree-webhook')) return new Response(null, { status: 503 });
    if (url.endsWith('/partner-support-admin')) return new Response(null, { status: 200 });
    return new Response(null, { status: 401 });
  });
  assert.equal(checks.filter(check => !check.ok).length, 3);
});
