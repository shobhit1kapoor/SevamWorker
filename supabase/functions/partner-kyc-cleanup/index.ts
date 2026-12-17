import { error, json, serviceClient } from "../_shared/partner.ts";
import { isServiceOperator } from "../_shared/service_authorization.ts";

Deno.serve(async (request) => {
  if (request.method !== "POST") return error("Method not allowed", 405);
  if (!await isServiceOperator(request)) return error("Unauthorized", 401);
  const db = serviceClient();
  const locations = await db.rpc("partner_expire_job_locations");
  if (locations.error) return error("Location retention cleanup failed", 500);
  const attached = await db.rpc("partner_clear_attached_kyc_queue");
  if (attached.error) return error("Cleanup queue reconciliation failed", 500);
  const candidates = await db.rpc("partner_kyc_cleanup_candidates");
  if (candidates.error) return error("Cleanup queue unavailable", 500);
  const paths = (candidates.data ?? []) as string[];
  if (!paths.length) return json({ removed: 0, clearedAttached: attached.data, expiredLocations: locations.data });
  const removed = await db.storage.from("worker-kyc").remove(paths);
  if (removed.error) return error("Storage cleanup failed", 500);
  const cleared = await db.from("partner_kyc_cleanup").delete().in("path", paths);
  if (cleared.error) return error("Cleanup queue update failed", 500);
  return json({ removed: paths.length, clearedAttached: attached.data, expiredLocations: locations.data });
});
