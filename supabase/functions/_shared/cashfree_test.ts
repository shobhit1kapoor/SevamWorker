import { cashfreeRequest, cashfreeStatus, verifiedTransfer, verifyCashfreeSignature } from './cashfree.ts';

const expected = { transferId: 'sf123', amount: 125, vpa: 'worker@bank', name: 'Worker Name' };
const response = { transfer_id: 'sf123', transfer_amount: 125, transfer_mode: 'upi', status: 'SUCCESS',
  beneficiary_details: { beneficiary_instrument_details: { vpa: 'worker@bank' } } };
Deno.test('Cashfree webhook verifies exact timestamp and raw payload', async () => {
  const timestamp = '1700000000000', raw = '{"type":"TRANSFER_SUCCESS"}', secret = 'test-secret';
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const mac = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(timestamp + raw));
  const signature = btoa(String.fromCharCode(...new Uint8Array(mac)));
  if (!await verifyCashfreeSignature(raw, timestamp, signature, secret) ||
      await verifyCashfreeSignature(raw + ' ', timestamp, signature, secret)) throw new Error('Invalid signature handling');
});
Deno.test('Cashfree verifies identity, destination and amount before accepting status', () => {
  if (verifiedTransfer(response, expected) !== 'SUCCESS' || cashfreeStatus('RECEIVED') !== 'PENDING') throw new Error('Invalid mapping');
  if (verifiedTransfer({ ...response, transfer_mode: 'UPI' }, expected) !== 'SUCCESS') throw new Error('Invalid mode casing');
  for (const change of [{ transfer_id: 'other' }, { transfer_amount: 124 }, { status: 'UNKNOWN' }, { transfer_mode: 'banktransfer' }, { beneficiary_details: {} }]) {
    let rejected = false;
    try { verifiedTransfer({ ...response, ...change }, expected); } catch { rejected = true; }
    if (!rejected) throw new Error('Mismatch accepted');
  }
});
Deno.test('Cashfree uses the correct environment and same transfer ID for lookup', async () => {
  const calls: { url: string; method?: string }[] = [];
  const fetcher: typeof fetch = (input, init) => {
    calls.push({ url: String(input), method: init?.method });
    if (init?.method === 'POST' && JSON.parse(String(init.body)).transfer_id !== expected.transferId) throw new Error('Wrong ID');
    return Promise.resolve(Response.json(response));
  };
  await cashfreeRequest('sandbox', 'test', 'test', expected, true, fetcher);
  await cashfreeRequest('sandbox', 'test', 'test', expected, false, fetcher);
  if (calls[0].url !== 'https://sandbox.cashfree.com/payout/transfers' ||
      !calls[1].url.endsWith('/transfers?transfer_id=sf123') || calls[1].method !== 'GET') throw new Error('Wrong endpoint');
});
