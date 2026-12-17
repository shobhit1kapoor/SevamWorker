import { decryptBank } from "./partner_bank.ts";
import type { CashfreeTransfer } from "./cashfree.ts";

export interface TransferSnapshot {
  transferId: string; amount: number; vpa: string; destinationType?: string;
  bankCiphertext?: string | null; bankIfsc?: string | null; bankHolder?: string | null;
}

export async function transferFromSnapshot(row: TransferSnapshot, name: string, key?: string): Promise<CashfreeTransfer> {
  const transfer = { transferId: String(row.transferId), amount: Number(row.amount), vpa: row.vpa, name };
  if (!row.destinationType || row.destinationType === "UPI") return transfer;
  if (row.destinationType !== "BANK" || !row.bankCiphertext || !row.bankIfsc || !key ||
    !/^[A-Z]{4}0[A-Z0-9]{6}$/.test(row.bankIfsc)) throw new Error("Bank destination unavailable");
  const account = await decryptBank(row.bankCiphertext, key);
  if (!/^[0-9]{9,18}$/.test(account)) throw new Error("Invalid bank destination");
  return { ...transfer, bank: { account, ifsc: row.bankIfsc } };
}
