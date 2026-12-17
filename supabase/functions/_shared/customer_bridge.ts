import { readBoundedBody } from "./bounded_body.ts";

const encoder = new TextEncoder();

export async function verifyCustomerBridge(request: Request, secret: string, now = Date.now()): Promise<Uint8Array | null> {
  const timestamp = request.headers.get("x-sevam-timestamp") ?? "";
  const signature = request.headers.get("x-sevam-signature") ?? "";
  if (secret.length < 32 || !/^\d{10}$/.test(timestamp) || !/^[a-f0-9]{64}$/.test(signature) ||
    Math.abs(now - Number(timestamp) * 1000) > 60_000) return null;
  const body = await readBoundedBody(request, 4096);
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["verify"]);
  const prefix = encoder.encode(`customer-job-otp\n${timestamp}\n`);
  const signed = new Uint8Array(prefix.length + body.length);
  signed.set(prefix);
  signed.set(body, prefix.length);
  const bytes = Uint8Array.from(signature.match(/../g)!, pair => parseInt(pair, 16));
  return await crypto.subtle.verify("HMAC", key, bytes, signed) ? body : null;
}
