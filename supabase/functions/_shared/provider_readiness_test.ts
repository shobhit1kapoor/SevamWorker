import { providerReadiness } from "./provider_readiness.ts";
import { assertEquals } from "jsr:@std/assert@1";

Deno.test("provider gates fail closed and require production payout confirmation", () => {
  assertEquals(Object.values(providerReadiness(() => undefined)), [false, false, false, false, false]);
  const values: Record<string, string> = {
    TWILIO_ACCOUNT_SID: "sid", TWILIO_AUTH_TOKEN: "token", TWILIO_MESSAGING_SERVICE_SID: "service",
    CUSTOMER_OTP_BRIDGE_SECRET: "x".repeat(32), FCM_PROJECT_ID: "project", FCM_SERVICE_ACCOUNT_EMAIL: "email",
    FCM_SERVICE_ACCOUNT_PRIVATE_KEY: "-----BEGIN PRIVATE KEY-----\\nkey\\n-----END PRIVATE KEY-----",
    PARTNER_PUSH_WEBHOOK_SECRET: "x".repeat(32), PARTNER_BANK_ENCRYPTION_KEY: btoa("x".repeat(32)),
    CASHFREE_ENVIRONMENT: "production", CASHFREE_PAYOUT_ENABLED: "true", CASHFREE_PRODUCTION_CONFIRMED: "true",
    CASHFREE_PAYOUT_CLIENT_ID: "id", CASHFREE_PAYOUT_CLIENT_SECRET: "secret", CASHFREE_RECONCILE_SECRET: "x".repeat(32),
  };
  assertEquals(Object.values(providerReadiness(name => values[name])), [true, true, true, true, true]);
  values.CASHFREE_ENVIRONMENT = "sandbox";
  values.PARTNER_BANK_ENCRYPTION_KEY = "invalid!";
  assertEquals(providerReadiness(name => values[name]).productionPayouts, false);
  assertEquals(providerReadiness(name => values[name]).bankEncryption, false);
});
