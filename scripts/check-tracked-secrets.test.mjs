import test from 'node:test';
import assert from 'node:assert/strict';
import { findSecrets, forbiddenPath } from './check-tracked-secrets.mjs';

test('detects server credentials without rejecting public configuration', () => {
  const jwt = `eyJhbGciOiJIUzI1NiJ9.${Buffer.from('{"role":"service_role"}').toString('base64url')}.signature`;
  const anon = `eyJhbGciOiJIUzI1NiJ9.${Buffer.from('{"role":"anon"}').toString('base64url')}.signature`;
  assert.deepEqual(findSecrets(jwt), ['Supabase service-role JWT']);
  assert.deepEqual(findSecrets(anon), []);
  assert.deepEqual(findSecrets('sbp_' + 'a'.repeat(32)), ['Supabase management token']);
  assert.deepEqual(findSecrets('sb_secret_' + 'a'.repeat(24)), ['Supabase secret key']);
  assert.deepEqual(findSecrets('-----BEGIN PRIVATE KEY-----\nabc'), ['private key']);
});

test('rejects local secret artifacts but permits examples', () => {
  for (const path of ['local.properties', '.env.supabase.local', 'app/google-services.json', 'upload.jks']) {
    assert.equal(forbiddenPath(path), true);
  }
  assert.equal(forbiddenPath('.env.supabase.example'), false);
});
