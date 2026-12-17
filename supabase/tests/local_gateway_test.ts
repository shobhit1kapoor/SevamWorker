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
  // Only the disposable local stack supplies this key; never use a hosted project.
  const service = Deno.env.get("LOCAL_SUPABASE_SERVICE_KEY") ?? "";
  assert(service, "Local service key required");
  async function call(path: string, key: string, token: string, method = "GET", body?: unknown) {
    const response = await fetch(`${url}${path}`, {
      method,
      headers: {
        apikey: key,
        ...(!(path.startsWith("/auth/v1/") && token === anon) ? { Authorization: `Bearer ${token}` } : {}),
        "Content-Type": "application/json",
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    const data = await response.json().catch(() => null);
    return { status: response.status, data };
  }
  // Exercise the legacy customer bridge without sending any SMS.
  const bridgeAccount = await call("/rest/v1/users", service, service, "POST", {
    id: "legacy-bridge-customer", phone: "+919811111111", userType: "CUSTOMER",
  });
  assert(bridgeAccount.status === 201, "Legacy customer fixture failed");
  const bridgeBody = JSON.stringify({ customerId: "legacy-bridge-customer", jobId: "missing-job", kind: "START" });
  const timestamp = String(Math.floor(Date.now() / 1000));
  const bridgeKey = await crypto.subtle.importKey("raw",
    new TextEncoder().encode("local-disposable-customer-bridge-test-secret"),
    { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const signature = new Uint8Array(await crypto.subtle.sign("HMAC", bridgeKey,
    new TextEncoder().encode(`customer-job-otp\n${timestamp}\n${bridgeBody}`)));
  const hex = [...signature].map(byte => byte.toString(16).padStart(2, "0")).join("");
  async function bridge(body: string, sig: string) {
    const response = await fetch(`${url}/functions/v1/customer-job-otp`, {
      method: "POST", headers: { apikey: anon, "Content-Type": "application/json",
        "x-sevam-timestamp": timestamp, "x-sevam-signature": sig }, body,
    });
    return response.status;
  }
  assert(await bridge(bridgeBody, "0".repeat(64)) === 401, "Invalid bridge signature accepted");
  assert(await bridge(bridgeBody + " ", hex) === 401, "Modified bridge body accepted");
  assert(await bridge(bridgeBody, hex) === 422, "Missing job was not rejected after bridge authentication");
  await call("/rest/v1/users?id=eq.legacy-bridge-customer", service, service, "PATCH", { bannedAt: new Date().toISOString() });
  assert(await bridge(bridgeBody, hex) === 403, "Suspended customer used bridge");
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
  const adminDenied = await call("/functions/v1/partner-admin-review", anon, token);
  assert(adminDenied.status === 403, `Worker accessed admin review (${adminDenied.status})`);
  const noNotice = await fetch(`${url}/functions/v1/partner-kyc-upload`, {
    method: "POST", headers: { apikey: anon, Authorization: `Bearer ${token}` }, body: "not an image",
  });
  assert(noNotice.status === 422, `KYC upload without acknowledgement accepted (${noNotice.status})`);
  const badUpload = await fetch(`${url}/functions/v1/partner-kyc-upload`, {
    method: "POST",
    headers: { apikey: anon, Authorization: `Bearer ${token}`, "X-Kyc-Notice-Version": "2026-12-v1", "X-Kyc-Document-Type": "id", "X-File-Content-Type": "image/png" },
    body: "not an image",
  });
  assert(badUpload.status === 415, `Invalid KYC file accepted (${badUpload.status})`);
  for (const documentType of ["id", "selfie", "address"]) {
    const upload = await fetch(`${url}/functions/v1/partner-kyc-upload`, {
      method: "POST",
      headers: { apikey: anon, Authorization: `Bearer ${token}`, "X-Kyc-Notice-Version": "2026-12-v1", "X-Kyc-Document-Type": documentType, "X-File-Content-Type": "image/png" },
      body: Uint8Array.from(atob("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/aX8AAAAASUVORK5CYII="), c => c.charCodeAt(0)),
    });
    assert(upload.status === 200, `KYC ${documentType} upload failed (${upload.status})`);
  }
  const submitted = await call("/functions/v1/partner-profile", anon, token, "PUT", {
    name: "Ramesh Kumar", onboardingStep: "ADMIN_REVIEW", approvalStatus: "UNDER_REVIEW",
    profile: { category: "Plumber", city: "Gurugram", area: "Sector 45" },
    skills: ["Tap repair"],
    workSetup: { experienceYears: 5, serviceArea: "Sector 45", availability: "Daytime",
      selectedSkills: ["Tap repair"], preferredWorkTypes: ["Instant jobs"], additionalServices: { Electrician: ["Wiring"] } },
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
  async function fixtureIdentity(phone: string) {
    const password = crypto.randomUUID();
    const created = await call("/auth/v1/admin/users", service, service, "POST", { phone, password, phone_confirm: true });
    assert(created.status === 200 || created.status === 201, `Local identity creation failed (${created.status})`);
    const signedIn = await call("/auth/v1/token?grant_type=password", anon, anon, "POST", { phone, password });
    assert(signedIn.status === 200 && signedIn.data?.access_token, `Local identity sign-in failed (${signedIn.status})`);
    return signedIn;
  }
  const linkedIdentity = await fixtureIdentity("+919800000004");
  const legacy = await call("/rest/v1/users", service, service, "POST", {
    id: "legacy-linked-customer", phone: "+919800000004", userType: "CUSTOMER",
  });
  assert(legacy.status === 201, "Legacy linked customer fixture failed");
  const beforeLink = await call("/functions/v1/partner-profile", anon, linkedIdentity.data.access_token);
  assert(beforeLink.status === 409, "Unlinked customer identity was not blocked");
  const link = await call("/rest/v1/rpc/partner_link_verified_identity", service, service, "POST", {
    p_auth_id: linkedIdentity.data.user.id, p_sevam_id: "legacy-linked-customer", p_reference: "local-review-004",
  });
  assert(link.status === 200 || link.status === 204, `Operator link failed (${link.status})`);
  const linkedProfile = await call("/functions/v1/partner-profile", anon, linkedIdentity.data.access_token);
  assert(linkedProfile.status === 200 && linkedProfile.data?.user?.id === "legacy-linked-customer" &&
    linkedProfile.data?.user?.userType === "CUSTOMER", "Linked profile did not preserve customer identity");
  const linkedTicket = await call("/functions/v1/partner-support", anon, linkedIdentity.data.access_token, "POST", {
    category: "GENERAL", subject: "Linked account", description: "Disposable linked account test",
  });
  assert(linkedTicket.status === 201 && linkedTicket.data?.ticket?.id, "Linked support ticket failed");
  const linkedReply = await call("/functions/v1/partner-support", anon, linkedIdentity.data.access_token, "POST", {
    ticketId: linkedTicket.data.ticket.id, reply: "Linked account reply",
  });
  assert(linkedReply.status === 200, "Linked support reply failed");
  await call("/rest/v1/users?id=eq.legacy-linked-customer", service, service, "PATCH", { bannedAt: new Date().toISOString() });
  const suspendedLink = await call("/functions/v1/partner-profile", anon, linkedIdentity.data.access_token);
  assert(suspendedLink.status === 403, "Suspended linked account remained accessible");
  const other = await fixtureIdentity(otherPhone);
  const isolated = await call(`/functions/v1/partner-support?ticketId=${ticket.data.ticket.id}`, anon, other.data.access_token);
  assert(isolated.status === 404, `Other worker accessed support ticket (${isolated.status})`);

  const messages = Array.from({ length: 201 }, (_, index) => ({
    ticketId: ticket.data.ticket.id, sender: "WORKER", body: `Message ${index}`,
  }));
  const messageInsert = await call("/rest/v1/partner_support_messages", service, service, "POST", messages);
  assert(messageInsert.status === 201, "Message fixture failed");
  const thread = await call(`/functions/v1/partner-support?ticketId=${ticket.data.ticket.id}`, anon, token);
  const olderThread = await call(`/functions/v1/partner-support?ticketId=${ticket.data.ticket.id}&offset=200`, anon, token);
  assert(thread.data?.messages?.length === 200 && thread.data?.nextOffset === 200 &&
    olderThread.data?.messages?.length === 1 && olderThread.data?.nextOffset === null, "Support pagination failed");
  const invalidThread = await call(`/functions/v1/partner-support?ticketId=${ticket.data.ticket.id}&offset=-1`, anon, token);
  assert(invalidThread.status === 422, "Invalid message offset accepted");
  const admin = await fixtureIdentity("+919800000003");
  const adminId = admin.data.user.id;
  const workerId = profile.data.partner.id;
  const inboxRows = Array.from({ length: 101 }, (_, index) => ({
    workerId, eventKey: `gateway-inbox-${index}`, title: "Test update", body: "Disposable notification",
  }));
  const inboxInsert = await call("/rest/v1/partner_inbox", service, service, "POST", inboxRows);
  assert(inboxInsert.status === 201, "Inbox fixture failed");
  const inboxFirst = await call("/functions/v1/partner-inbox", anon, token);
  const inboxOlder = await call("/functions/v1/partner-inbox?offset=100", anon, token);
  assert(inboxFirst.data?.notifications?.length === 100 && inboxFirst.data?.nextOffset === 100 &&
    inboxOlder.data?.notifications?.length === 1 && inboxOlder.data?.nextOffset === null, "Inbox pagination failed");
  const olderId = inboxOlder.data.notifications[0].id;
  const readOlder = await call("/functions/v1/partner-inbox?offset=100", anon, token, "POST", { id: olderId });
  assert(readOlder.status === 200 && readOlder.data?.notifications?.[0]?.readAt, "Older inbox item was not marked read");
  const invalidInbox = await call("/functions/v1/partner-inbox?offset=-1", anon, token);
  assert(invalidInbox.status === 422, "Invalid inbox offset accepted");
  const customerId = other.data.user.id;
  const customerProfile = await call("/functions/v1/partner-profile", anon, other.data.access_token);
  assert(customerProfile.status === 200, "Shared customer identity bootstrap failed");
  const adminGrant = await call("/rest/v1/partner_admins", service, service, "POST", { userId: adminId, role: "SUPER_ADMIN" });
  assert(adminGrant.status === 201, "Admin fixture failed");
  const ticketFixtures = Array.from({ length: 101 }, (_, index) => ({
    workerId: profile.data.partner.id, category: "GENERAL", subject: `Queue ticket ${index}`,
    description: "Disposable queue test", updatedAt: new Date(Date.now() + 86400000).toISOString(),
  }));
  const ticketBatch = await call("/rest/v1/partner_support_tickets", service, service, "POST", ticketFixtures);
  assert(ticketBatch.status === 201, "Ticket queue fixture failed");
  const ticketPage = await call("/functions/v1/partner-support-admin", anon, admin.data.access_token);
  const ticketOlder = await call("/functions/v1/partner-support-admin?offset=100", anon, admin.data.access_token);
  assert(ticketPage.data?.tickets?.length === 100 && ticketPage.data?.nextOffset === 100 &&
    ticketOlder.data?.tickets?.length === 3 && ticketOlder.data?.nextOffset === null &&
    !ticketPage.data.tickets.some((row: { id: string }) => ticketOlder.data.tickets.some((older: { id: string }) => older.id === row.id)),
    "Admin ticket pagination failed");
  const badTicketOffset = await call("/functions/v1/partner-support-admin?offset=-1", anon, admin.data.access_token);
  assert(badTicketOffset.status === 422, "Invalid admin ticket offset accepted");
  const bankSaved = await call("/functions/v1/partner-profile", anon, other.data.access_token, "PUT", {
    name: "Bank Worker", profile: { category: "Plumber", city: "Gurugram", area: "Sector 45" },
    payout: { bank: { accountNumber: "123456789012", bankName: "Example Bank", holder: "Bank Worker", ifsc: "HDFC0001234" } },
  });
  assert(bankSaved.status === 200 && bankSaved.data?.payout?.type === "BANK" &&
    bankSaved.data?.payout?.last4 === "9012" && !JSON.stringify(bankSaved.data).includes("123456789012"), "Bank save or redaction failed");
  const bankRows = await call(`/rest/v1/worker_payout_accounts?workerId=eq.${bankSaved.data.partner.id}&select=bankReference,bankCiphertext,isVerified`, service, service);
  const bank = bankRows.data?.[0];
  assert(bank?.bankReference && bank?.bankCiphertext && !bank.bankCiphertext.includes("123456789012") && !bank.isVerified,
    "Bank account was not encrypted or was prematurely verified");
  const bankRequest = { workerId: bankSaved.data.partner.id, reference: bank.bankReference, confirm: true };
  const deniedBank = await call("/functions/v1/partner-admin-review?action=bank-details", anon, token, "POST", bankRequest);
  assert(deniedBank.status === 403, "Worker revealed bank details");
  const revealedBank = await call("/functions/v1/partner-admin-review?action=bank-details", anon, admin.data.access_token, "POST", bankRequest);
  assert(revealedBank.status === 200 && revealedBank.data?.accountNumber === "123456789012", "Admin bank reveal failed");
  const verifiedBank = await call("/functions/v1/partner-admin-review?action=verify-bank", anon, admin.data.access_token, "POST", bankRequest);
  assert(verifiedBank.status === 200, "Admin bank verification failed");
  const audit = await call(`/rest/v1/partner_bank_access_audit?reference=eq.${bank.bankReference}&select=id`, service, service);
  assert(audit.data?.length === 1, "Bank access was not audited");
  const reviewUsers = Array.from({ length: 101 }, (_, index) => ({
    id: `review-fixture-${index}`, name: "Review fixture", userType: "WORKER",
  }));
  const reviewWorkers = reviewUsers.map(user => ({
    id: user.id, userId: user.id, approvalStatus: "UNDER_REVIEW", submittedForReviewAt: "2020-01-01T00:00:00Z",
  }));
  assert((await call("/rest/v1/users", service, service, "POST", reviewUsers)).status === 201, "Review users fixture failed");
  assert((await call("/rest/v1/worker_profiles", service, service, "POST", reviewWorkers)).status === 201, "Review workers fixture failed");
  const reviewFirst = await call("/functions/v1/partner-admin-review", anon, admin.data.access_token);
  const reviewOlder = await call("/functions/v1/partner-admin-review?offset=100", anon, admin.data.access_token);
  assert(reviewFirst.data?.workers?.length === 100 && reviewFirst.data?.nextOffset === 100 &&
    reviewOlder.data?.workers?.length === 2 && reviewOlder.data?.nextOffset === null &&
    !reviewFirst.data.workers.some((row: { id: string }) => reviewOlder.data.workers.some((older: { id: string }) => older.id === row.id)),
    "Approval queue pagination failed");
  assert((await call("/functions/v1/partner-admin-review?offset=-1", anon, admin.data.access_token)).status === 422,
    "Invalid review offset accepted");
  const closures = reviewWorkers.map(worker => ({ workerId: worker.id, status: "REQUESTED", requestedAt: "2020-01-01T00:00:00Z" }));
  assert((await call("/rest/v1/partner_closure_requests", service, service, "POST", closures)).status === 201, "Closure fixture failed");
  const closureFirst = await call("/functions/v1/partner-admin-review?action=closures", anon, admin.data.access_token);
  const closureOlder = await call("/functions/v1/partner-admin-review?action=closures&offset=100", anon, admin.data.access_token);
  assert(closureFirst.data?.closures?.length === 100 && closureFirst.data?.nextOffset === 100 &&
    closureOlder.data?.closures?.length === 1 && closureOlder.data?.nextOffset === null &&
    !closureFirst.data.closures.some((row: { workerId: string }) => row.workerId === closureOlder.data.closures[0].workerId),
    "Closure queue pagination failed");
  assert((await call("/functions/v1/partner-admin-review?action=closures&offset=-1", anon, admin.data.access_token)).status === 422,
    "Invalid closure offset accepted");
  const approved = await call("/functions/v1/partner-admin-review", anon, admin.data.access_token, "POST", {
    workerId, decision: "APPROVED",
  });
  assert(approved.status === 200, `Approval failed: ${JSON.stringify(approved.data)}`);
  const onlineApproved = await call("/functions/v1/partner-profile", anon, token, "POST", { isOnline: true });
  assert(onlineApproved.status === 200, "Approved worker could not go online");
  const invalidExtra = await call("/functions/v1/partner-profile", anon, token, "PUT", {
    workSetup: { additionalServices: { Electrician: ["Tap repair"] } },
  });
  assert(invalidExtra.status === 422, "Invalid secondary service accepted");
  const policy = await call("/rest/v1/partner_earning_policy", service, service, "POST", { singleton: true, worker_basis_points: 8000 });
  assert(policy.status === 201, "Earning policy fixture failed");
  const extraJob = await call("/rest/v1/jobs", service, service, "POST", {
    id: "gateway-extra", customerId, status: "PENDING", type: "ELECTRICAL", serviceName: "Wiring",
    city: "Gurugram", area: "Sector 45", estimatedPrice: 500, createdAt: new Date().toISOString(),
  });
  assert(extraJob.status === 201, "Secondary job fixture failed");
  const extraTarget = await call("/functions/v1/partner-jobs?jobId=gateway-extra", anon, token);
  assert(extraTarget.data?.requests?.some((item: { id: string }) => item.id === "gateway-extra"), "Secondary request missing");
  const address = await call("/rest/v1/customer_addresses", service, service, "POST", {
    id: "gateway-address", userId: customerId, line1: "12 Private Road", city: "Gurugram", pincode: "122001",
  });
  assert(address.status === 201, "Address fixture failed");
  const job = await call("/rest/v1/jobs", service, service, "POST", {
    id: "gateway-job", customerId, status: "PENDING", type: "PLUMBING", serviceName: "Tap repair",
    city: "Gurugram", area: "Sector 45", addressId: "gateway-address", estimatedPrice: 500, createdAt: new Date().toISOString(),
  });
  assert(job.status === 201, `Job fixture failed: ${JSON.stringify(job.data)}`);
  const available = await call("/functions/v1/partner-jobs", anon, token);
  assert(available.data?.requests?.some((item: { id: string }) => item.id === "gateway-job"), "Eligible job missing");
  const unrelated = Array.from({ length: 60 }, (_, index) => ({
    id: `gateway-unrelated-${index}`, customerId, status: "PENDING", type: "ELECTRICAL",
    serviceName: "Switchboard repair", city: "Gurugram", area: "Sector 45",
    estimatedPrice: 500, createdAt: new Date(Date.now() + 86400000).toISOString(),
  }));
  const unrelatedInsert = await call("/rest/v1/jobs", service, service, "POST", unrelated);
  assert(unrelatedInsert.status === 201, "Unrelated job fixtures failed");
  const sparse = await call("/functions/v1/partner-jobs", anon, token);
  assert(sparse.status === 200 && sparse.data?.requests?.some((item: { id: string }) => item.id === "gateway-job") &&
    !sparse.data.requests.some((item: { id: string }) => item.id.startsWith("gateway-unrelated-")),
    "Eligible request behind unrelated jobs was not returned");
  const targeted = await call("/functions/v1/partner-jobs?jobId=gateway-job", anon, token);
  assert(targeted.status === 200 && targeted.data?.requests?.length === 1 &&
    targeted.data.requests[0].id === "gateway-job", "Targeted request missing");
  assert(!JSON.stringify(targeted.data.requests[0]).includes("12 Private Road"), "Unassigned address leaked");
  const invalidTarget = await call("/functions/v1/partner-jobs?jobId=", anon, token);
  assert(invalidTarget.status === 422, "Empty request ID accepted");
  const privateTarget = await call("/functions/v1/partner-jobs?jobId=gateway-job", anon, other.data.access_token);
  assert(privateTarget.status === 200 && privateTarget.data?.requests?.length === 0, "Unapproved worker accessed request");
  const rejectedFixture = await call("/rest/v1/jobs", service, service, "POST", {
    id: "gateway-rejected", customerId, status: "PENDING", type: "PLUMBING", serviceName: "Tap repair",
    city: "Gurugram", area: "Sector 45", estimatedPrice: 500, createdAt: new Date().toISOString(),
  });
  assert(rejectedFixture.status === 201, "Rejected job fixture failed");
  const rejection = await call("/functions/v1/partner-job-action", anon, token, "POST", { jobId: "gateway-rejected", action: "REJECT" });
  assert(rejection.status === 200, "Job rejection failed");
  const rejectedTarget = await call("/functions/v1/partner-jobs?jobId=gateway-rejected", anon, token);
  assert(rejectedTarget.status === 200 && rejectedTarget.data?.requests?.length === 0, "Rejected job still visible");
  const rejectedAccept = await call("/functions/v1/partner-job-action", anon, token, "POST", {
    jobId: "gateway-rejected", action: "ACCEPT", quotePrice: "500", quoteBasisPoints: 8000 });
  assert(rejectedAccept.status === 409, "Rejected job was accepted");
  async function action(name: string, otp = "") {
    return await call("/functions/v1/partner-job-action", anon, token, "POST", {
      jobId: "gateway-job", action: name, otp, quotePrice: "500", quoteBasisPoints: 8000 });
  }
  const staleQuote = await call("/functions/v1/partner-job-action", anon, token, "POST", {
    jobId: "gateway-job", action: "ACCEPT", quotePrice: "501", quoteBasisPoints: 8000 });
  assert(staleQuote.status === 409, "Stale quote was accepted");
  for (const name of ["ACCEPT", "ON_THE_WAY", "ARRIVED"]) {
    const result = await action(name);
    assert(result.status === 200, `${name} failed: ${JSON.stringify(result.data)}`);
  }
  const assignedAddress = await call("/functions/v1/partner-jobs", anon, token);
  assert(assignedAddress.data?.active?.some((item: { id: string; fullAddress: string }) =>
    item.id === "gateway-job" && item.fullAddress.includes("12 Private Road")), "Assigned address missing");
  const movedAddress = await call("/rest/v1/customer_addresses?id=eq.gateway-address", service, service, "PATCH", { userId: profile.data.user.id });
  assert(movedAddress.status === 204 || movedAddress.status === 200, "Address ownership fixture update failed");
  const foreignAddress = await call("/functions/v1/partner-jobs", anon, token);
  assert(!JSON.stringify(foreignAddress.data?.active).includes("12 Private Road"), "Foreign address leaked");
  await call("/rest/v1/customer_addresses?id=eq.gateway-address", service, service, "PATCH", { "userId": customerId });
  for (const [kind, name, code] of [["START", "START", "123456"], ["COMPLETION", "COMPLETE", "654321"]]) {
    const issue = await call("/rest/v1/rpc/partner_issue_customer_job_otp", service, service, "POST", {
      p_customer_id: customerId, p_job_id: "gateway-job", p_otp_kind: kind, p_code: code,
    });
    assert(issue.status === 204 || issue.status === 200, `${kind} issuance failed`);
    const invalid = await action(name, "000000");
    assert(invalid.status === 422, "Invalid OTP accepted");
    const valid = await action(name, code);
    assert(valid.status === 200, `${name} failed: ${JSON.stringify(valid.data)}`);
  }
  const paid = await call("/functions/v1/partner-earnings", anon, token);
  assert(paid.status === 200 && paid.data?.summary?.totalEarnings === 400, "Completed earnings missing");
  const assignments = Array.from({ length: 51 }, (_, index) => ({
    id: `gateway-active-${index}`, customerId, workerId, status: "ACCEPTED", type: "PLUMBING",
    serviceName: "Tap repair", city: "Gurugram", area: "Sector 45", estimatedPrice: 500,
    createdAt: new Date().toISOString(),
  }));
  const inserted = await call("/rest/v1/jobs", service, service, "POST", assignments);
  assert(inserted.status === 201, `Active job fixture failed: ${JSON.stringify(inserted.data)}`);
  const firstActive = await call("/functions/v1/partner-jobs", anon, token);
  const nextActive = await call("/functions/v1/partner-jobs?activeOffset=50", anon, token);
  assert(firstActive.data?.active?.length === 50 && firstActive.data?.nextActiveOffset === 50, "First active page missing");
  assert(nextActive.data?.active?.length === 1 && nextActive.data?.nextActiveOffset === null, "Last active page missing");
  assert(!firstActive.data.active.some((row: { id: string }) => row.id === nextActive.data.active[0].id), "Active pages overlap");
  const invalidOffset = await call("/functions/v1/partner-jobs?activeOffset=-1", anon, token);
  assert(invalidOffset.status === 422, "Invalid active offset accepted");
  const cleanup = await call("/rest/v1/jobs?id=like.gateway-active-*", service, service, "DELETE");
  assert(cleanup.status === 204 || cleanup.status === 200, "Active job fixture cleanup failed");
  const coverage = await call("/functions/v1/partner-profile", anon, token, "PUT", {
    name: "Ramesh Kumar", profile: { category: "Plumber", city: "Gurugram", area: "Sector 46" },
  });
  assert(coverage.status === 200 && coverage.data?.partner?.approvalStatus === "UNDER_REVIEW" &&
    !coverage.data.partner.isOnline, "Coverage change retained approval");
  const gated = await call("/functions/v1/partner-profile", anon, token, "POST", { isOnline: true });
  assert(gated.status === 403, "Unreviewed coverage allowed online");
});
