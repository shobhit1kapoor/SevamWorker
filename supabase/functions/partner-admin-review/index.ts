import { partnerAccessError, error, handleOptions, json, readJson, requestBodyError, requireUser, serviceClient } from "../_shared/partner.ts";
import { cashfreeRequest, TransferNotFound, type CashfreeEnvironment } from "../_shared/cashfree.ts";
import { decryptBank } from "../_shared/partner_bank.ts";
import { transferFromSnapshot, type TransferSnapshot } from "../_shared/cashfree_destination.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "GET" && request.method !== "POST") return error("Method not allowed", 405);
    const user = await requireUser(request);
    const db = serviceClient();
    const admin = await db.from("partner_admins").select("role").eq("userId", user.id).maybeSingle();
    if (admin.error) throw admin.error;
    if (!admin.data) return error("Admin access required", 403);

    const action = new URL(request.url).searchParams.get("action");
    if (action === "commission") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method === "GET") {
        const policy = await db.from("partner_earning_policy").select("worker_basis_points").eq("singleton", true).maybeSingle();
        if (policy.error) return error("Could not load commission", 500);
        return json({ basisPoints: policy.data?.worker_basis_points ?? null });
      }
      const body = await readJson(request);
      if (body.confirm !== true || !Number.isSafeInteger(body.basisPoints) || typeof body.reason !== "string") return error("Invalid commission", 422);
      const result = await db.rpc("partner_set_commission", { p_admin: user.id, p_basis_points: body.basisPoints, p_reason: body.reason });
      if (result.error) return error("Invalid commission or permission denied", 422);
      return json({ ok: true });
    }
    if (action === "rates") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method === "GET") {
        const [catalog, rates] = await Promise.all([db.rpc("partner_rate_catalog"),
          db.from("partner_service_rates").select("job_type,service_name,amount_inr")]);
        if (catalog.error || rates.error) return error("Could not load rates", 500);
        return json({ rates: (catalog.data ?? []).map((row: { job_type: string; service_name: string }) => ({
          ...row, amount_inr: (rates.data ?? []).find(r => r.job_type === row.job_type && r.service_name === row.service_name)?.amount_inr ?? null,
        })) });
      }
      const body = await readJson(request);
      if (body.confirm !== true || !Number.isSafeInteger(body.amount) || typeof body.reason !== "string") return error("Invalid rate", 422);
      const result = await db.rpc("partner_set_service_rate", { p_admin: user.id, p_type: String(body.type ?? ""),
        p_service: String(body.service ?? ""), p_amount: body.amount, p_reason: body.reason });
      if (result.error) return error("Invalid rate or permission denied", 422);
      return json({ ok: true });
    }
    if (action === "bank-details") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method !== "POST") return error("Method not allowed", 405);
      const body = await readJson(request);
      if (body.confirm !== true || !body.workerId || !body.reference) return error("Confirmation required", 422);
      const account = await db.from("worker_payout_accounts")
        .select("bankCiphertext,bankReference,bankName,accountHolderName,ifsc")
        .eq("workerId", String(body.workerId)).eq("type", "BANK").eq("bankReference", String(body.reference)).maybeSingle();
      if (account.error) throw account.error;
      if (!account.data?.bankCiphertext) return error("Destination changed", 409);
      const key = Deno.env.get("PARTNER_BANK_ENCRYPTION_KEY");
      if (!key) return error("Bank details unavailable", 503);
      const number = await decryptBank(account.data.bankCiphertext, key);
      const audit = await db.from("partner_bank_access_audit").insert({
        workerId: String(body.workerId), reference: String(body.reference), accessedBy: user.id,
      });
      if (audit.error) throw audit.error;
      return json({ accountNumber: number, bankName: account.data.bankName, holder: account.data.accountHolderName, ifsc: account.data.ifsc });
    }
    if (action === "verify-bank") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method !== "POST") return error("Method not allowed", 405);
      const body = await readJson(request);
      if (body.confirm !== true || !body.workerId || !body.reference) return error("Verification required", 422);
      const result = await db.rpc("partner_verify_bank_payout", {
        p_admin: user.id, p_worker: String(body.workerId), p_reference: String(body.reference),
      });
      if (result.error) return error("Destination changed or verification failed", 409);
      return json({ ok: true });
    }
    if (action === 'verify-payout') {
      if (admin.data.role !== 'SUPER_ADMIN') return error('Super admin required', 403);
      if (request.method !== 'POST') return error('Method not allowed', 405);
      const body = await readJson(request);
      if (body.confirm !== true || !body.workerId || !body.vpa) return error('Verification required', 422);
      const result = await db.rpc('partner_verify_payout', { p_admin: user.id, p_worker: String(body.workerId), p_vpa: String(body.vpa) });
      if (result.error) return error('Destination changed or verification failed', 409);
      return json({ ok: true });
    }
    if (action === "cashfree") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method !== "POST") return error("Method not allowed", 405);
      const body = await readJson(request);
      const environment = Deno.env.get("CASHFREE_ENVIRONMENT");
      const clientId = Deno.env.get("CASHFREE_PAYOUT_CLIENT_ID");
      const secret = Deno.env.get("CASHFREE_PAYOUT_CLIENT_SECRET");
      if (!['sandbox', 'production'].includes(environment ?? '') || !clientId || !secret ||
        Deno.env.get("CASHFREE_PAYOUT_ENABLED") !== "true") return error("Cashfree payouts are not configured", 503);
      if (environment === 'production' && Deno.env.get('CASHFREE_PRODUCTION_CONFIRMED') !== 'true') {
        return error("Production payouts are not enabled", 503);
      }
      if (body.confirm !== true || !['initiate', 'reconcile'].includes(String(body.operation))) return error("Confirmation required", 422);
      const reserved = await db.rpc('partner_reserve_cashfree', { p_admin: user.id, p_job: String(body.jobId ?? ''), p_environment: environment, p_create: body.operation === 'initiate' });
      if (reserved.error || !reserved.data) return error("Could not reserve payout", 409);
      const transfer = reserved.data;
      if (transfer.status === 'SUCCESS' || transfer.status === 'FAILED' || transfer.status === 'REVERSED') {
        if (body.operation === 'initiate') return json({ status: transfer.status });
      }
      const worker = await db.from('worker_profiles').select('userId').eq('id', transfer.workerId).single();
      if (worker.error) throw worker.error;
      const person = await db.from('users').select('name').eq('id', worker.data.userId).single();
      if (person.error || !person.data?.name) return error('Beneficiary name required', 422);
      try {
        const details = await transferFromSnapshot(transfer as TransferSnapshot,
          String(transfer.bankHolder || person.data.name), Deno.env.get("PARTNER_BANK_ENCRYPTION_KEY"));
        // A retry first queries the existing ID; a pending or ambiguous transfer is never recreated.
        let status;
        try {
          status = await cashfreeRequest(environment as CashfreeEnvironment, clientId, secret, details, transfer.created === true);
        } catch (cause) {
          if (!(cause instanceof TransferNotFound) || body.operation !== 'initiate' || transfer.status !== 'RESERVED') throw cause;
          status = await cashfreeRequest(environment as CashfreeEnvironment, clientId, secret, details, true);
        }
        const applied = await db.rpc('partner_apply_cashfree_status', { p_transfer: details.transferId,
          p_status: status, p_amount: details.amount, p_vpa: details.vpa });
        if (applied.error) throw applied.error;
        return json({ status });
      } catch {
        return error('Transfer outcome unconfirmed. Reconcile the existing transfer before retrying.', 502);
      }
    }
    if (action === "announcements") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method === "GET") {
        const rows = await db.from("partner_announcements").select("id,title,body,publishedAt")
          .order("publishedAt", { ascending: false }).limit(50);
        if (rows.error) throw rows.error;
        return json({ announcements: rows.data ?? [] });
      }
      const body = await readJson(request);
      if (body.confirm !== true) return error("Confirmation required", 422);
      const published = await db.rpc("partner_publish_announcement", {
        p_admin: user.id, p_title: String(body.title ?? ""), p_body: String(body.body ?? ""),
      });
      if (published.error) return error("Could not publish announcement", 422);
      return json({ id: published.data }, 201);
    }
    if (action === "purge") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method !== "POST") return error("Method not allowed", 405);
      const body = await readJson(request);
      if (body.confirm !== true) return error("Confirmation required", 422);
      const result = await db.rpc("partner_purge_closed_worker", {
        p_admin: user.id, p_worker: String(body.workerId ?? ""), p_confirm: true,
      });
      if (result.error) return error("Purge requires a reviewed closure and no active jobs or unsettled earnings", 409);
      return json({ ok: true });
    }
    if (action === "settlements") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method === "GET") {
        const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
        if (!/^\d{1,8}$/.test(rawOffset) || Number(rawOffset) > 10000000) return error("Invalid settlement offset", 422);
        const offset = Number(rawOffset);
        const pending = await db.rpc("partner_pending_settlements_page", { p_offset: offset });
        if (pending.error) throw pending.error;
        const rows = (pending.data ?? []).slice(0, 100);
        const ids = [...new Set(rows.map((row: { workerId: string }) => row.workerId))];
        const accounts = ids.length ? await db.from('worker_payout_accounts').select('workerId,type,upiId,isVerified,bankReference,bankName,accountLast4,ifsc')
          .in('workerId', ids) : { data: [], error: null };
        if (accounts.error) throw accounts.error;
        return json({ earnings: rows.map((row: { workerId: string }) => ({ ...row,
          payout: accounts.data?.find(account => account.workerId === row.workerId) ?? null })),
          nextOffset: (pending.data ?? []).length > 100 ? offset + 100 : null });
      }
      const body = await readJson(request);
      if (body.verified !== true || typeof body.amount !== "number" || !Number.isFinite(body.amount)) {
        return error("Verified amount required", 422);
      }
      const result = await db.rpc("partner_admin_record_settlement", {
        p_admin: user.id, p_job: String(body.jobId ?? ""), p_provider: String(body.provider ?? ""),
        p_reference: String(body.reference ?? ""), p_amount: body.amount,
      });
      if (result.error) return error("Could not record settlement", 422);
      return json({ ok: true });
    }
    if (action === "closures") {
      if (admin.data.role !== "SUPER_ADMIN") return error("Super admin required", 403);
      if (request.method === "GET") {
        const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
        if (!/^\d{1,8}$/.test(rawOffset) || Number(rawOffset) > 10000000) return error("Invalid closure offset", 422);
        const offset = Number(rawOffset);
        const queue = await db.from("partner_closure_requests").select("workerId,status,requestedAt")
          .in("status", ["REQUESTED", "REVIEWED"]).is("purgedAt", null).order("requestedAt")
          .order("workerId").range(offset, offset + 100);
        if (queue.error) throw queue.error;
        const rows = (queue.data ?? []).slice(0, 100);
        const ids = rows.map((row) => row.workerId);
        const workers = ids.length ? await db.from("worker_profiles").select("id,userId").in("id", ids) : { data: [], error: null };
        if (workers.error) throw workers.error;
        const userIds = (workers.data ?? []).map((row) => row.userId);
        const users = userIds.length ? await db.from("users").select("id,name").in("id", userIds) : { data: [], error: null };
        if (users.error) throw users.error;
        return json({ closures: rows.map((row) => ({
          ...row, name: users.data?.find((u) => u.id === workers.data?.find((w) => w.id === row.workerId)?.userId)?.name ?? "Partner",
        })), nextOffset: (queue.data ?? []).length > 100 ? offset + 100 : null });
      }
      const body = await readJson(request);
      const result = await db.rpc("partner_review_closure", {
        p_admin: user.id, p_worker: String(body.workerId ?? ""), p_reason: String(body.reason ?? ""),
      });
      if (result.error) return error("Could not review closure request", 422);
      return json({ ok: true });
    }

    if (request.method === "GET") {
      const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
      if (!/^\d{1,8}$/.test(rawOffset) || Number(rawOffset) > 10000000) return error("Invalid review offset", 422);
      const offset = Number(rawOffset);
      const workersResult = await db.from("worker_profiles")
        .select("id,userId,primaryCategory,city,area,skills,workPreferences,kycStatus,approvalStatus,submittedForReviewAt")
        .eq("approvalStatus", "UNDER_REVIEW")
        .order("submittedForReviewAt", { ascending: true })
        .order("id", { ascending: true }).range(offset, offset + 100);
      if (workersResult.error) throw workersResult.error;
      const workers = (workersResult.data ?? []).slice(0, 100);
      const nextOffset = (workersResult.data ?? []).length > 100 ? offset + 100 : null;
      if (!workers.length) return json({ workers: [], nextOffset });

      const workerIds = workers.map((worker) => worker.id);
      const userIds = workers.map((worker) => worker.userId);
      const [usersResult, documentsResult, payoutResult] = await Promise.all([
        db.from("users").select("id,name,phone").in("id", userIds),
        db.from("worker_kyc_documents").select("workerId,idType,governmentIdUrl,selfieUrl,addressProofUrl,status").in("workerId", workerIds),
        db.from("worker_payout_accounts").select("workerId,type,upiId,bankName,accountLast4,ifsc").in("workerId", workerIds),
      ]);
      if (usersResult.error) throw usersResult.error;
      if (documentsResult.error) throw documentsResult.error;
      if (payoutResult.error) throw payoutResult.error;

      const users = new Map((usersResult.data ?? []).map((row) => [row.id, row]));
      const documents = new Map((documentsResult.data ?? []).map((row) => [row.workerId, row]));
      const payouts = new Map((payoutResult.data ?? []).map((row) => [row.workerId, row]));
      const result = await Promise.all(workers.map(async (worker) => {
        const docs = documents.get(worker.id);
        const signed = await Promise.all([
          signDocument(db, docs?.governmentIdUrl),
          signDocument(db, docs?.selfieUrl),
          signDocument(db, docs?.addressProofUrl),
        ]);
        return {
          ...worker,
          skills: [
            ...(Array.isArray(worker.workPreferences?.selectedSkills) ? worker.workPreferences.selectedSkills : worker.skills ?? []),
            ...Object.entries(worker.workPreferences?.additionalServices ?? {}).flatMap(([category, skills]) =>
              Array.isArray(skills) ? skills.map(skill => category + ": " + String(skill)) : []),
          ],
          user: users.get(worker.userId) ?? null,
          payout: payouts.get(worker.id) ?? null,
          kyc: docs ? {
            idType: docs.idType,
            status: docs.status,
            governmentIdUrl: signed[0],
            selfieUrl: signed[1],
            addressProofUrl: signed[2],
          } : null,
        };
      }));
      return json({ workers: result, nextOffset });
    }

    const body = await readJson(request);
    const workerId = String(body.workerId ?? "").trim();
    const decision = String(body.decision ?? "").toUpperCase();
    const reason = String(body.reason ?? "").trim();
    if (!workerId || !["APPROVED", "REJECTED"].includes(decision)) return error("Worker ID and a valid decision are required", 400);
    if (decision === "REJECTED" && !reason) return error("A rejection reason is required", 400);

    const reviewed = await db.rpc("partner_admin_review_worker", {
      p_admin_user_id: user.id,
      p_worker_id: workerId,
      p_decision: decision,
      p_reason: reason || null,
    });
    if (reviewed.error) {
      const message = reviewed.error.message ?? "Review failed";
      if (message.includes("Admin access")) return error("Admin access required", 403);
      if (message.includes("not found")) return error("Worker not found", 404);
      if (message.includes("not awaiting")) return error(message, 409);
      if (message.includes("incomplete") || message.includes("reason") || message.includes("decision")) return error(message, 422);
      throw reviewed.error;
    }
    return json({ review: reviewed.data });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    console.error("Partner admin review failed", cause);
    return error("Partner review request failed", 500);
  }
});

async function signDocument(db: ReturnType<typeof serviceClient>, path?: string | null): Promise<string | null> {
  if (!path) return null;
  const result = await db.storage.from("worker-kyc").createSignedUrl(path, 300);
  if (result.error) throw result.error;
  return result.data.signedUrl;
}
