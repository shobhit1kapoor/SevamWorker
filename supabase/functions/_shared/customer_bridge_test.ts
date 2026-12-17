import { verifyCustomerBridge } from "./customer_bridge.ts";

Deno.test("customer bridge authenticates exact body and rejects stale or altered requests", async () => {
  const secret = "test-secret-with-at-least-32-characters";
  const timestamp = "1800000000";
  const body = '{"customerId":"legacy","jobId":"job","kind":"START"}';
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", key,
    new TextEncoder().encode(`customer-job-otp\n${timestamp}\n${body}`)));
  const hex = [...signature].map(byte => byte.toString(16).padStart(2, "0")).join("");
  const request = (payload: string) => new Request("https://example.test", { method: "POST", body: payload,
    headers: { "x-sevam-timestamp": timestamp, "x-sevam-signature": hex } });
  if (!await verifyCustomerBridge(request(body), secret, 1800000000000)) throw new Error("Valid signature rejected");
  if (await verifyCustomerBridge(request(body + " "), secret, 1800000000000)) throw new Error("Altered body accepted");
  if (await verifyCustomerBridge(request(body), secret, 1800000061000)) throw new Error("Expired signature accepted");
  if (await verifyCustomerBridge(request(body), "short", 1800000000000)) throw new Error("Weak secret accepted");
});
