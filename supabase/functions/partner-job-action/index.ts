import { partnerAccessError, error, handleOptions, json, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "POST") return error("Method not allowed", 405);
    const { db, worker } = await partnerContext(request);
    const body = await readJson(request);
    const jobId = String(body.jobId ?? "");
    const action = String(body.action ?? "").toUpperCase();
    const otp = String(body.otp ?? "");

    if (!jobId) return error("jobId is required");
    const result = await db.rpc("partner_worker_job_action", {
      p_worker_id: worker.id,
      p_job_id: jobId,
      p_action: action,
      p_otp: otp,
    });
    if (result.error) {
      const message = result.error.message;
      if (message.includes("not approved")) return error("Admin approval is required before taking jobs", 403);
      if (message.includes("Worker account unavailable")) return error("This account is unavailable. Contact support.", 403);
      if (message.includes("offline")) return error("Go online before accepting a job", 409);
      if (message.includes("earnings policy") || message.includes("earnings agreement")) return error("Earnings are not configured for this job. Contact support.", 409);
      if (message.includes("not found")) return error("Job not found", 404);
      if (message.includes("not assigned")) return error("Job is not assigned to this worker", 403);
      if (message.includes("already rejected")) return error("You already rejected this job", 409);
      if (message.includes("OTP")) return error(message, 422);
      if (message.includes("outside the worker service") || message.includes("location is unavailable")) return error(message, 409);
      if (message.includes("already assigned") || message.includes("Invalid job transition")) return error(message, 409);
      if (message.includes("Unsupported action")) return error(message, 400);
      throw result.error;
    }

    const actionError = (result.data as { error?: string } | null)?.error;
    if (actionError) return error(actionError, actionError.includes("Too many") ? 429 : 422);

    return json({ ok: true, result: result.data });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Job action failed", 500);
  }
});
