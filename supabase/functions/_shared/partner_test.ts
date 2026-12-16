import { formatJobAddress, jobAddressId, jobDto, normalizePartnerSupportCategory, workerAssignment } from "./partner.ts";
import { isWorkerEligibleForJob, jobCategoriesByType, wantsInboxPush, wantsNewJobPush } from "./partner_push.ts";
import { verifiedE164Phone } from "./partner.ts";
import { BodyTooLargeError, readBoundedBody } from "./bounded_body.ts";
import { readJson, requestBodyError } from "./partner.ts";

Deno.test("job payout display uses the booked price in every state", () => {
  for (const status of ["PENDING", "ACCEPTED", "IN_PROGRESS", "COMPLETED"]) {
    const dto = jobDto({ id: "job", status, estimatedPrice: 500, finalPrice: 750 }, null, null, false, 8000);
    if (dto.customerPaid !== 750 || dto.estimatedEarning !== 600 || dto.sevamFee !== 150) {
      throw new Error(`Booked price mismatch for ${status}`);
    }
  }
  if (jobDto({ estimatedPrice: 500 }, null, null, false, 8000).estimatedEarning !== 400) {
    throw new Error("Estimated price fallback failed");
  }
});

Deno.test("cancellation notifications follow job update preferences", () => {
  if (!wantsInboxPush("release:123", {}) || wantsInboxPush("release:123", { jobUpdates: false })) {
    throw new Error("Cancellation notification preference ignored");
  }
});

Deno.test("additional services match only their own category", () => {
  const worker = { primaryCategory: "Plumber", city: "Pune", area: "Central", jobCity: "Pune", jobArea: "Central",
    workPreferences: { selectedSkills: ["Tap repair"], additionalServices: { Electrician: ["Wiring"] } } };
  if (!isWorkerEligibleForJob(worker, "ELECTRICAL", "Wiring")) throw new Error("Secondary service missing");
  if (isWorkerEligibleForJob(worker, "PLUMBING", "Wiring")) throw new Error("Cross-category match");
  if (isWorkerEligibleForJob(worker, "ELECTRICAL", "Fan install")) throw new Error("Unselected service matched");
});

Deno.test("customer AC_REPAIR enum maps to appliance services", () => {
  const worker = { primaryCategory: "Appliance Repair", city: "Pune", jobCity: "Pune",
    workPreferences: { selectedSkills: ["AC service"] } };
  if (!isWorkerEligibleForJob(worker, "AC_REPAIR", "AC Service & Repair")) throw new Error("AC job not matched");
  if (isWorkerEligibleForJob(worker, "AC_REPAIR", "RO repair")) throw new Error("Wrong skill matched");
});

Deno.test("assigned job addresses support snapshots and customer-owned references only", () => {
  const job = { customerId: "customer-1", addressId: "address-1" };
  const address = { userId: "customer-1", line1: " 12 Main Road ", city: "Pune", pincode: "411001" };
  if (jobAddressId(job) !== "address-1") throw new Error("Address ID missing");
  if (formatJobAddress(job, address) !== "12 Main Road, Pune, 411001") throw new Error("Address formatting failed");
  if (formatJobAddress(job, { ...address, userId: "other" }) !== "") throw new Error("Foreign address exposed");
  if (formatJobAddress({ ...job, address: { line1: "Flat 2", city: "Pune" } }, address) !== "Flat 2, Pune") {
    throw new Error("Snapshot not preferred");
  }
  if (jobDto(job, null, null, false, null, address).fullAddress.includes("Main Road")) {
    throw new Error("Unassigned address exposed");
  }
});

Deno.test("JSON input is bounded and must be an object", async () => {
  const request = (body: string) => new Request("https://example.test", { method: "POST", body });
  if ((await readJson(request('{"ok":true}'))).ok !== true) throw new Error("Valid JSON rejected");
  for (const [body, status] of [["{", 400], ["null", 400], ["[]", 400], ["x".repeat(65537), 413]] as const) {
    try {
      await readJson(request(body));
      throw new Error("Invalid body accepted");
    } catch (cause) {
      if (requestBodyError(cause)?.status !== status) throw cause;
    }
  }
});

Deno.test("bounded uploads reject declared and streamed oversized bodies", async () => {
  const declared = new Request("https://example.test", {
    method: "POST", headers: { "content-length": "5" }, body: "12345",
  });
  const streamed = new Request("https://example.test", { method: "POST", body: "12345" });
  for (const request of [declared, streamed]) {
    try {
      await readBoundedBody(request, 4);
      throw new Error("Oversized request accepted");
    } catch (cause) {
      if (!(cause instanceof BodyTooLargeError)) throw cause;
    }
  }
  const bytes = await readBoundedBody(new Request("https://example.test", { method: "POST", body: "1234" }), 4);
  if (new TextDecoder().decode(bytes) !== "1234") throw new Error("Boundary-sized upload changed");
});

