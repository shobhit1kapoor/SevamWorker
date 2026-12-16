import { decryptBank, encryptBank, validBankDetails } from "./partner_bank.ts";

Deno.test("bank details validate and encrypt without exposing account numbers", async () => {
  const bank = { accountNumber: "123456789012", ifsc: "HDFC0001234", bankName: "Example Bank", holder: "Test Person" };
  if (!validBankDetails(bank) || validBankDetails({ ...bank, ifsc: "invalid" }) ||
    validBankDetails({ ...bank, accountNumber: "123" })) throw new Error("Bank validation failed");
  const key = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(32))));
  const encrypted = await encryptBank(bank.accountNumber, key);
  if (encrypted.includes(bank.accountNumber) || await decryptBank(encrypted, key) !== bank.accountNumber ||
    encrypted === await encryptBank(bank.accountNumber, key)) throw new Error("Bank encryption failed");
  try {
    await decryptBank(encrypted, btoa(String.fromCharCode(...new Uint8Array(32))));
    throw new Error("Wrong key accepted");
  } catch (error) {
    if (error instanceof Error && error.message === "Wrong key accepted") throw error;
  }
});
