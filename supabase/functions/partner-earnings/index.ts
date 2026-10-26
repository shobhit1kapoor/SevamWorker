import { AuthError, error, handleOptions, jobDto, json, partnerContext } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    const { db, worker } = await partnerContext(request);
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
    const total = jobs.reduce((sum, job) => sum + Number(job.estimatedEarning ?? 0), 0);
    const todayStart = new Date();
    todayStart.setHours(0, 0, 0, 0);
    const today = (jobsResult.data ?? []).reduce((sum, job, index) => {
      const completedAt = job.completedAt ? new Date(job.completedAt) : null;
      return completedAt && completedAt >= todayStart ? sum + Number(jobs[index].estimatedEarning ?? 0) : sum;
    }, 0);

    return json({
      summary: {
        todayEarnings: today,
        weeklyEarnings: total,
        monthlyEarnings: Number(worker.totalEarnings ?? total),
        pendingPayout: 0,
      },
      jobs,
    });
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Earnings request failed", 500);
  }
});
