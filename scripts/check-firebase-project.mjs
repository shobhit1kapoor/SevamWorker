import { readFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';
import { validateOperatorConfig } from './check-database-readiness.mjs';

export function matchesFirebaseProject(config, serverProject) {
  const clients = Array.isArray(config?.client) ? config.client : [];
  const matching = clients.filter(client => client?.client_info?.android_client_info?.package_name === 'com.sevam.partner');
  return typeof serverProject === 'string' && serverProject.length > 0 &&
    config?.project_info?.project_id === serverProject && matching.length === 1 &&
    typeof matching[0]?.client_info?.mobilesdk_app_id === 'string' &&
    Boolean(matching[0].client_info.mobilesdk_app_id);
}

export async function checkFirebaseProject(url, key, config, fetcher = fetch) {
  const response = await fetcher(`${url}/functions/v1/partner-provider-readiness`, {
    method: 'POST', headers: { apikey: key, ...(key.startsWith('sb_secret_') ? {} : { Authorization: `Bearer ${key}` }) },
    redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (!response.ok) throw new Error(`Provider readiness unavailable (${response.status})`);
  return matchesFirebaseProject(config, (await response.json()).fcmProjectId);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const key = process.env.SUPABASE_SERVICE_ROLE_KEY;
    const url = validateOperatorConfig(process.env.SUPABASE_URL, key);
    const config = JSON.parse(await readFile('app/google-services.json', 'utf8'));
    if (!await checkFirebaseProject(url, key, config)) throw new Error('Firebase project or Android package mismatch');
    console.log('PASS Firebase Android/server project match');
  } catch {
    console.error('FAIL Firebase Android/server configuration could not be verified');
    process.exitCode = 1;
  }
}
