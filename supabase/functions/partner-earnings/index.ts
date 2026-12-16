import { AuthError, earningRates, error, handleOptions, jobDto, json, partnerContext, workerAssignment } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "GET") return error("Method not allowed", 405);

  try {
    const { db, worker } = await partnerContext(request);
    const summaryResult = await db.rpc("partner_worker_earnings", { p_worker_id: worker.id });
    if (summaryResult.error) throw summaryResult.error;
    const jobsResult = await db
      .from("jobs")
      .select("*, assignment:booking_assignments(*)")
      .eq("workerId", worker.id)
      .eq("status", "COMPLETED")
      .order("completedAt", { ascending: false })
      .limit(50);
    if (jobsResult.error) throw jobsResult.error;

    const rates = await earningRates(db, (jobsResult.data ?? []).map((job) => job.id));
    const ids = (jobsResult.data ?? []).map((job) => job.id);
    const settlements = ids.length ? await db.from("partner_settlements").select("jobId,recordedAt")
      .eq("workerId", worker.id).in("jobId", ids) : { data: [], error: null };
    if (settlements.error) throw settlements.error;
    const paid = new Set((settlements.data ?? []).map((row) => row.jobId));
    const transfers = ids.length ? await db.from('partner_payout_transfers').select('jobId,status')
      .eq('environment', 'production').eq('status', 'REVERSED').in('jobId', ids) : { data: [], error: null };
    if (transfers.error) throw transfers.error;
    const reversed = new Set((transfers.data ?? []).map(row => row.jobId));
    const jobs = (jobsResult.data ?? []).map((job) => {
      const assignment = workerAssignment(job.assignment, worker.id);
      return { ...jobDto(job, null, assignment, false, rates(job.id, true)),
        settlementStatus: reversed.has(job.id) ? "Reconciliation required" : paid.has(job.id) ? "Recorded paid" : rates(job.id, true) === null ? "Reconciliation required" : "Not settled" };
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
