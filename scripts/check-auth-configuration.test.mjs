import test from 'node:test';
import assert from 'node:assert/strict';
import { authConfigurationChecks, checkAuthConfiguration } from './check-auth-configuration.mjs';

const config = { external_phone_enabled: true, sms_autoconfirm: false, sms_test_otp: null,
  sms_otp_length: 6, sms_provider: 'twilio', hook_send_sms_enabled: false,
  sms_twilio_account_sid: 'sid', sms_twilio_auth_token: 'token', sms_twilio_message_service_sid: 'service' };

test('requires real OTP configuration and rejects test or bypass modes', () => {
  assert.ok(authConfigurationChecks(config).every(check => check.ok));
  for (const override of [{ sms_autoconfirm: true }, { sms_test_otp: '123456' },
    { hook_send_sms_enabled: true }, { sms_twilio_auth_token: '' }, { sms_otp_length: 8 }]) {
    assert.ok(authConfigurationChecks({ ...config, ...override }).some(check => !check.ok));
  }
  assert.ok(authConfigurationChecks({}).some(check => !check.ok));
});

test('reads only the project derived from the validated public key and fails closed', async () => {
  const checks = await checkAuthConfiguration('https://example.supabase.co', 'sb_publishable_example', 'sbp_test',
    async (url, options) => {
      assert.equal(url, 'https://api.supabase.com/v1/projects/example/config/auth');
      assert.equal(options.headers.Authorization, 'Bearer sbp_test');
      return Response.json(config);
    });
  assert.ok(checks.every(check => check.ok));
  await assert.rejects(checkAuthConfiguration('https://example.supabase.co', 'sb_publishable_example', 'sbp_test',
    async () => new Response('', { status: 403 })));
});
