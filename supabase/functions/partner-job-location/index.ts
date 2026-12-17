import { partnerAccessError, error, handleOptions, json, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";

Deno.serve(async request => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "POST") return error("Method not allowed", 405);
  try {
    const { db, worker } = await partnerContext(request);
    const body = await readJson(request);
    const jobId = typeof body.jobId === "string" ? body.jobId.trim() : "";
    if (!jobId || jobId.length > 200 || typeof body.lat !== "number" || typeof body.lng !== "number" ||
      !Number.isFinite(body.lat) || !Number.isFinite(body.lng) || Math.abs(body.lat) > 90 || Math.abs(body.lng) > 180) {
      return error("Valid job and coordinates required", 422);
    }
    const result = await db.rpc("partner_share_job_location", { p_worker: worker.id, p_job: jobId, p_lat: body.lat, p_lng: body.lng });
    if (result.error?.message.includes("Invalid active assignment")) return error("Location sharing requires an active assignment", 403);
    if (result.error) throw result.error;
    return json({ shared: result.data === true });
  } catch (cause) {
    return requestBodyError(cause) ?? partnerAccessError(cause) ?? error("Could not share location", 500);
  }
});
