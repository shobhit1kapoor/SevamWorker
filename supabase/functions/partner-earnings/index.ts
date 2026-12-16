import { AuthError, error, handleOptions, jobDto, json, partnerContext } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    const { db, worker } = await partnerContext(request);
    const summaryResult = await db.rpc("partner_worker_earnings", { p_worker_id: worker.id });
    if (summaryResult.error) throw summaryResult.error;
    const jobsResult = await db
      .from("jobs")
      .select("*, customer:users!jobs_customerId_fkey(*), assignment:booking_assignments(*)")
      .eq("workerId", worker.id)
      .eq("status", "COMPLETED")
      .order("completedAt", { ascending: false })
      .limit(50);
    if (jobsResult.error) throw jobsResult.error;

    const jobs = (jobsResult.data ?? []).map((job) => {
      const assignment = Array.isArray(job.assignment) ? job.assignment[0] : job.assignment;
      return jobDto(job, job.customer, assignment);
    });
    return json({
      summary: summaryResult.data ?? { todayEarnings: 0, weeklyEarnings: 0, totalEarnings: 0 },
      jobs,
    });
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Earnings request failed", 500);
  }
});
