import { error, json, serviceClient } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  if (request.method !== "POST") return error("Method not allowed", 405);
  const secret = Deno.env.get("PARTNER_PUSH_WEBHOOK_SECRET") ?? "";
  const supplied = request.headers.get("x-sevam-webhook-secret") ?? "";
  const hash = async (value: string) => new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value)));
  const a = await hash(secret), b = await hash(supplied);
  if (!secret || a.reduce((diff, byte, index) => diff | (byte ^ b[index]), 0) !== 0) return error("Unauthorized", 401);
  const url = Deno.env.get("SUPABASE_URL");
  if (!url) return error("Not configured", 503);
  try {
    const db = serviceClient();
    const claimed = await db.rpc("partner_claim_push");
    if (claimed.error) throw claimed.error;
    // A claim contains at most five events. Dispatch together so slow sends do
    // not consume the entire Edge runtime before later leases are finished.
    const results = await Promise.allSettled((claimed.data ?? []).map(async (row: {
      id: string; leaseId: string; eventTable: string; recordId: string;
    }) => {
      let success = false;
      try {
        const response = await fetch(`${url}/functions/v1/partner-push`, {
          method: "POST", redirect: "error", signal: AbortSignal.timeout(45000),
          headers: { "Content-Type": "application/json", "x-sevam-webhook-secret": secret },
          body: JSON.stringify({ schema: "public", type: "INSERT", table: row.eventTable, record: { id: row.recordId } }),
        });
        success = response.ok;
      } catch { /* The lease expires if the finish request also fails. */ }
      const finished = await db.rpc("partner_finish_push", { p_id: row.id, p_lease: row.leaseId, p_success: success });
      if (finished.error || !finished.data) throw new Error("Could not finish push lease");
      return success;
    }));
    const completed = results.filter((result) => result.status === "fulfilled" && result.value).length;
    const failed = results.filter((result) => result.status === "fulfilled" && !result.value).length;
    if (results.some((result) => result.status === "rejected")) return error("Push drain failed", 502);
    return json({ completed, failed });
  } catch { return error("Push drain failed", 502); }
});
