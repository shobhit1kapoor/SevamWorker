import { partnerAccessError, error, handleOptions, json, normaliseStringArray, partnerContext, readJson, requestBodyError, verifiedE164Phone } from "../_shared/partner.ts";
import { partnerCatalog, validAdditionalServices, validPartnerSkills } from "../_shared/partner_catalog.ts";
import { encryptBank, validBankDetails } from "../_shared/partner_bank.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    const { db, user, sevamUser, worker } = await partnerContext(request);
    if (request.method === "PUT" || request.method === "POST") {
      const closure = await db.from("partner_closure_requests").select("status").eq("workerId", worker.id).maybeSingle();
      if (closure.error) throw closure.error;
      if (closure.data && ["REQUESTED", "REVIEWED"].includes(closure.data.status) &&
        new URL(request.url).searchParams.get("action") !== "closure") return error("Account closure is pending", 409);
    }

    if (request.method === "POST" && new URL(request.url).searchParams.get("action") === "closure") {
      const body = await readJson(request);
      if (body.confirm !== true) return error("Confirmation required", 422);
      const result = await db.rpc(body.cancel === true ? "partner_cancel_closure" : "partner_request_closure", { p_worker_id: worker.id });
      if (result.error) return error(result.error.message === "Complete active jobs before requesting closure"
        ? result.error.message : "Could not update closure request", 409);
      return json({ closure: result.data });
    }

    if (request.method === "POST") {
      const body = await readJson(request);
      if (body.notificationPreferences !== undefined) {
        const prefs = body.notificationPreferences as Record<string, unknown> | null;
        const keys = ["jobRequests", "jobUpdates", "earnings", "accountUpdates", "promotions"];
        if (!prefs || typeof prefs !== "object" || Array.isArray(prefs) ||
          Object.keys(prefs).length !== keys.length || keys.some((key) => typeof prefs[key] !== "boolean")) {
          return error("All notification preferences must be boolean", 422);
        }
        const saved = await db.from("worker_profiles").update({
          notificationPreferences: Object.fromEntries(keys.map((key) => [key, prefs[key]])),
          updatedAt: new Date().toISOString(),
        }).eq("id", worker.id).select("notificationPreferences").single();
        if (saved.error) throw saved.error;
        return json({ notificationPreferences: saved.data.notificationPreferences });
      }
      if (body.renewAvailability === true) {
        const now = new Date();
        const sessionEnd = Date.parse(String(worker.onlineSessionEndsAt ?? ""));
        if (!Number.isFinite(sessionEnd) || sessionEnd <= now.getTime()) return error("Availability expired. Go online again.", 409);
        const renewed = await db.from("worker_profiles").update({
          onlineUntil: new Date(Math.min(now.getTime() + 60 * 60_000, sessionEnd)).toISOString(),
        }).eq("id", worker.id).eq("isOnline", true).eq("isApproved", true)
          .eq("approvalStatus", "APPROVED").gt("onlineUntil", now.toISOString())
          .select("id").maybeSingle();
        if (renewed.error) throw renewed.error;
        if (!renewed.data) return error("Availability expired. Go online again.", 409);
        return json({ renewed: true });
      }
      if (typeof body.isOnline !== "boolean") return error("A boolean availability is required", 422);
      if (body.isOnline && (worker.isApproved !== true || worker.approvalStatus !== "APPROVED")) {
        return error("Admin approval is required before going online", 403);
      }
      let query = db.from("worker_profiles").update({
        isOnline: body.isOnline,
        onlineUntil: body.isOnline ? new Date(Date.now() + 60 * 60_000).toISOString() : null,
        onlineSessionEndsAt: body.isOnline ? new Date(Date.now() + 8 * 60 * 60_000).toISOString() : null,
        updatedAt: new Date().toISOString(),
      }).eq("id", worker.id);
      // Recheck approval at the write boundary in case review changed concurrently.
      if (body.isOnline) query = query.eq("isApproved", true).eq("approvalStatus", "APPROVED");
      const updated = await query.select("isOnline").maybeSingle();
      if (updated.error) throw updated.error;
      if (!updated.data) return error("Approval changed. Refresh your profile.", 409);
      return json({ isOnline: updated.data.isOnline });
    }
    if (request.method !== "GET" && request.method !== "PUT") return error("Method not allowed", 405);

    if (request.method === "PUT") {
      if (worker.approvalStatus === "UNDER_REVIEW") {
        return error("Your application is under review. Wait for the review decision before editing.", 409);
      }
      const body = await readJson(request);
      const now = new Date().toISOString();
      const name = String(body.name ?? sevamUser.name ?? "");
      if (worker.approvalStatus === "APPROVED" && name.trim() !== String(sevamUser.name ?? "").trim()) {
        return error("Contact support to change your verified name", 409);
      }
      const phone = verifiedE164Phone(user.phone) ?? "";
      const profile = body.profile as Record<string, unknown> | undefined;
      const kyc = body.kyc as Record<string, unknown> | undefined;
      const workSetup = body.workSetup as Record<string, unknown> | undefined;
      const existingWorkPreferences = (worker.workPreferences ?? {}) as Record<string, unknown>;
      const payout = body.payout as Record<string, unknown> | undefined;
      const requestedNotifications = body.notificationPreferences as Record<string, unknown> | undefined;
      const existingNotifications = (worker.notificationPreferences ?? {}) as Record<string, unknown>;
      const notificationPreferences = Object.fromEntries(
        ["jobRequests", "jobUpdates", "earnings", "accountUpdates", "promotions"].map((key) => [
          key,
          typeof requestedNotifications?.[key] === "boolean"
            ? requestedNotifications[key]
            : typeof existingNotifications[key] === "boolean"
              ? existingNotifications[key]
              : key !== "promotions",
        ]),
      );
      const skills = [...new Set(normaliseStringArray(body.skills ?? workSetup?.skills ?? worker.skills).map((skill) => skill.trim()).filter(Boolean))];
      const rawExperience = workSetup?.experienceYears;
      const experienceYears = rawExperience === undefined
        ? Number(existingWorkPreferences.experienceYears ?? 0)
        : Number(String(rawExperience).trim());
      if (!Number.isInteger(experienceYears) || experienceYears < 0 || experienceYears > 80) {
        return error("Experience must be a whole number between 0 and 80 years", 422);
      }
      const serviceArea = String(workSetup?.serviceArea ?? existingWorkPreferences.serviceArea ?? "").trim().slice(0, 300);
      const availability = String(workSetup?.availability ?? worker.availability ?? "").trim().slice(0, 160);
      const toolsAvailable = typeof workSetup?.toolsAvailable === "boolean"
        ? workSetup.toolsAvailable
        : existingWorkPreferences.toolsAvailable === true;
      const preferredWorkTypes = [...new Set(normaliseStringArray(
        workSetup?.preferredWorkTypes ?? existingWorkPreferences.preferredWorkTypes,
      ).map((value) => value.trim()).filter((value) => ["Instant jobs", "Scheduled jobs", "Daily work", "One-time work"].includes(value)))];
      const selectedSkills = [...new Set(normaliseStringArray(
        workSetup?.selectedSkills ?? workSetup?.skills ?? existingWorkPreferences.selectedSkills,
      ).map((value) => value.trim().slice(0, 100)).filter(Boolean))].slice(0, 50);
      const workPreferences = {
        experienceYears,
        toolsAvailable,
        serviceArea,
        preferredWorkTypes,
        selectedSkills,
      };
      const requestedCategory = String(profile?.category ?? body.primaryCategory ?? worker.primaryCategory ?? "").trim();
      const additionalServices = validAdditionalServices(
        workSetup?.additionalServices ?? existingWorkPreferences.additionalServices, requestedCategory);
      if (!additionalServices) return error("Choose supported additional services", 422);
      Object.assign(workPreferences, { additionalServices });
      if (requestedCategory && !Object.hasOwn(partnerCatalog, requestedCategory)) {
        return error("Choose a supported Sevam service category", 422);
      }
      if (selectedSkills.length && !validPartnerSkills(requestedCategory, selectedSkills)) {
        return error("Choose services from your selected category", 422);
      }
      if (worker.approvalStatus === "APPROVED" && requestedCategory !== String(worker.primaryCategory ?? "")) {
        return error("Changing your approved category requires admin review", 409);
      }
      const requestedApprovalStatus = String(body.approvalStatus ?? worker.approvalStatus ?? "NOT_SUBMITTED");
      const approvalStatus = worker.approvalStatus === "APPROVED"
        ? "APPROVED"
        : requestedApprovalStatus === "UNDER_REVIEW"
          ? "UNDER_REVIEW"
          : String(worker.approvalStatus ?? "NOT_SUBMITTED");
      const reviewedKycStatuses = ["UNDER_REVIEW", "VERIFIED"];
      const currentKycStatus = String(worker.kycStatus ?? "NOT_STARTED");
      const requestedKycStatus = String(kyc?.status ?? currentKycStatus);
      const upiId = String(payout?.upiId ?? "").trim();
      const bank = payout?.bank as Record<string, unknown> | undefined;
      let encryptedBank: Record<string, string> | null = null;
      if (bank) {
        if (!validBankDetails(bank)) return error("Enter valid bank details and IFSC", 422);
        const key = Deno.env.get("PARTNER_BANK_ENCRYPTION_KEY");
        if (!key) return error("Bank details are temporarily unavailable", 503);
        encryptedBank = { ciphertext: await encryptBank(String(bank.accountNumber), key),
          last4: String(bank.accountNumber).slice(-4), ifsc: String(bank.ifsc),
          holder: String(bank.holder).trim(), name: String(bank.bankName).trim() };
      }
      const existingPayout = await db.from("worker_payout_accounts").select("type,upiId,bankReference")
        .eq("workerId", worker.id).maybeSingle();
      if (existingPayout.error) throw existingPayout.error;
      const validUpi = /^[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]{1,}$/.test(upiId);
      const payoutAdded = Boolean(encryptedBank || validUpi || (!upiId && existingPayout.data?.type === "BANK" && existingPayout.data.bankReference));
      let submittedKycDocuments: Record<string, unknown> | null = null;
      if (requestedApprovalStatus === "UNDER_REVIEW" || requestedKycStatus === "SUBMITTED") {
        const documentsResult = await db.from("worker_kyc_documents")
          .select("governmentIdUrl,selfieUrl,addressProofUrl")
          .eq("workerId", worker.id)
          .maybeSingle();
        if (documentsResult.error) throw documentsResult.error;
        submittedKycDocuments = documentsResult.data;
        const hasAllDocuments = Boolean(
          submittedKycDocuments?.governmentIdUrl &&
            submittedKycDocuments?.selfieUrl &&
            submittedKycDocuments?.addressProofUrl
        );
        if (!hasAllDocuments) {
          return error("Upload your identity document, selfie, and address proof before submitting KYC", 422);
        }
        const hasCategory = Boolean(profile?.category ?? body.primaryCategory ?? worker.primaryCategory);
        const hasProfile = Boolean(name.trim() && String(profile?.city ?? worker.city ?? "").trim() && String(profile?.area ?? worker.area ?? "").trim());
        const hasExperience = rawExperience === undefined
          ? Number.isInteger(existingWorkPreferences.experienceYears) && experienceYears >= 0
          : String(rawExperience).trim() !== "";
        const hasWorkSetup = Boolean(hasExperience && serviceArea && availability && preferredWorkTypes.length && selectedSkills.length);
        if (requestedApprovalStatus === "UNDER_REVIEW" && (!hasProfile || !hasCategory || !skills.length || !payoutAdded || !hasWorkSetup)) {
          return error("Complete your profile, work preferences, KYC documents, services, and payout details before submitting for review", 422);
        }
      }
      const beginsReview = requestedApprovalStatus === "UNDER_REVIEW";
      const kycStatus = reviewedKycStatuses.includes(currentKycStatus)
        ? currentKycStatus
        : beginsReview && currentKycStatus === "SUBMITTED"
          ? "UNDER_REVIEW"
          : requestedKycStatus === "SUBMITTED" ? "SUBMITTED" : currentKycStatus;
      const approved = worker.isApproved === true || approvalStatus === "APPROVED";
      const requestedStep = String(body.onboardingStep ?? worker.onboardingStep ?? "BASIC_PROFILE");
      const validSteps = ["BASIC_PROFILE", "KYC", "SERVICE_CATEGORY", "WORK_SETUP", "PAYOUT", "ADMIN_REVIEW"];
      const onboardingStep = approved
        ? "APPROVED"
        : validSteps.includes(requestedStep) ? requestedStep : String(worker.onboardingStep ?? "BASIC_PROFILE");

      const profileSave = await db.rpc("partner_update_profile_atomic", {
        p_worker_id: worker.id,
        p_user_id: sevamUser.id,
        p_name: name,
        p_phone: phone,
        p_skills: skills,
        p_onboarding_step: onboardingStep,
        p_is_online: approved ? null : false,
        p_category: requestedCategory,
        p_city: String(profile?.city ?? worker.city ?? ""),
        p_area: String(profile?.area ?? worker.area ?? ""),
        p_availability: availability,
        p_work_preferences: workPreferences,
        p_kyc_status: kycStatus,
        p_approval_status: approvalStatus,
        p_payout_status: payoutAdded ? "ADDED" : worker.payoutStatus,
        p_notification_preferences: notificationPreferences,
        p_submitted_for_review_at: approvalStatus === "UNDER_REVIEW" ? worker.submittedForReviewAt ?? now : null,
        p_now: now,
        p_update_kyc: Boolean(kyc),
        p_kyc_id_type: String(kyc?.idType ?? "Aadhaar"),
        p_kyc_submitted_at: kycStatus === "SUBMITTED" || kycStatus === "UNDER_REVIEW" ? now : null,
        p_update_payout: validUpi && existingPayout.data?.upiId !== upiId,
        p_upi_id: upiId,
        p_bank: encryptedBank,
      });
      if (profileSave.error) {
        if (profileSave.error.message?.includes("Complete active jobs before changing service coverage")) {
          return error("Complete active jobs before changing service coverage", 409);
        }
        if (profileSave.error.message?.includes("locked during admin review")) {
          return error("Your application is under review. Wait for the review decision before editing.", 409);
        }
        throw profileSave.error;
      }
    }

    const latest = await partnerContext(request);
    const closure = await latest.db.from("partner_closure_requests").select("status").eq("workerId", latest.worker.id).maybeSingle();
    if (closure.error) throw closure.error;
    const kycResult = await latest.db.from("worker_kyc_documents")
      .select("idType,governmentIdUrl,selfieUrl,addressProofUrl")
      .eq("workerId", latest.worker.id)
      .maybeSingle();
    if (kycResult.error) throw kycResult.error;
    const kycDocuments = kycResult.data;
    const payoutResult = await latest.db.from("worker_payout_accounts")
      .select("type,upiId,bankName,accountHolderName,accountLast4,ifsc,isVerified")
      .eq("workerId", latest.worker.id)
      .maybeSingle();
    if (payoutResult.error) throw payoutResult.error;
    return json({
      user: latest.sevamUser,
      closureStatus: closure.data?.status ?? null,
      partner: { ...latest.worker, isOnline: latest.worker.isOnline === true &&
        Date.parse(String(latest.worker.onlineUntil ?? "")) > Date.now() },
      kycDocuments: kycDocuments ? {
        idType: kycDocuments.idType,
        governmentIdUploaded: Boolean(kycDocuments.governmentIdUrl),
        selfieUploaded: Boolean(kycDocuments.selfieUrl),
        addressProofUploaded: Boolean(kycDocuments.addressProofUrl),
      } : null,
      payout: payoutResult.data ? {
        type: payoutResult.data.type,
        upiId: payoutResult.data.upiId,
        bankName: payoutResult.data.bankName, holder: payoutResult.data.accountHolderName,
        last4: payoutResult.data.accountLast4, ifsc: payoutResult.data.ifsc, verified: payoutResult.data.isVerified,
        added: Boolean(payoutResult.data.upiId || payoutResult.data.type === "BANK" && payoutResult.data.accountLast4),
      } : null,
    });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Profile request failed", 500);
  }
});
