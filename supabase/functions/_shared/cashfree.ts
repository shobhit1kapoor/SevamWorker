export type CashfreeEnvironment = 'sandbox' | 'production';
export type TransferStatus = 'PENDING' | 'SUCCESS' | 'FAILED' | 'REVERSED';
export class TransferNotFound extends Error {}
export interface CashfreeTransfer {
  transferId: string; amount: number; vpa: string; name: string;
  bank?: { account: string; ifsc: string };
}

export async function verifyCashfreeSignature(raw: string, timestamp: string, signature: string, secret: string) {
  if (!/^\d{10,13}$/.test(timestamp) || !signature || !secret) return false;
  try {
    const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['verify']);
    const bytes = Uint8Array.from(atob(signature), c => c.charCodeAt(0));
    return await crypto.subtle.verify('HMAC', key, bytes, new TextEncoder().encode(timestamp + raw));
  } catch { return false; }
}

export function cashfreeStatus(value: unknown): TransferStatus | null {
  switch (String(value ?? '').toUpperCase()) {
    case 'SUCCESS': return 'SUCCESS';
    case 'FAILED': case 'REJECTED': return 'FAILED';
    case 'REVERSED': return 'REVERSED';
    case 'RECEIVED': case 'PENDING': case 'PROCESSING': case 'QUEUED': return 'PENDING';
    default: return null;
  }
}

export function verifiedTransfer(payload: Record<string, unknown>, expected: CashfreeTransfer) {
  const beneficiary = payload.beneficiary_details as Record<string, unknown> | undefined;
  const instrument = beneficiary?.beneficiary_instrument_details as Record<string, unknown> | undefined;
  const status = cashfreeStatus(payload.status);
  const mode = String(payload.transfer_mode ?? '').toLowerCase();
  const destinationMatches = expected.bank
    ? ['banktransfer', 'imps', 'neft', 'rtgs'].includes(mode) &&
      String(instrument?.bank_account_number ?? '') === expected.bank.account &&
      String(instrument?.bank_ifsc ?? '').toUpperCase() === expected.bank.ifsc
    : mode === 'upi' && String(instrument?.vpa ?? '').toLowerCase() === expected.vpa.toLowerCase();
  if (payload.transfer_id !== expected.transferId || typeof payload.transfer_amount !== 'number' ||
      payload.transfer_amount !== expected.amount || !destinationMatches || !status) throw new Error('Provider transfer mismatch');
  return status;
}

export async function cashfreeRequest(environment: CashfreeEnvironment, clientId: string, secret: string,
  transfer: CashfreeTransfer, initiate: boolean, fetcher: typeof fetch = fetch) {
  const base = environment === 'sandbox' ? 'https://sandbox.cashfree.com/payout' : 'https://api.cashfree.com/payout';
  const headers = { 'x-client-id': clientId, 'x-client-secret': secret, 'x-api-version': '2024-01-01', 'Content-Type': 'application/json' };
  const response = await fetcher(initiate ? `${base}/transfers` : `${base}/transfers?transfer_id=${encodeURIComponent(transfer.transferId)}`, {
    method: initiate ? 'POST' : 'GET', headers, redirect: 'error', signal: AbortSignal.timeout(15000),
    ...(initiate ? { body: JSON.stringify({ transfer_id: transfer.transferId, transfer_amount: transfer.amount,
      transfer_currency: 'INR', transfer_mode: transfer.bank ? 'banktransfer' : 'upi', beneficiary_details: {
        beneficiary_name: transfer.name, beneficiary_instrument_details: transfer.bank
          ? { bank_account_number: transfer.bank.account, bank_ifsc: transfer.bank.ifsc } : { vpa: transfer.vpa },
      } }) } : {}),
  });
  if (!initiate && response.status === 404) throw new TransferNotFound('Transfer not found');
  if (!response.ok) throw new Error(`Cashfree request failed (${response.status})`);
  return verifiedTransfer(await response.json(), transfer);
}
