import { AuthError, error, handleOptions, json, readJson, requireUser, serviceClient } from "../_shared/partner.ts";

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

    if (request.method === "GET") {
      const workersResult = await db.from("worker_profiles")
        .select("id,userId,primaryCategory,city,area,skills,workPreferences,kycStatus,approvalStatus,submittedForReviewAt")
        .eq("approvalStatus", "UNDER_REVIEW")
        .order("submittedForReviewAt", { ascending: true })
        .limit(100);
      if (workersResult.error) throw workersResult.error;
      const workers = workersResult.data ?? [];
      if (!workers.length) return json({ workers: [] });

      const workerIds = workers.map((worker) => worker.id);
      const userIds = workers.map((worker) => worker.userId);
      const [usersResult, documentsResult, payoutResult] = await Promise.all([
        db.from("users").select("id,name,phone").in("id", userIds),
        db.from("worker_kyc_documents").select("workerId,idType,governmentIdUrl,selfieUrl,addressProofUrl,status").in("workerId", workerIds),
        db.from("worker_payout_accounts").select("workerId,type,upiId").in("workerId", workerIds),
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
          skills: Array.isArray(worker.workPreferences?.selectedSkills)
            ? worker.workPreferences.selectedSkills
            : worker.skills,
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
      return json({ workers: result });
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
    if (cause instanceof AuthError) return error(cause.message, 401);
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
