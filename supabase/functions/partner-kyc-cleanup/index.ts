import { env, error, json, serviceClient } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  if (request.method !== "POST") return error("Method not allowed", 405);
  const expected = env("SUPABASE_SERVICE_ROLE_KEY");
  const supplied = request.headers.get("Authorization") ?? "";
  const encoder = new TextEncoder();
  const digest = async (value: string) => new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value)));
  const a = await digest(supplied);
  const b = await digest(`Bearer ${expected}`);
  if (a.reduce((diff, byte, index) => diff | (byte ^ b[index]), 0) !== 0) return error("Unauthorized", 401);
  const db = serviceClient();
  const candidates = await db.rpc("partner_kyc_cleanup_candidates");
  if (candidates.error) return error("Cleanup queue unavailable", 500);
  const paths = (candidates.data ?? []) as string[];
  if (!paths.length) return json({ removed: 0 });
  const removed = await db.storage.from("worker-kyc").remove(paths);
  if (removed.error) return error("Storage cleanup failed", 500);
  const cleared = await db.from("partner_kyc_cleanup").delete().in("path", paths);
  if (cleared.error) return error("Cleanup queue update failed", 500);
  return json({ removed: paths.length });
});