Deno.test("job status uses only the requesting worker's assignment", () => {
  const rows = [
    { workerId: "previous", workerStatus: "COMPLETED" },
    { workerId: "current", workerStatus: "ARRIVED" },
  ];
  if (workerAssignment(rows, "current")?.workerStatus !== "ARRIVED") throw new Error("Wrong assignment selected");
  if (workerAssignment(rows, "missing") !== null) throw new Error("Unrelated assignment exposed");
  if (workerAssignment(rows[1], "current")?.workerStatus !== "ARRIVED") throw new Error("Single assignment not handled");
  if (workerAssignment(null, "current") !== null) throw new Error("Missing assignment not handled");
});

Deno.test("completed job amounts use the final price and include completion time", () => {
  const dto = jobDto({
    id: "job-3", status: "COMPLETED", estimatedPrice: 500, finalPrice: 750,
    completedAt: "2026-12-15T09:00:00Z",
  }, null, null, false, 8000);
  if (dto.customerPaid !== 750 || dto.estimatedEarning + dto.sevamFee !== 750) {
    throw new Error("Completed job used the estimated price");
  }
  if (dto.completedAt !== "2026-12-15T09:00:00Z") throw new Error("Completion time missing");
});

Deno.test("partner support categories map common labels to supported categories", () => {
  if (normalizePartnerSupportCategory("Help & Support") !== "GENERAL") throw new Error("Help label was not normalized");
  if (normalizePartnerSupportCategory("payout") !== "PAYMENT") throw new Error("Payout label was not normalized");
  if (normalizePartnerSupportCategory("job issue") !== "JOB") throw new Error("Job issue label was not normalized");
  if (normalizePartnerSupportCategory("not-a-real-category") !== null) throw new Error("Unsupported category was accepted");
});

Deno.test("unaccepted jobs do not reveal customer identity or exact address", () => {
  const dto = jobDto(
    { id: "job-1", type: "PLUMBING", address: "12 Private Street, Flat 8", status: "PENDING" },
    { name: "Amit Sharma", phone: "+919000000001" },
  );

  if (dto.customerName !== "Customer") throw new Error("Customer name leaked before acceptance");
  if (dto.customerPhone !== "") throw new Error("Customer phone leaked before acceptance");
  if (dto.fullAddress !== "Full address available after accepting") throw new Error("Exact address leaked before acceptance");
  if (dto.customerArea.includes("Private Street")) throw new Error("Street address leaked before acceptance");
});

Deno.test("active assigned jobs reveal contact details for coordination", () => {
  const dto = jobDto(
    { id: "job-2", type: "PLUMBING", address: "12 Private Street, Flat 8", status: "ACCEPTED" },
    { name: "Amit Sharma", phone: "+919000000001" },
    null,
    true,
  );

  if (dto.customerName !== "Amit Sharma") throw new Error("Active job customer name missing");
  if (dto.customerPhone !== "+919000000001") throw new Error("Active job customer phone missing");
  if (dto.fullAddress !== "12 Private Street, Flat 8") throw new Error("Active job exact address missing");
});

Deno.test("push routing maps supported job types to the right partner category", () => {
  if (jobCategoriesByType.PLUMBING?.[0] !== "Plumber") throw new Error("Plumbing category mapping missing");
  if (jobCategoriesByType.COOKING?.[0] !== "House Cooking") throw new Error("Cooking category mapping missing");
  if (jobCategoriesByJobTypeForTest("APPLIANCE_REPAIR") !== "Appliance Repair") throw new Error("Appliance category mapping missing");
});

Deno.test("new-job push requires city, service-area, and enabled preference match", () => {
  const worker = {
    city: "Gurugram",
    area: "Sector 45",
    jobCity: "Gurugram",
    jobArea: "Sector 45",
    notificationPreferences: { jobRequests: true },
  };
  if (!wantsNewJobPush(worker)) throw new Error("Matching worker was excluded");
  if (wantsNewJobPush({ ...worker, city: "Delhi" })) throw new Error("Cross-city worker was included");
  if (wantsNewJobPush({ ...worker, jobArea: "Sector 56" })) throw new Error("Out-of-area worker was included");
  if (wantsNewJobPush({ ...worker, notificationPreferences: { jobRequests: false } })) throw new Error("Opted-out worker was included");
  if (!wantsNewJobPush({ city: "Gurugram", area: "Gurugram", jobArea: "Sector 45", workPreferences: { serviceArea: "Sector 45, Gurugram" } })) {
    throw new Error("Saved service area was not used when the job city is missing");
  }
});

