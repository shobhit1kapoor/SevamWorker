import { createHmac, randomBytes, randomInt } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { readFile } from 'node:fs/promises';

const stagingRef = 'kzpawzcqtxynalhsncvw';

export async function testStagingLifecycle(env = process.env, fetcher = fetch) {
  if (env.STAGING_PROJECT_REF !== stagingRef || env.CONFIRM_STAGING_REF !== stagingRef ||
      !env.SUPABASE_ACCESS_TOKEN) throw new Error('Exact staging confirmation and access token required.');
  const sql = await readFile(new URL('../supabase/tests/hosted_job_lifecycle.sql', import.meta.url), 'utf8');
  const response = await fetcher(`https://api.supabase.com/v1/projects/${stagingRef}/database/query`, {
    method: 'POST', headers: { Authorization: `Bearer ${env.SUPABASE_ACCESS_TOKEN}`, 'Content-Type': 'application/json' },
    body: JSON.stringify({ query: sql }), redirect: 'error', signal: AbortSignal.timeout(30000),
  });
  if (!response.ok) throw new Error(`Staging lifecycle test failed (${response.status}); inspect staging SQL logs.`);
}

export async function testStaging(env = process.env, fetcher = fetch) {
  if (env.STAGING_PROJECT_REF !== stagingRef || env.CONFIRM_STAGING_REF !== stagingRef ||
      !env.SUPABASE_SERVICE_ROLE_KEY || !env.SUPABASE_ANON_KEY || !env.SUPABASE_ACCESS_TOKEN) {
    throw new Error('Exact staging confirmation and staging credentials are required.');
  }
  const base = `https://${stagingRef}.supabase.co`;
  const service = env.SUPABASE_SERVICE_ROLE_KEY;
  const anon = env.SUPABASE_ANON_KEY;
  const ids = [];
  const checks = [];
  const request = async (path, { method = 'GET', body, raw, headers = {}, token = service, key = service } = {}) => {
    const response = await fetcher(`${base}${path}`, {
      method, headers: { apikey: key, Authorization: `Bearer ${token}`, 'Content-Type': 'application/json', ...headers },
      ...(raw ? { body: raw } : body === undefined ? {} : { body: JSON.stringify(body) }),
      redirect: 'error', signal: AbortSignal.timeout(20000),
    });
    const text = await response.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { /* Non-JSON gateway response. */ }
    return { status: response.status, ok: response.ok, data };
  };
  const assert = (condition, name) => {
    checks.push({ name, ok: Boolean(condition) });
    if (!condition) throw new Error(`Failed: ${name}`);
  };
  try {
    if (env.CUSTOMER_OTP_BRIDGE_SECRET) {
      const body = JSON.stringify({ customerId: `synthetic-${randomBytes(16).toString('hex')}`,
        jobId: 'synthetic-nonexistent', kind: 'START' });
      const timestamp = String(Math.floor(Date.now() / 1000));
      const signature = createHmac('sha256', env.CUSTOMER_OTP_BRIDGE_SECRET)
        .update(`customer-job-otp\n${timestamp}\n${body}`).digest('hex');
      const bridge = await request('/functions/v1/customer-job-otp', { method: 'POST', key: anon, token: anon,
        raw: body, headers: { 'x-sevam-timestamp': timestamp, 'x-sevam-signature': signature } });
      assert(bridge.status === 403, 'Signed bridge rejects unknown customer without SMS');
    }
    const sessions = [];
    for (let i = 0; i < 2; i++) {
      // NANP 555-0100..0199 is reserved for fictional use. No SMS is sent.
      const phone = `+120255501${String(randomInt(0, 100)).padStart(2, '0')}`;
      const password = randomBytes(32).toString('base64url');
      const created = await request('/auth/v1/admin/users', { method: 'POST',
        body: { phone, password, phone_confirm: true } });
      assert(created.ok && created.data?.id, 'Create synthetic staging identity');
      ids.push(created.data.id);
      const login = await request('/auth/v1/token?grant_type=password', { method: 'POST', key: anon, token: anon,
        body: { phone, password } });
      assert(login.ok && login.data?.access_token, 'Synthetic password session');
      sessions.push(login.data.access_token);
    }
    const profiles = [];
    for (const token of sessions) {
      const profile = await request('/functions/v1/partner-profile', { key: anon, token });
      assert(profile.ok && profile.data?.partner?.id, 'Partner bootstrap');
      profiles.push(profile.data.partner.id);
      const online = await request('/functions/v1/partner-profile', { method: 'POST', key: anon, token, body: { isOnline: true } });
      assert(online.status === 403, 'Unapproved worker cannot go online');
      for (const endpoint of ['partner-jobs', 'partner-earnings', 'partner-inbox', 'partner-support']) {
        const result = await request(`/functions/v1/${endpoint}`, { key: anon, token });
        assert(result.ok, `${endpoint} authenticated read`);
      }
    }
    assert(profiles[0] !== profiles[1], 'Distinct worker profiles');
    // A 1x1 PNG is synthetic, not a real identity document.
    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=', 'base64');
    const workerHeaders = { key: anon, token: sessions[0] };
    for (const type of ['id', 'selfie', 'address']) {
      const upload = await request('/functions/v1/partner-kyc-upload', { ...workerHeaders, method: 'POST', raw: png,
        headers: { 'Content-Type': 'image/png', 'X-File-Content-Type': 'image/png',
          'X-Kyc-Notice-Version': '2026-12-v1', 'X-Kyc-Document-Type': type, 'X-Kyc-Id-Type': 'Aadhaar' } });
      assert(upload.ok && upload.data?.uploaded, `Synthetic KYC ${type} upload`);
    }
    const upi = await request('/functions/v1/partner-profile', { ...workerHeaders, method: 'PUT',
      body: { payout: { upiId: 'synthetic@test' } } });
    assert(upi.ok && upi.data?.payout?.type === 'UPI', 'Synthetic UPI saved');
    const submitted = await request('/functions/v1/partner-profile', { ...workerHeaders, method: 'PUT', body: {
      name: 'Synthetic Staging Worker', profile: { city: 'Mumbai', area: 'Test Area', category: 'Plumber' },
      skills: ['Tap repair'], kyc: { idType: 'Aadhaar', status: 'SUBMITTED' },
      workSetup: { experienceYears: 2, serviceArea: 'Test Area', availability: 'Daytime',
        preferredWorkTypes: ['Instant jobs'], selectedSkills: ['Tap repair'] },
      payout: { bank: { accountNumber: '123456789012', ifsc: 'TEST0000001', bankName: 'Synthetic Bank', holder: 'Synthetic Worker' } },
      approvalStatus: 'UNDER_REVIEW', onboardingStep: 'ADMIN_REVIEW',
    } });
    assert(submitted.ok && submitted.data?.partner?.approvalStatus === 'UNDER_REVIEW', 'Submit synthetic onboarding for review');
    const locked = await request('/functions/v1/partner-profile', { ...workerHeaders, method: 'PUT', body: { name: 'Changed' } });
    assert(locked.status === 409, 'Review locks profile edits');
    const forbidden = await request('/functions/v1/partner-admin-review', { ...workerHeaders, method: 'POST',
      body: { workerId: profiles[0], decision: 'APPROVED' } });
    assert(forbidden.status === 403, 'Worker cannot approve own application');
    const workerRates = await request('/functions/v1/partner-admin-review?action=rates', workerHeaders);
    assert(workerRates.status === 403, 'Worker cannot access rate administration');
    const workerCommission = await request('/functions/v1/partner-admin-review?action=commission', workerHeaders);
    assert(workerCommission.status === 403, 'Worker cannot access commission administration');
    const admin = await request('/rest/v1/partner_admins', { method: 'POST',
      body: { userId: ids[1], role: 'REVIEWER' } });
    assert(admin.ok, 'Provision temporary staging reviewer');
    const reviewerRates = await request('/functions/v1/partner-admin-review?action=rates', { key: anon, token: sessions[1] });
    assert(reviewerRates.status === 403, 'Reviewer cannot access super-admin pricing');
    const reviewerCommission = await request('/functions/v1/partner-admin-review?action=commission', { key: anon, token: sessions[1] });
    assert(reviewerCommission.status === 403, 'Reviewer cannot access commission administration');
    const approved = await request('/functions/v1/partner-admin-review', { key: anon, token: sessions[1], method: 'POST',
      body: { workerId: profiles[0], decision: 'APPROVED' } });
    assert(approved.ok && approved.data?.review?.decision === 'APPROVED', 'Reviewer approves synthetic application');
    const promoted = await request(`/rest/v1/partner_admins?userId=eq.${ids[1]}`, { method: 'PATCH', body: { role: 'SUPER_ADMIN' } });
    assert(promoted.ok, 'Promote temporary staging reviewer');
    const adminRates = await request('/functions/v1/partner-admin-review?action=rates', { key: anon, token: sessions[1] });
    assert(adminRates.ok && Array.isArray(adminRates.data?.rates) && adminRates.data.rates.length > 0, 'Super admin can read rate catalog');
    const adminCommission = await request('/functions/v1/partner-admin-review?action=commission', { key: anon, token: sessions[1] });
    assert(adminCommission.ok && Object.hasOwn(adminCommission.data, 'basisPoints'), 'Super admin can read commission');
    const account = await request(`/rest/v1/worker_payout_accounts?workerId=eq.${profiles[0]}&select=bankReference,bankCiphertext`);
    assert(account.ok && account.data?.[0]?.bankReference && account.data[0].bankCiphertext &&
      !account.data[0].bankCiphertext.includes('123456789012'), 'Bank account stored encrypted');
    const bankBody = { workerId: profiles[0], reference: account.data[0].bankReference, confirm: true };
    const workerBank = await request('/functions/v1/partner-admin-review?action=bank-details', { ...workerHeaders, method: 'POST', body: bankBody });
    assert(workerBank.status === 403, 'Worker cannot reveal bank details');
    const adminBank = await request('/functions/v1/partner-admin-review?action=bank-details', {
      key: anon, token: sessions[1], method: 'POST', body: bankBody });
    assert(adminBank.ok && adminBank.data?.accountNumber === '123456789012', 'Super admin can reveal synthetic bank details');
    const verifiedBank = await request('/functions/v1/partner-admin-review?action=verify-bank', {
      key: anon, token: sessions[1], method: 'POST', body: bankBody });
    assert(verifiedBank.ok, 'Super admin can verify synthetic bank destination');
    const online = await request('/functions/v1/partner-profile', { ...workerHeaders, method: 'POST', body: { isOnline: true } });
    assert(online.ok && online.data?.isOnline === true, 'Approved worker can go online');
    const invalidLocation = await request('/functions/v1/partner-job-location', { ...workerHeaders, method: 'POST',
      body: { jobId: 'synthetic-nonexistent-job', lat: 91, lng: 73.8 } });
    assert(invalidLocation.status === 422, 'Invalid coordinates rejected');
    const unassignedLocation = await request('/functions/v1/partner-job-location', { ...workerHeaders, method: 'POST',
      body: { jobId: 'synthetic-nonexistent-job', lat: 18.5, lng: 73.8 } });
    assert(unassignedLocation.status === 403, 'Unassigned location rejected');
    const missingJob = await request('/functions/v1/partner-job-action', { ...workerHeaders, method: 'POST',
      body: { jobId: 'synthetic-nonexistent-job', action: 'START', otp: '000000' } });
    assert(!missingJob.ok, 'Unknown job cannot be started');
    const noQuote = await request('/functions/v1/partner-job-action', { ...workerHeaders, method: 'POST',
      body: { jobId: 'synthetic-nonexistent-job', action: 'ACCEPT' } });
    assert(noQuote.status === 409, 'Acceptance requires a reviewed quote');
    const ticket = await request('/functions/v1/partner-support', { method: 'POST', key: anon, token: sessions[1],
      body: { category: 'GENERAL', subject: 'Synthetic staging test', description: 'Temporary automated test ticket.' } });
    assert(ticket.ok && ticket.data?.ticket?.id, 'Create synthetic support ticket');
    const id = ticket.data.ticket.id;
    const owner = await request(`/functions/v1/partner-support?ticketId=${id}`, { key: anon, token: sessions[1] });
    const other = await request(`/functions/v1/partner-support?ticketId=${id}`, { key: anon, token: sessions[0] });
    assert(owner.ok && owner.data?.ticket?.id === id && other.status === 404, 'Support ownership isolation');
    const direct = await request(`/rest/v1/worker_profiles?id=eq.${profiles[1]}&select=id`, { key: anon, token: sessions[0] });
    assert(direct.status === 403 || direct.ok && Array.isArray(direct.data) && direct.data.length === 0, 'Direct cross-worker read denied');
  } finally {
    if (ids.length) {
      // Delete only the exact synthetic identities created in this invocation.
      if (ids.some(id => !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id))) {
        throw new Error('Unexpected identity format; manual staging cleanup required.');
      }
      const workers = await request(`/rest/v1/worker_profiles?userId=in.(${ids.join(',')})&select=id`);
      if (!workers.ok || !Array.isArray(workers.data)) throw new Error('Synthetic worker cleanup lookup failed.');
      if (workers.data.length) {
        const documents = await request(`/rest/v1/worker_kyc_documents?workerId=in.(${workers.data.map(w => w.id).join(',')})&select=governmentIdUrl,selfieUrl,addressProofUrl`);
        if (!documents.ok || !Array.isArray(documents.data)) throw new Error('Synthetic document cleanup lookup failed.');
        const paths = documents.data.flatMap(d => [d.governmentIdUrl, d.selfieUrl, d.addressProofUrl]).filter(Boolean);
        if (paths.some(path => !workers.data.some(w => path.startsWith(`${w.id}/`)))) throw new Error('Unexpected document path.');
        if (paths.length) {
          const removed = await request('/storage/v1/object/worker-kyc', { method: 'DELETE', body: { prefixes: paths } });
          if (!removed.ok) throw new Error('Synthetic storage cleanup failed; inspect staging.');
        }
      }
      const list = ids.map(id => `'${id}'`).join(',');
      const query = `delete from public.partner_payout_verifications where "verifiedBy" in (${list}) or "workerId" in (select id from public.worker_profiles where "userId" in (${list}));
delete from public.partner_bank_access_audit where "accessedBy" in (${list}) or "workerId" in (select id from public.worker_profiles where "userId" in (${list}));
delete from public.partner_admin_reviews where "reviewedBy" in (${list}) or "workerId" in (select id from public.worker_profiles where "userId" in (${list}));
delete from public.partner_admins where "userId" in (${list});
delete from public.users where id in (${list});`;
      const cleanup = await fetcher(`https://api.supabase.com/v1/projects/${stagingRef}/database/query`, {
        method: 'POST', headers: { Authorization: `Bearer ${env.SUPABASE_ACCESS_TOKEN}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ query }), redirect: 'error', signal: AbortSignal.timeout(20000),
      });
      if (!cleanup.ok) throw new Error('Synthetic database cleanup failed; inspect staging before retrying.');
      for (const id of ids) {
        const removed = await request(`/auth/v1/admin/users/${id}`, { method: 'DELETE' });
        if (!removed.ok) throw new Error('Synthetic auth cleanup failed; inspect staging before retrying.');
      }
    }
  }
  return checks;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    for (const check of await testStaging()) console.log(`PASS ${check.name}`);
    await testStagingLifecycle();
    console.log('PASS Staging job lifecycle (rolled back)');
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
