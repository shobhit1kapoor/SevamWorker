import { error, json, serviceClient } from '../_shared/partner.ts';
import { cashfreeRequest, type CashfreeEnvironment } from '../_shared/cashfree.ts';
import { transferFromSnapshot, type TransferSnapshot } from '../_shared/cashfree_destination.ts';

Deno.serve(async request => {
  if (request.method !== 'POST') return error('Method not allowed', 405);
  // A server-only cron secret is required; never accept a client JWT as authorization.
  const cronSecret = Deno.env.get('CASHFREE_RECONCILE_SECRET') ?? '';
  const supplied = request.headers.get('x-reconcile-secret') ?? '';
  const encoder = new TextEncoder();
  const hash = async (value: string) => new Uint8Array(await crypto.subtle.digest('SHA-256', encoder.encode(value)));
  const a = await hash(cronSecret), b = await hash(supplied);
  if (!cronSecret || a.reduce((diff, byte, index) => diff | (byte ^ b[index]), 0) !== 0) return error('Unauthorized', 401);
  const environment = Deno.env.get('CASHFREE_ENVIRONMENT');
  const clientId = Deno.env.get('CASHFREE_PAYOUT_CLIENT_ID'), secret = Deno.env.get('CASHFREE_PAYOUT_CLIENT_SECRET');
  if (!['sandbox', 'production'].includes(environment ?? '') || !clientId || !secret ||
    Deno.env.get('CASHFREE_PAYOUT_ENABLED') !== 'true' ||
    (environment === 'production' && Deno.env.get('CASHFREE_PRODUCTION_CONFIRMED') !== 'true')) return error('Not configured', 503);
  try {
    const db = serviceClient();
    const batch = await db.rpc('partner_cashfree_reconcile_batch', { p_environment: environment });
    if (batch.error) throw batch.error;
    const reconcile = async (row: TransferSnapshot) => {
      let success = false;
      try {
        const transfer = await transferFromSnapshot(row, '', Deno.env.get('PARTNER_BANK_ENCRYPTION_KEY'));
        const status = await cashfreeRequest(environment as CashfreeEnvironment, clientId, secret, transfer, false);
        const applied = await db.rpc('partner_apply_cashfree_status', { p_transfer: row.transferId,
          p_status: status, p_amount: Number(row.amount), p_vpa: row.vpa });
        if (applied.error) throw applied.error;
        success = true;
      } catch { /* Leave the transfer for a later reconciliation attempt. */ }
      const checked = await db.rpc('partner_cashfree_checked', { p_transfer: row.transferId });
      if (checked.error) throw checked.error;
      return success;
    };
    let reconciled = 0, failed = 0;
    const rows = batch.data ?? [];
    for (let i = 0; i < rows.length; i += 4) {
      const results = await Promise.all(rows.slice(i, i + 4).map(reconcile));
      reconciled += results.filter(Boolean).length;
      failed += results.filter(result => !result).length;
    }
    return json({ reconciled, failed });
  } catch { return error('Reconciliation failed', 502); }
});
