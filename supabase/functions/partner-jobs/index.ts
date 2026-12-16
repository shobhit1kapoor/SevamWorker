import { AuthError, error, handleOptions, jobDto, json, partnerContext } from "../_shared/partner.ts";
import { isWorkerEligibleForJob, jobCategoriesByType } from "../_shared/partner_push.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    const { db, worker } = await partnerContext(request);
    const approved = worker.isApproved === true || worker.approvalStatus === "APPROVED";
    const online = worker.isOnline === true;

    const rejections = await db.from("worker_job_rejections").select("jobId").eq("workerId", worker.id);
    const rejectedIds = new Set((rejections.data ?? []).map((item) => item.jobId));

    let requestBuilder = db
      .from("jobs")
      .select("*, customer:users!jobs_customerId_fkey(*)")
      .is("workerId", null)
      .eq("status", "PENDING")
      .order("createdAt", { ascending: false })
      .limit(50);
    const allowedJobTypes = Object.entries(jobCategoriesByType)
      .filter(([, categories]) => categories.includes(String(worker.primaryCategory ?? "")))
      .map(([type]) => type);
    if (allowedJobTypes.length) requestBuilder = requestBuilder.in("type", allowedJobTypes);
    else requestBuilder = requestBuilder.limit(0);
    const requestQuery = await requestBuilder;

    const assignedQuery = await db
      .from("jobs")
      .select("*, customer:users!jobs_customerId_fkey(*), assignment:booking_assignments(*)")
      .eq("workerId", worker.id)
      .order("createdAt", { ascending: false })
      .limit(50);

    if (requestQuery.error) throw requestQuery.error;
    if (assignedQuery.error) throw assignedQuery.error;

    const requests = approved && online ? (requestQuery.data ?? [])
      .filter((job) => !rejectedIds.has(job.id))
      .filter((job) => isWorkerEligibleForJob({
        ...worker,
        jobCity: job.city,
        jobArea: job.area,
      }, job.type, job.serviceName))
      .map((job) => jobDto(job, job.customer, null)) : [];

    const active: unknown[] = [];
    const completed: unknown[] = [];

    for (const job of assignedQuery.data ?? []) {
      const assignment = Array.isArray(job.assignment) ? job.assignment[0] : job.assignment;
      const dto = jobDto(job, job.customer, assignment);
      if (dto.status === "COMPLETED") completed.push(dto);
      else if (dto.status !== "REJECTED") active.push(jobDto(job, job.customer, assignment, true));
    }

    return json({ requests, active, upcoming: [], completed });
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Jobs request failed", 500);
  }
});
