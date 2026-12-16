// Run only against a disposable local Supabase stack with the shared fixture and migrations applied.
const url = Deno.env.get("LOCAL_SUPABASE_URL") ?? "";
const anon = Deno.env.get("LOCAL_SUPABASE_ANON_KEY") ?? "";

function assert(value: unknown, message: string): asserts value {
  if (!value) throw new Error(message);
}

Deno.test("local gateway: worker onboarding, access gates and support", async () => {
  const host = new URL(url);
  assert(host.protocol === "http:" && ["127.0.0.1", "localhost"].includes(host.hostname), "Local URL required");
  assert(anon, "Local anon key required");
  async function call(path: string, key: string, token: string, method = "GET", body?: unknown) {
    const response = await fetch(`${url}${path}`, {
      method,
      headers: { apikey: key, Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const data = await response.json().catch(() => null);
    return { status: response.status, data };
  }
  const phone = "+919800000001";
  const otp = await call("/auth/v1/otp", anon, anon, "POST", { phone });
  assert(otp.status === 200, `Local OTP request failed (${otp.status}): ${otp.data?.msg ?? ""}`);
  const signed = await call("/auth/v1/verify", anon, anon, "POST", { phone, token: "123456", type: "sms" });
  assert(signed.status === 200 && signed.data?.access_token, `Local sign-in failed (${signed.status}): ${signed.data?.msg ?? signed.data?.error_description ?? ""}`);
  const token = signed.data.access_token;
  const denied = await call("/functions/v1/partner-profile", anon, anon);
  assert(denied.status === 401, `Anonymous profile should be denied (${denied.status})`);
  const profile = await call("/functions/v1/partner-profile", anon, token);
  assert(profile.status === 200 && profile.data?.partner?.id, `Profile bootstrap failed (${profile.status})`);
  assert(profile.data?.user?.phone === phone, "Verified phone was not normalized to E.164");
  const online = await call("/functions/v1/partner-profile", anon, token, "POST", { isOnline: true });
  assert(online.status === 403, `Unapproved worker went online (${online.status})`);
  const admin = await call("/functions/v1/partner-admin-review", anon, token);
  assert(admin.status === 403, `Worker accessed admin review (${admin.status})`);
  const badUpload = await fetch(`${url}/functions/v1/partner-kyc-upload`, {
    method: "POST",
    headers: { apikey: anon, Authorization: `Bearer ${token}`, "X-Kyc-Document-Type": "id", "X-File-Content-Type": "image/png" },
    body: "not an image",
  });
  assert(badUpload.status === 415, `Invalid KYC file accepted (${badUpload.status})`);
  for (const documentType of ["id", "selfie", "address"]) {
    const upload = await fetch(`${url}/functions/v1/partner-kyc-upload`, {
      method: "POST",
      headers: { apikey: anon, Authorization: `Bearer ${token}`, "X-Kyc-Document-Type": documentType, "X-File-Content-Type": "image/png" },
      body: new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    });
    assert(upload.status === 200, `KYC ${documentType} upload failed (${upload.status})`);
  }
  const submitted = await call("/functions/v1/partner-profile", anon, token, "PUT", {
    name: "Ramesh Kumar", onboardingStep: "ADMIN_REVIEW", approvalStatus: "UNDER_REVIEW",
    profile: { category: "Plumber", city: "Gurugram", area: "Sector 45" },
    skills: ["Tap repair"],
    workSetup: { experienceYears: 5, serviceArea: "Sector 45", availability: "Daytime",
      selectedSkills: ["Tap repair"], preferredWorkTypes: ["Instant jobs"] },
    kyc: { idType: "Aadhaar", status: "SUBMITTED" }, payout: { upiId: "ramesh@bank" },
  });
  assert(submitted.status === 200 && submitted.data?.partner?.approvalStatus === "UNDER_REVIEW",
    `Review submission failed (${submitted.status}): ${JSON.stringify(submitted.data)}`);
  const locked = await call("/functions/v1/partner-profile", anon, token, "PUT", { name: "Changed", profile: { category: "Plumber" } });
  assert(locked.status === 409, `Under-review profile was editable (${locked.status})`);
  const jobs = await call("/functions/v1/partner-jobs", anon, token);
  assert(jobs.status === 200 && Array.isArray(jobs.data?.requests) && !jobs.data.requests.length, `Jobs failed (${jobs.status}): ${JSON.stringify(jobs.data)}`);
  const earnings = await call("/functions/v1/partner-earnings", anon, token);
  assert(earnings.status === 200 && earnings.data?.summary, `Earnings failed (${earnings.status}): ${JSON.stringify(earnings.data)}`);
  const ticket = await call("/functions/v1/partner-support", anon, token, "POST", {
    category: "GENERAL", subject: "Local test ticket", description: "Disposable integration test",
  });
  assert(ticket.status === 201 && ticket.data?.ticket?.id, `Support failed (${ticket.status}): ${JSON.stringify(ticket.data)}`);
  const tickets = await call("/functions/v1/partner-support", anon, token);
  assert(tickets.status === 200 && tickets.data?.tickets?.some((item: { id: string }) => item.id === ticket.data.ticket.id), "Ticket not returned");
  const otherPhone = "+919800000002";
  const otherOtp = await call("/auth/v1/otp", anon, anon, "POST", { phone: otherPhone });
  assert(otherOtp.status === 200, "Second OTP request failed");
  const other = await call("/auth/v1/verify", anon, anon, "POST", { phone: otherPhone, token: "654321", type: "sms" });
  assert(other.status === 200 && other.data?.access_token, "Second OTP verification failed");
  const isolated = await call(`/functions/v1/partner-support?ticketId=${ticket.data.ticket.id}`, anon, other.data.access_token);
  assert(isolated.status === 404, `Other worker accessed support ticket (${isolated.status})`);
});