Deno.test("location matching preserves Indian-language names and rejects empty locations", () => {
  const worker = { city: "दिल्ली", area: "करोल बाग", jobCity: "दिल्ली", jobArea: "करोल बाग" };
  if (!wantsNewJobPush(worker)) throw new Error("Matching Hindi location was excluded");
  if (wantsNewJobPush({ ...worker, jobCity: "मुंबई" })) throw new Error("Different city matched");
  if (wantsNewJobPush({ city: "", jobCity: "!!!" })) throw new Error("Empty location matched");
});

Deno.test("job eligibility requires matching partner category and service area", () => {
  const worker = {
    primaryCategory: "Plumber",
    city: "Gurugram",
    area: "Sector 45",
    jobCity: "Gurugram",
    jobArea: "Sector 45",
  };
  const workerWithServices = { ...worker, workPreferences: { selectedSkills: ["Tap repair", "Leak repair"] } };
  if (isWorkerEligibleForJob(workerWithServices, "PLUMBING", "repair")) {
    throw new Error("Generic job name matched a specific skill");
  }
  if (isWorkerEligibleForJob({ ...worker, primaryCategory: "House Cooking",
    workPreferences: { selectedSkills: ["Vegetarian"] } }, "COOKING", "Non-vegetarian")) {
    throw new Error("Non-vegetarian job matched vegetarian skill");
  }
  if (!isWorkerEligibleForJob(workerWithServices, "PLUMBING", "Bathroom Tap Repair")) {
    throw new Error("Eligible plumbing service was excluded");
  }
  if (isWorkerEligibleForJob(worker, "ELECTRICAL")) throw new Error("Wrong-category worker was included");
  if (isWorkerEligibleForJob({ ...workerWithServices, jobCity: "Delhi" }, "PLUMBING", "Tap repair")) {
    throw new Error("Out-of-city worker was included");
  }
  if (isWorkerEligibleForJob({ ...workerWithServices, jobArea: "Sector 56" }, "PLUMBING", "Tap repair")) {
    throw new Error("Out-of-area worker was included");
  }
  if (isWorkerEligibleForJob({ ...workerWithServices, jobCity: "", jobArea: "" }, "PLUMBING", "Tap repair")) {
    throw new Error("Job without location was included");
  }
  if (isWorkerEligibleForJob(workerWithServices, "PLUMBING", "Toilet repair")) {
    throw new Error("Unselected plumbing service was included");
  }
});

Deno.test("opting out of push does not hide eligible jobs", () => {
  const worker = {
    primaryCategory: "Plumber",
    city: "Gurugram",
    area: "Sector 45",
    jobCity: "Gurugram",
    jobArea: "Sector 45",
    notificationPreferences: { jobRequests: false },
  };
  if (!isWorkerEligibleForJob({ ...worker, workPreferences: { selectedSkills: ["Tap repair"] } }, "PLUMBING", "Tap repair")) throw new Error("Eligible job was hidden");
  if (wantsNewJobPush(worker)) throw new Error("Opted-out worker received a push");
});

Deno.test("jobs require a named service and a selected worker skill", () => {
  const worker = { primaryCategory: "Plumber", city: "Gurugram", jobCity: "Gurugram" };
  if (isWorkerEligibleForJob(worker, "PLUMBING", "Tap repair")) throw new Error("Worker without skills was included");
  if (isWorkerEligibleForJob({ ...worker, workPreferences: { selectedSkills: ["Tap repair"] } }, "PLUMBING")) {
    throw new Error("Unnamed service was included");
  }
});

function jobCategoriesByJobTypeForTest(type: string): string | undefined {
  return jobCategoriesByType[type]?.[0];
}
Deno.test("inbox push respects current preferences and defaults to no promotions", () => {
  if (!wantsInboxPush("review:1", {}) || wantsInboxPush("announcement:1", {})) throw new Error("Incorrect defaults");
  if (wantsInboxPush("settlement:1", { earnings: false })) throw new Error("Earnings opt-out ignored");
  if (!wantsInboxPush("announcement:1", { promotions: true })) throw new Error("Promotion opt-in ignored");
  if (wantsInboxPush("unknown:1", { accountUpdates: true })) throw new Error("Unknown event allowed");
});
Deno.test("verified Auth phone formatting accepts Supabase's digit-only representation", () => {
  if (verifiedE164Phone("919800000001") !== "+919800000001") throw new Error("Missing prefix");
  if (verifiedE164Phone("+919800000001") !== "+919800000001") throw new Error("Duplicate prefix");
  for (const invalid of [null, "09800", "91 9800000001", "+0123456789"]) {
    if (verifiedE164Phone(invalid) !== null) throw new Error("Invalid phone accepted");
  }
});
