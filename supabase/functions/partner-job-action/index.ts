import { partnerAccessError, error, handleOptions, json, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";
import { jobActionFailure } from "../_shared/partner_job_errors.ts";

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
    if (action === "ACCEPT" && (typeof body.quotePrice !== "string" ||
      !/^\d{1,12}(\.\d{1,6})?$/.test(body.quotePrice) ||
      !Number.isInteger(body.quoteBasisPoints) || Number(body.quoteBasisPoints) < 0 || Number(body.quoteBasisPoints) > 10000)) {
      return error("Refresh and review the job quote before accepting.", 409);
    }
    const result = action === "RELEASE"
      ? await db.rpc("partner_release_job", { p_worker: worker.id, p_job: jobId, p_reason: String(body.reason ?? "") })
      : action === "ACCEPT"
      ? await db.rpc("partner_accept_quoted_job", {
        p_worker_id: worker.id, p_job_id: jobId, p_price: body.quotePrice, p_basis_points: body.quoteBasisPoints,
      })
      : await db.rpc("partner_nonaccept_job_action", {
        p_worker_id: worker.id, p_job_id: jobId, p_action: action, p_otp: otp,
      });
    if (result.error) {
      const failure = jobActionFailure(result.error.message);
      if (failure) return error(failure.message, failure.status);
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
