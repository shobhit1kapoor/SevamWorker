import { AuthError, error, handleOptions, json, partnerContext, readJson } from "../_shared/partner.ts";

function validOtp(otp: unknown, stored: unknown): boolean {
  const value = String(otp ?? "");
  const expected = String(stored ?? "");
  if (!/^\d{6}$/.test(value)) return false;
  return expected ? value === expected : true;
}

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "POST") return error("Method not allowed", 405);
    const { db, user, worker } = await partnerContext(request);
    const body = await readJson(request);
    const jobId = String(body.jobId ?? "");
    const action = String(body.action ?? "").toUpperCase();
    const otp = body.otp;
    const now = new Date().toISOString();

    if (!jobId) return error("jobId is required");
    const approved = worker.isApproved === true || worker.approvalStatus === "APPROVED";
    if (!approved) return error("Admin approval is required before taking jobs", 403);

    const jobResult = await db.from("jobs").select("*").eq("id", jobId).single();
    if (jobResult.error || !jobResult.data) return error("Job not found", 404);
    const job = jobResult.data;

    if (action === "REJECT") {
      await db.from("worker_job_rejections").upsert({ workerId: worker.id, jobId });
      return json({ ok: true });
    }

    if (action === "ACCEPT") {
      if (job.workerId && job.workerId !== worker.id) return error("Job is already assigned", 409);
      await db.from("jobs").update({
        workerId: worker.id,
        status: "ACCEPTED",
        acceptedAt: now,
        updatedAt: now,
      }).eq("id", jobId);
      await db.from("booking_assignments").upsert({
        jobId,
        workerId: worker.id,
        assignedAt: now,
        acceptedAt: now,
        workerStatus: "ACCEPTED",
        updatedAt: now,
      }, { onConflict: "jobId,workerId" });
      return json({ ok: true });
    }

    if (job.workerId !== worker.id) return error("Job is not assigned to this worker", 403);

    if (action === "ON_THE_WAY") {
      await db.from("booking_assignments").update({ workerStatus: "ON_THE_WAY", onTheWayAt: now, updatedAt: now }).eq("jobId", jobId).eq("workerId", worker.id);
      return json({ ok: true });
    }

    if (action === "ARRIVED") {
      await db.from("booking_assignments").update({ workerStatus: "ARRIVED", arrivedAt: now, updatedAt: now }).eq("jobId", jobId).eq("workerId", worker.id);
      return json({ ok: true });
    }

    if (action === "START") {
      if (!validOtp(otp, job.startOtpCode)) return error("Invalid customer start OTP", 422);
      await db.from("jobs").update({ status: "IN_PROGRESS", startedAt: now, updatedAt: now }).eq("id", jobId);
      await db.from("booking_assignments").update({ workerStatus: "STARTED", startedAt: now, updatedAt: now }).eq("jobId", jobId).eq("workerId", worker.id);
      return json({ ok: true });
    }

    if (action === "COMPLETE") {
      if (!validOtp(otp, job.completionOtpCode)) return error("Invalid customer completion OTP", 422);
      const finalPrice = Number(job.finalPrice ?? job.estimatedPrice ?? 0);
      await db.from("jobs").update({ status: "COMPLETED", completedAt: now, finalPrice, updatedAt: now }).eq("id", jobId);
      await db.from("booking_assignments").update({ workerStatus: "COMPLETED", completedAt: now, updatedAt: now }).eq("jobId", jobId).eq("workerId", worker.id);
      await db.from("worker_profiles").update({
        totalJobs: Number(worker.totalJobs ?? 0) + 1,
        totalEarnings: Number(worker.totalEarnings ?? 0) + Math.round(finalPrice * 0.8),
        updatedAt: now,
      }).eq("id", worker.id);
      return json({ ok: true });
    }

    return error("Unsupported action", 400);
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Job action failed", 500);
  }
});
