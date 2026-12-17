import { partnerAccessError, earningRates, error, handleOptions, jobAddressId, jobDto, json, partnerContext, workerAssignment } from "../_shared/partner.ts";
import { isWorkerEligibleForJob } from "../_shared/partner_push.ts";
import { eligibleRequestPage } from "../_shared/eligible_request_page.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "GET") return error("Method not allowed", 405);

  try {
    const requestedJobId = new URL(request.url).searchParams.get("jobId");
    if (requestedJobId !== null && (!requestedJobId.trim() || requestedJobId.length > 200)) {
      return error("Invalid job ID", 422);
    }
    const rawOffset = new URL(request.url).searchParams.get("completedOffset") ?? "0";
    if (!/^\d{1,8}$/.test(rawOffset)) return error("Invalid completed history offset", 422);
    const completedOffset = Number(rawOffset);
    const rawRequestOffset = new URL(request.url).searchParams.get("requestOffset") ?? "0";
    if (!/^\d{1,8}$/.test(rawRequestOffset)) return error("Invalid request offset", 422);
    const requestOffset = Number(rawRequestOffset);
    const rawActiveOffset = new URL(request.url).searchParams.get("activeOffset") ?? "0";
    if (!/^\d{1,8}$/.test(rawActiveOffset)) return error("Invalid active job offset", 422);
    const activeOffset = Number(rawActiveOffset);
    const { db, worker } = await partnerContext(request);
    const approved = worker.isApproved === true && worker.approvalStatus === "APPROVED";
    const online = worker.isOnline === true && Date.parse(String(worker.onlineUntil ?? "")) > Date.now();

    const requestPage = approved && online ? await eligibleRequestPage(
      requestedJobId === null ? requestOffset : 0,
      async (offset, size) => {
        let query = db.from("jobs").select("*").is("workerId", null).eq("status", "PENDING")
          .order("createdAt", { ascending: false }).order("id", { ascending: false })
          .range(offset, offset + size - 1);
        if (requestedJobId !== null) query = query.eq("id", requestedJobId);
        const result = await query;
        if (result.error) throw result.error;
        return result.data ?? [];
      },
      async (page) => {
        if (!page.length) return [];
        const rejected = await db.from("worker_job_rejections").select("jobId")
          .eq("workerId", worker.id).in("jobId", page.map(job => job.id));
        if (rejected.error) throw rejected.error;
        const rejectedIds = new Set((rejected.data ?? []).map(item => item.jobId));
        return page.filter(job => !rejectedIds.has(job.id) && isWorkerEligibleForJob({
          ...worker, jobCity: job.city, jobArea: job.area,
        }, job.type, job.serviceName));
      },
    ) : { rows: [], nextOffset: null };

    const assignedQuery = await db
      .from("jobs")
      .select("*, customer:users!jobs_customerId_fkey(name,phone), assignment:booking_assignments(*)")
      .eq("workerId", worker.id)
      .in("status", ["ACCEPTED", "IN_PROGRESS"])
      .order("createdAt", { ascending: false })
      .order("id", { ascending: false })
      .range(activeOffset, activeOffset + 50);

    const completedQuery = await db.from("jobs")
      .select("*, assignment:booking_assignments(*)")
      .eq("workerId", worker.id).eq("status", "COMPLETED")
      .order("completedAt", { ascending: false, nullsFirst: false })
      .order("id", { ascending: false })
      .range(completedOffset, completedOffset + 50);

    if (assignedQuery.error) throw assignedQuery.error;
    if (completedQuery.error) throw completedQuery.error;

    const assignedRows = assignedQuery.data ?? [];
    const addressIds = [...new Set(assignedRows.slice(0, 50).map(jobAddressId).filter(Boolean))];
    const addresses = addressIds.length
      ? await db.from("customer_addresses").select("*").in("id", addressIds)
      : { data: [], error: null };
    if (addresses.error) throw addresses.error;
    const addressById = new Map((addresses.data ?? []).map((row) => [String(row.id), row]));
    const rates = await earningRates(db, [...assignedRows.slice(0, 50), ...(completedQuery.data ?? []).slice(0, 50)].map((job) => job.id));
    const completedIds = (completedQuery.data ?? []).map((job) => job.id);
    const settlements = completedIds.length ? await db.from("partner_settlements").select("jobId")
      .eq("workerId", worker.id).in("jobId", completedIds) : { data: [], error: null };
    if (settlements.error) throw settlements.error;
    const paid = new Set((settlements.data ?? []).map((row) => row.jobId));
    const transfers = completedIds.length ? await db.from('partner_payout_transfers').select('jobId,status')
      .eq('environment', 'production').eq('status', 'REVERSED').in('jobId', completedIds) : { data: [], error: null };
    if (transfers.error) throw transfers.error;
    const reversed = new Set((transfers.data ?? []).map(row => row.jobId));

    const requests = requestPage.rows.map(job => jobDto(job, null, null, false, rates(job.id, false)));

    const active: unknown[] = [];
    const completed: unknown[] = [];

    for (const job of assignedRows.slice(0, 50)) {
      const assignment = workerAssignment(job.assignment, worker.id);
      const dto = jobDto(job, job.customer, assignment, false, rates(job.id, true));
      if (dto.status === "COMPLETED") completed.push(dto);
      else if (dto.status !== "REJECTED") active.push(jobDto(job, job.customer, assignment, true,
        rates(job.id, true), addressById.get(jobAddressId(job))));
    }

    const completedRows = completedQuery.data ?? [];
    for (const job of completedRows.slice(0, 50)) {
      const assignment = workerAssignment(job.assignment, worker.id);
      completed.push({ ...jobDto(job, null, assignment, false, rates(job.id, true)),
        settlementStatus: reversed.has(job.id) ? "Reconciliation required" : paid.has(job.id) ? "Recorded paid" : rates(job.id, true) === null ? "Reconciliation required" : "Not settled" });
    }
    return json({ requests, active, upcoming: [], completed,
      nextActiveOffset: assignedRows.length > 50 ? activeOffset + 50 : null,
      nextRequestOffset: requestedJobId === null ? requestPage.nextOffset : null,
      nextCompletedOffset: completedRows.length > 50 ? completedOffset + 50 : null });
  } catch (cause) {
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Jobs request failed", 500);
  }
});
