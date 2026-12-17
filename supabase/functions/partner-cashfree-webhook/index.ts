import { error, json, serviceClient } from '../_shared/partner.ts';
import { cashfreeRequest, verifyCashfreeSignature, type CashfreeEnvironment } from '../_shared/cashfree.ts';
import { readBoundedBody } from '../_shared/bounded_body.ts';
import { transferFromSnapshot } from '../_shared/cashfree_destination.ts';

Deno.serve(async request => {
  if (request.method !== 'POST') return error('Method not allowed', 405);
  const environment = Deno.env.get('CASHFREE_ENVIRONMENT');
  const clientId = Deno.env.get('CASHFREE_PAYOUT_CLIENT_ID');
  const secret = Deno.env.get('CASHFREE_PAYOUT_CLIENT_SECRET');
  if (!['sandbox', 'production'].includes(environment ?? '') || !clientId || !secret ||
    Deno.env.get('CASHFREE_PAYOUT_ENABLED') !== 'true' ||
    (environment === 'production' && Deno.env.get('CASHFREE_PRODUCTION_CONFIRMED') !== 'true')) return error('Not configured', 503);
  try {
    const raw = new TextDecoder().decode(await readBoundedBody(request, 64 * 1024));
    if (!await verifyCashfreeSignature(raw, request.headers.get('x-webhook-timestamp') ?? '',
      request.headers.get('x-webhook-signature') ?? '', secret)) return error('Invalid signature', 401);
    const event = JSON.parse(raw);
    const id = String(event.data?.transfer_id ?? '');
    if (!/^[A-Za-z0-9_]{1,40}$/.test(id)) return error('Invalid transfer ID', 422);
    const db = serviceClient();
    const row = await db.from('partner_payout_transfers').select('transferId,amount,vpa,environment,destinationType,bankCiphertext,bankIfsc')
      .eq('transferId', id).eq('environment', environment).maybeSingle();
    if (row.error) throw row.error;
    if (!row.data) return json({ skipped: true });
    // Signed events are only a signal. Fetch the authoritative transfer from Cashfree.
    const transfer = await transferFromSnapshot(row.data, '', Deno.env.get('PARTNER_BANK_ENCRYPTION_KEY'));
    const status = await cashfreeRequest(environment as CashfreeEnvironment, clientId, secret, transfer, false);
    const applied = await db.rpc('partner_apply_cashfree_status', {
      p_transfer: id, p_status: status, p_amount: Number(row.data.amount), p_vpa: row.data.vpa,
    });
    if (applied.error) throw applied.error;
    return json({ status });
  } catch { return error('Could not reconcile transfer', 502); }
});
