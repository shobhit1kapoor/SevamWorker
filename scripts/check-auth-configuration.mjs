import { pathToFileURL } from 'node:url';
import { validateConfig } from './check-hosted-backend.mjs';

export function authConfigurationChecks(config) {
  const present = value => typeof value === 'string' && value.trim().length > 0;
  return [
    { name: 'phoneLogin', ok: config?.external_phone_enabled === true },
    { name: 'noAutoConfirm', ok: config?.sms_autoconfirm === false },
    { name: 'noTestOtp', ok: config?.sms_test_otp == null || config.sms_test_otp === '' },
    { name: 'sixDigitOtp', ok: Number(config?.sms_otp_length) === 6 },
    { name: 'twilioProvider', ok: config?.sms_provider === 'twilio' },
    { name: 'noCustomSmsHook', ok: config?.hook_send_sms_enabled === false },
    { name: 'twilioCredentials', ok: ['sms_twilio_account_sid', 'sms_twilio_auth_token',
      'sms_twilio_message_service_sid'].every(name => present(config?.[name])) },
  ];
}

export async function checkAuthConfiguration(url, anonKey, token, fetcher = fetch) {
  const origin = validateConfig(url, anonKey);
  if (!token?.startsWith('sbp_')) throw new Error('Supabase management access token required');
  const ref = new URL(origin).hostname.split('.')[0];
  const response = await fetcher(`https://api.supabase.com/v1/projects/${ref}/config/auth`, {
    headers: { Authorization: `Bearer ${token}` }, redirect: 'error', signal: AbortSignal.timeout(15000),
  });
  if (!response.ok) throw new Error(`Auth configuration unavailable (${response.status})`);
  return authConfigurationChecks(await response.json());
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const checks = await checkAuthConfiguration(process.env.SUPABASE_URL, process.env.SUPABASE_ANON_KEY,
      process.env.SUPABASE_ACCESS_TOKEN);
    for (const check of checks) console.log(`${check.ok ? 'PASS' : 'FAIL'} ${check.name}`);
    if (checks.some(check => !check.ok)) process.exitCode = 1;
  } catch {
    console.error('FAIL Supabase Auth configuration could not be verified');
    process.exitCode = 1;
  }
}
