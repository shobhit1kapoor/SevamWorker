import test from 'node:test';
import assert from 'node:assert/strict';
import { buildBootstrapSql, validateTarget } from './bootstrap-staging.mjs';
import { applyStaging } from './apply-staging-migrations.mjs';

test('requires an exact separate project confirmation', () => {
  assert.throws(() => validateTarget('jvuhiqltwufzsjxhadga', 'jvuhiqltwufzsjxhadga'));
  assert.throws(() => validateTarget('abcdefghijklmnopqrst', 'other'));
  assert.doesNotThrow(() => validateTarget('abcdefghijklmnopqrst', 'abcdefghijklmnopqrst'));
});

test('bootstrap rejects missing schema and protects existing tables', () => {
  assert.throws(() => buildBootstrapSql('select 1'));
  const sql = buildBootstrapSql('CREATE TABLE "users" (); CREATE TABLE "jobs" ();');
  assert.match(sql, /Bootstrap requires an empty public schema/);
  assert.match(sql, /enable row level security/);
  assert.match(sql, /revoke all on table/);
});

test('migration runner refuses production before making any request', async () => {
  let called = false;
  await assert.rejects(applyStaging({
    STAGING_PROJECT_REF: 'jvuhiqltwufzsjxhadga',
    CONFIRM_STAGING_REF: 'jvuhiqltwufzsjxhadga',
    SUPABASE_ACCESS_TOKEN: 'test',
  }, () => { called = true; }));
  assert.equal(called, false);
});
