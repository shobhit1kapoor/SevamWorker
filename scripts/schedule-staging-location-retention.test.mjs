import test from 'node:test';
import assert from 'node:assert/strict';
import { scheduleStagingRetention } from './schedule-staging-location-retention.mjs';

test('requires exact staging target before scheduling', async () => {
  let calls = 0;
  const fetcher = async (_url, options) => {
    calls++;
    const { query } = JSON.parse(options.body);
    assert.match(query, /cron\.schedule\('partner-location-retention'/);
    assert.match(query, /partner_expire_job_locations/);
    return new Response('[]');
  };
  await assert.rejects(scheduleStagingRetention({ STAGING_PROJECT_REF: 'jvuhiqltwufzsjxhadga',
    CONFIRM_STAGING_REF: 'jvuhiqltwufzsjxhadga', SUPABASE_ACCESS_TOKEN: 'test' }, fetcher));
  assert.equal(calls, 0);
  await scheduleStagingRetention({ STAGING_PROJECT_REF: 'kzpawzcqtxynalhsncvw',
    CONFIRM_STAGING_REF: 'kzpawzcqtxynalhsncvw', SUPABASE_ACCESS_TOKEN: 'test' }, fetcher);
  assert.equal(calls, 1);
});
