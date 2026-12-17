import test from 'node:test';
import assert from 'node:assert/strict';
import { matchesFirebaseProject, checkFirebaseProject } from './check-firebase-project.mjs';

const config = { project_info: { project_id: 'project' }, client: [
  { client_info: { mobilesdk_app_id: 'app', android_client_info: { package_name: 'com.sevam.partner' } } },
] };

test('requires exactly one partner Android client in the server Firebase project', () => {
  assert.equal(matchesFirebaseProject(config, 'project'), true);
  assert.equal(matchesFirebaseProject(config, 'other'), false);
  assert.equal(matchesFirebaseProject(config, null), false);
  assert.equal(matchesFirebaseProject({ ...config, client: [] }, 'project'), false);
  assert.equal(matchesFirebaseProject({ ...config, client: [...config.client, ...config.client] }, 'project'), false);
});

test('fails closed when the authenticated provider endpoint is unavailable', async () => {
  assert.equal(await checkFirebaseProject('https://example.supabase.co', 'test', config,
    async () => Response.json({ fcmProjectId: 'project' })), true);
  await assert.rejects(checkFirebaseProject('https://example.supabase.co', 'test', config,
    async () => new Response('', { status: 401 })));
});
