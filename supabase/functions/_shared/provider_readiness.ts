export function providerReadiness(get: (name: string) => string | undefined) {
  const present = (name: string) => Boolean(get(name)?.trim());
  const longSecret = (name: string) => (get(name)?.trim().length ?? 0) >= 32;
  let bankKey = false;
  try { bankKey = atob(get("PARTNER_BANK_ENCRYPTION_KEY") ?? "").length === 32; } catch { /* invalid base64 */ }
  const pem = (get("FCM_SERVICE_ACCOUNT_PRIVATE_KEY") ?? "").replaceAll("\\n", "\n");
  return {
    customerSms: ["TWILIO_ACCOUNT_SID", "TWILIO_AUTH_TOKEN", "TWILIO_MESSAGING_SERVICE_SID"].every(present),
    customerBridge: longSecret("CUSTOMER_OTP_BRIDGE_SECRET"),
    push: ["FCM_PROJECT_ID", "FCM_SERVICE_ACCOUNT_EMAIL"].every(present) &&
      pem.includes("-----BEGIN PRIVATE KEY-----") && pem.includes("-----END PRIVATE KEY-----") &&
      longSecret("PARTNER_PUSH_WEBHOOK_SECRET"),
    bankEncryption: bankKey,
    productionPayouts: get("CASHFREE_ENVIRONMENT") === "production" &&
      get("CASHFREE_PAYOUT_ENABLED") === "true" && get("CASHFREE_PRODUCTION_CONFIRMED") === "true" &&
      ["CASHFREE_PAYOUT_CLIENT_ID", "CASHFREE_PAYOUT_CLIENT_SECRET"].every(present) &&
      longSecret("CASHFREE_RECONCILE_SECRET"),
  };
}
