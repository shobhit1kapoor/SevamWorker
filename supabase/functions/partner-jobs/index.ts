import { AuthError, error, handleOptions, jobDto, json, partnerContext } from "../_shared/partner.ts";

function jobTypesForCategory(category: unknown): string[] {
  const normalized = String(category ?? "").toUpperCase().replace(/[\/_-]+/g, " ").trim();
  if (normalized.includes("PLUMB")) return ["PLUMBING"];
  if (normalized.includes("ELECTRIC")) return ["ELECTRICAL"];
  if (normalized.includes("HOUSE HELP") || normalized.includes("CLEAN")) return ["CLEANING"];
  if (normalized.includes("COOK")) return ["COOKING"];
  if (normalized.includes("LABOUR") || normalized.includes("LABOR")) return ["LABOUR"];
  if (normalized.includes("CARPENT")) return ["CARPENTRY"];
  if (normalized.includes("GROOM") || normalized.includes("HAIRCUT")) return ["GROOMING"];
  if (normalized.includes("APPLIANCE")) return ["APPLIANCE_REPAIR"];
  if (normalized.includes("PEST")) return ["PEST_CONTROL"];
  if (normalized.includes("MISC")) return ["OTHER", "MISCELLANEOUS"];
  return [];
}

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
    const allowedJobTypes = jobTypesForCategory(worker.primaryCategory);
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
