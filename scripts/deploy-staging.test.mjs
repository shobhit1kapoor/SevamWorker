import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, delimiter } from 'node:path';
import { spawnSync } from 'node:child_process';

// Run only on Unix CI: the deployment script is a Bash entry point.
test('staging deployment refuses unsafe targets and previews before applying', { skip: process.platform === 'win32' }, () => {
  const dir = mkdtempSync(join(tmpdir(), 'sevam-deploy-'));
  const log = join(dir, 'calls');
  try {
    writeFileSync(join(dir, 'supabase'), '#!/bin/sh\nprintf "%s\\n" "$*" >> "$CALL_LOG"\n', { mode: 0o755 });
    const ref = 'abcdefghijklmnopqrst';
    const env = { ...process.env, PATH: `${dir}${delimiter}${process.env.PATH}`, CALL_LOG: log,
      STAGING_PROJECT_REF: ref, SUPABASE_ACCESS_TOKEN: 'test', SUPABASE_DB_PASSWORD: 'test' };
    const run = (mode, overrides = {}) => spawnSync('bash', ['scripts/deploy-staging.sh', mode], {
      env: { ...env, ...overrides }, encoding: 'utf8',
    });
    assert.notEqual(run('apply').status, 0);
    assert.notEqual(run('preview', { STAGING_PROJECT_REF: 'jvuhiqltwufzsjxhadga' }).status, 0);
    assert.equal(run('preview').status, 0);
    assert.match(readFileSync(log, 'utf8'), /^db push .*--dry-run\n$/);
    assert.equal(run('apply', { CONFIRM_STAGING_REF: ref }).status, 0);
    const calls = readFileSync(log, 'utf8').trim().split('\n');
    assert.match(calls[1], /--dry-run/);
    assert.match(calls[2], /db push .*--yes/);
    assert.ok(calls.some(c => /partner-profile .*--remote=/.test(c) && !c.includes('--no-verify-jwt')));
    assert.ok(calls.some(c => /partner-cashfree-webhook .*--no-verify-jwt/.test(c)));
  } finally { rmSync(dir, { recursive: true, force: true }); }
});
