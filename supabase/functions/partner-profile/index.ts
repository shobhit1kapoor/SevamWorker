import { AuthError, error, handleOptions, json, normaliseStringArray, partnerContext, readJson } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    const { db, sevamUser, worker } = await partnerContext(request);

    if (request.method === "PUT") {
      const body = await readJson(request);
      const now = new Date().toISOString();
      const name = String(body.name ?? sevamUser.name ?? "");
      const phone = String(body.phone ?? sevamUser.phone ?? "");
      const profile = body.profile as Record<string, unknown> | undefined;
      const kyc = body.kyc as Record<string, unknown> | undefined;
      const workSetup = body.workSetup as Record<string, unknown> | undefined;
      const payout = body.payout as Record<string, unknown> | undefined;
      const skills = normaliseStringArray(body.skills ?? workSetup?.skills ?? worker.skills);
      const requestedApprovalStatus = String(body.approvalStatus ?? worker.approvalStatus ?? "NOT_SUBMITTED");
      const approvalStatus = worker.approvalStatus === "APPROVED"
        ? "APPROVED"
        : requestedApprovalStatus === "UNDER_REVIEW"
          ? "UNDER_REVIEW"
          : String(worker.approvalStatus ?? "NOT_SUBMITTED");
      const kycStatus = String(kyc?.status ?? worker.kycStatus ?? "NOT_STARTED");
      const payoutAdded = Boolean(payout?.added) || Boolean(String(payout?.upiId ?? "")) || Boolean(String(payout?.bankAccountLast4 ?? ""));
      const approved = worker.isApproved === true || approvalStatus === "APPROVED";

      await db.from("users")
        .update({ name, phone, userType: "WORKER", updatedAt: now })
        .eq("id", sevamUser.id);

      const workerUpdate = {
        skills,
        isOnline: approved ? Boolean(body.isOnline ?? worker.isOnline) : false,
        primaryCategory: String(profile?.category ?? body.primaryCategory ?? worker.primaryCategory ?? ""),
        city: String(profile?.city ?? worker.city ?? ""),
        area: String(profile?.area ?? worker.area ?? ""),
        availability: String(workSetup?.availability ?? worker.availability ?? ""),
        kycStatus,
        approvalStatus,
        payoutStatus: payoutAdded ? "ADDED" : worker.payoutStatus,
        isApproved: approved,
        submittedForReviewAt: approvalStatus === "UNDER_REVIEW" ? now : worker.submittedForReviewAt,
        profileCompletedAt: worker.profileCompletedAt ?? now,
        updatedAt: now,
      };

      const updatedWorker = await db.from("worker_profiles")
        .update(workerUpdate)
        .eq("id", worker.id)
        .select("*")
        .single();
      if (updatedWorker.error) throw updatedWorker.error;

      await db.from("worker_services").delete().eq("workerId", worker.id);
      if (skills.length) {
        await db.from("worker_services").insert(skills.map((skillName) => ({
          workerId: worker.id,
          categoryName: String(profile?.category ?? body.primaryCategory ?? "Other"),
          skillName,
          serviceName: skillName,
          updatedAt: now,
        })));
      }

      if (kyc) {
        await db.from("worker_kyc_documents").upsert({
          workerId: worker.id,
          idType: String(kyc.idType ?? "Aadhaar"),
          status: kycStatus,
          submittedAt: kycStatus === "SUBMITTED" || kycStatus === "UNDER_REVIEW" ? now : null,
          updatedAt: now,
        }, { onConflict: "workerId" });
      }

      if (payoutAdded) {
        await db.from("worker_payout_accounts").upsert({
          workerId: worker.id,
          type: String(payout.upiId ?? "") ? "UPI" : "BANK",
          upiId: String(payout.upiId ?? ""),
          accountLast4: String(payout.bankAccountLast4 ?? ""),
          updatedAt: now,
        }, { onConflict: "workerId" });
      }
    }

    const latest = await partnerContext(request);
    return json({ user: latest.sevamUser, partner: latest.worker });
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Profile request failed", 500);
  }
});
