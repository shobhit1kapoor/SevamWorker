import test from 'node:test';
import assert from 'node:assert/strict';
import { checkDatabase, validateOperatorConfig } from './check-database-readiness.mjs';

test('requires a server credential and HTTPS project URL', () => {
  const jwt = `header.${Buffer.from('{"role":"service_role","ref":"abc"}').toString('base64url')}.signature`;
  assert.equal(validateOperatorConfig('https://abc.supabase.co', jwt), 'https://abc.supabase.co');
  assert.throws(() => validateOperatorConfig('https://other.supabase.co', jwt));
  assert.throws(() => validateOperatorConfig('http://abc.supabase.co', jwt));
  assert.throws(() => validateOperatorConfig('https://abc.supabase.co', 'anon'));
});

test('fails closed on missing checks and stale schema versions', async () => {
  const checks = await checkDatabase('https://abc.supabase.co', 'secret', async (url, options) => {
    assert.ok(url.endsWith('/rpc/partner_readiness_report'));
    assert.equal(options.method, 'POST');
    return Response.json({ schemaVersion: 'old', requiredObjectsPresent: true });
  });
  assert.equal(checks.find(c => c.name === 'requiredObjectsPresent').ok, true);
  assert.equal(checks.find(c => c.name === 'schemaVersion').ok, false);
  assert.equal(checks.find(c => c.name === 'earningsPolicyConfigured').ok, false);
  assert.equal(checks.find(c => c.name === 'multiCategoryCoverage').ok, false);
  await assert.rejects(checkDatabase('https://abc.supabase.co', 'secret', async () => new Response('', { status: 403 })));
});

test('accepts the current schema only when every gate is present', async () => {
  const report = { schemaVersion: '202612160062', serviceRatesConfigured: true, requiredObjectsPresent: true,
    earningsPolicyConfigured: true, privateKycBucket: true, superAdminConfigured: true,
    assignmentApprovalGuard: true, multiCategoryCoverage: true, unicodeLocationGuard: true, jobMetadataContract: true, accountSuspensionGuard: true, customerJobTypes: true, suspendedJobGuard: true };
  const checks = await checkDatabase('https://abc.supabase.co', 'secret', async () => Response.json(report));
  assert.ok(checks.every(check => check.ok));
  delete report.multiCategoryCoverage;
  const incomplete = await checkDatabase('https://abc.supabase.co', 'secret', async () => Response.json(report));
  assert.equal(incomplete.find(check => check.name === 'multiCategoryCoverage').ok, false);
});
