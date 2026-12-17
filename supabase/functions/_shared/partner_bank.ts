const encoder = new TextEncoder();

export function validBankDetails(bank: Record<string, unknown>) {
  return /^[0-9]{9,18}$/.test(String(bank.accountNumber ?? "")) &&
    /^[A-Z]{4}0[A-Z0-9]{6}$/.test(String(bank.ifsc ?? "")) &&
    [bank.bankName, bank.holder].every(value => typeof value === "string" && value.trim().length >= 2 && value.trim().length <= 120);
}

async function bankKey(secret: string) {
  const bytes = Uint8Array.from(atob(secret), c => c.charCodeAt(0));
  if (bytes.length !== 32) throw new Error("Bank encryption key must be 32 bytes");
  return await crypto.subtle.importKey("raw", bytes, "AES-GCM", false, ["encrypt", "decrypt"]);
}

export async function encryptBank(account: string, secret: string) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ciphertext = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await bankKey(secret), encoder.encode(account)));
  return btoa(String.fromCharCode(...iv, ...ciphertext));
}

export async function decryptBank(value: string, secret: string) {
  const bytes = Uint8Array.from(atob(value), c => c.charCodeAt(0));
  if (bytes.length < 29) throw new Error("Invalid bank ciphertext");
  return new TextDecoder().decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: bytes.slice(0, 12) },
    await bankKey(secret), bytes.slice(12)));
}
