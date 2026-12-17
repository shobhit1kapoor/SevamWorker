import { env, error, handleOptions, json, readJson, requestBodyError, serviceClient } from "../_shared/partner.ts";
import { isWorkerEligibleForJob, jobCategoriesByType, wantsInboxPush, wantsNewJobPush } from "../_shared/partner_push.ts";
import { collectPages, mapConcurrent } from "../_shared/push_delivery.ts";
import { fcmDataMessage } from "../_shared/fcm_message.ts";

const encoder = new TextEncoder();
const FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
const FCM_AUDIENCE = "https://oauth2.googleapis.com/token";
let cachedAccessToken = "";
let accessTokenExpiresAt = 0;

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "POST") return error("Method not allowed", 405);

  const expectedSecret = Deno.env.get("PARTNER_PUSH_WEBHOOK_SECRET") ?? "";
  if (!expectedSecret || !constantTimeEqual(request.headers.get("x-sevam-webhook-secret") ?? "", expectedSecret)) {
    return error("Webhook authentication required", 401);
  }

  try {
    const event = await readJson(request);
    const record = event.record as Record<string, unknown> | undefined;
    if (event.schema !== "public" || event.type !== "INSERT" || !record) {
      return json({ sent: 0, skipped: true });
    }
    if (event.table === "partner_inbox") {
      const db = serviceClient();
      const inbox = await db.from("partner_inbox").select("id,workerId,eventKey")
        .eq("id", String(record.id ?? "")).maybeSingle();
      if (inbox.error) throw inbox.error;
      if (!inbox.data) return json({ sent: 0, skipped: true });
      const workerId = inbox.data.workerId;
      const worker = await db.from("worker_profiles").select("userId,notificationPreferences")
        .eq("id", workerId).maybeSingle();
      if (worker.error) throw worker.error;
      if (!worker.data || !wantsInboxPush(inbox.data.eventKey, worker.data.notificationPreferences)) {
        return json({ sent: 0, skipped: true });
      }
      const account = await db.from("users").select("bannedAt").eq("id", worker.data.userId).maybeSingle();
      if (account.error) throw account.error;
      if (!account.data || account.data.bannedAt) return json({ sent: 0, skipped: true });
      const devices = await collectPages(async (offset, size) => {
        const page = await db.from("partner_device_tokens").select("token").eq("workerId", workerId)
          .order("token").range(offset, offset + size - 1);
        if (page.error) throw page.error;
        return page.data ?? [];
      });
      if (!devices.length) return json({ sent: 0 });
      // Keep lock-screen content generic; the authenticated inbox holds the details.
      const delivery = await sendNotifications(db, devices.map((row) => ({ token: row.token, userId: worker.data!.userId })), {
        title: "Sevam update", body: "Open Sevam Partner to view your latest update.",
        data: { type: "PARTNER_INBOX", inboxId: inbox.data.id },
      });
      return json(delivery, delivery.failed ? 502 : 200);
    }
    if (event.table !== "jobs") return json({ sent: 0, skipped: true });
    const db = serviceClient();
    const storedJob = await db.from("jobs").select("id,status,workerId,type,city,area,serviceName")
      .eq("id", String(record.id ?? "")).maybeSingle();
    if (storedJob.error) throw storedJob.error;
    const job = storedJob.data;
    if (!job || String(job.status).toUpperCase() !== "PENDING" || job.workerId) {
      return json({ sent: 0, skipped: true });
    }

    const categories = jobCategoriesByType[String(job.type ?? "").toUpperCase()];
    const city = String(job.city ?? "").trim();
    const jobArea = String(job.area ?? "").trim();
    if (!categories || (!city && !jobArea)) return json({ sent: 0, skipped: true });

    const now = new Date().toISOString();
    const rejections = await collectPages(async (offset, size) => {
      const page = await db.from("worker_job_rejections").select("workerId")
        .eq("jobId", job.id).order("workerId").range(offset, offset + size - 1);
      if (page.error) throw page.error;
      return page.data ?? [];
    });
    const rejectedWorkers = new Set(rejections.map((row) => row.workerId));
    const workers = await collectPages(async (offset, size) => {
      const page = await db.from("worker_profiles")
        .select("id,userId,primaryCategory,city,area,workPreferences,notificationPreferences")
        .eq("isApproved", true).eq("approvalStatus", "APPROVED").eq("isOnline", true)
        .gt("onlineUntil", now).order("id").range(offset, offset + size - 1);
      if (page.error) throw page.error;
      return page.data ?? [];
    });

    const eligibleWorkers = workers.filter((worker) =>
      !rejectedWorkers.has(worker.id) &&
      isWorkerEligibleForJob({ ...worker, jobCity: city, jobArea }, job.type, job.serviceName) &&
      wantsNewJobPush({ ...worker, jobCity: city, jobArea })
    );
    if (!eligibleWorkers.length) return json({ sent: 0 });

    const activeUsers = new Set<string>();
    const userIds = [...new Set(eligibleWorkers.map(worker => String(worker.userId)))];
    for (let i = 0; i < userIds.length; i += 100) {
      const accounts = await db.from("users").select("id").is("bannedAt", null).in("id", userIds.slice(i, i + 100));
      if (accounts.error) throw accounts.error;
      for (const account of accounts.data ?? []) activeUsers.add(account.id);
    }
    const activeWorkers = eligibleWorkers.filter(worker => activeUsers.has(worker.userId));
    const workerIds = activeWorkers.map((worker) => worker.id);
    const devices: { token: string; userId: string }[] = [];
    const usersByWorker = new Map(activeWorkers.map(worker => [worker.id, worker.userId]));
    for (let i = 0; i < workerIds.length; i += 100) {
      const ids = workerIds.slice(i, i + 100);
      const pageDevices = await collectPages(async (offset, size) => {
        const page = await db.from("partner_device_tokens").select("token,workerId").in("workerId", ids)
          .order("token").range(offset, offset + size - 1);
        if (page.error) throw page.error;
        return page.data ?? [];
      });
      for (const device of pageDevices) {
        const userId = usersByWorker.get(device.workerId);
        if (userId) devices.push({ token: device.token, userId });
      }
    }
    if (!devices.length) return json({ sent: 0 });

    const delivery = await sendNotifications(db, devices, {
      title: "New job request", body: "A service request is available near you. Open Sevam Partner to review it.",
      data: { type: "NEW_JOB_REQUEST", jobId: String(job.id) },
    });
    return json(delivery, delivery.failed ? 502 : 200);
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    console.error("Partner push webhook failed", cause instanceof Error ? cause.message : "unknown error");
    return error("Could not process partner job notifications", 500);
  }
});

async function sendNotifications(
  db: ReturnType<typeof serviceClient>, devices: { token: string; userId: string }[],
  message: { title: string; body: string; data: Record<string, string> },
) {
  const projectId = env("FCM_PROJECT_ID");
  const oauthToken = await createFcmAccessToken();
  const uniqueDevices = [...new Map(devices.map(device => [device.token, device])).values()];
  const result = await mapConcurrent(uniqueDevices, 20, async ({ token, userId }) => {
    try {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`, {
        method: "POST",
        redirect: "error",
        signal: AbortSignal.timeout(15000),
        headers: {
          Authorization: `Bearer ${oauthToken}`,
          "Content-Type": "application/json; charset=utf-8",
        },
        body: JSON.stringify(fcmDataMessage(token, { ...message, data: { ...message.data, userId } })),
      });
      if (response.ok) return { sent: true, stale: false, token: "" };
      const body = await response.text();
      const stale = body.includes("UNREGISTERED") || body.includes("registration-token-not-registered");
      if (!stale) console.error("FCM delivery failed", response.status);
      return { sent: false, stale, token };
    } catch {
      console.error("FCM delivery request failed");
      return { sent: false, stale: false, token };
    }
  });

  const staleTokens = result.filter((item) => !item.sent && item.stale).map((item) => item.token).filter(Boolean);
  for (let i = 0; i < staleTokens.length; i += 100) {
    const removed = await db.from("partner_device_tokens").delete().in("token", staleTokens.slice(i, i + 100));
    if (removed.error) throw removed.error;
  }
  return { sent: result.filter((item) => item.sent).length, removed: staleTokens.length,
    failed: result.filter((item) => !item.sent && !item.stale).length };
}

async function createFcmAccessToken(): Promise<string> {
  if (cachedAccessToken && Date.now() < accessTokenExpiresAt) return cachedAccessToken;
  const email = env("FCM_SERVICE_ACCOUNT_EMAIL");
  const pem = env("FCM_SERVICE_ACCOUNT_PRIVATE_KEY").replaceAll("\\n", "\n");
  const privateKey = pem
    .replace("-----BEGIN PRIVATE KEY-----", "")
    .replace("-----END PRIVATE KEY-----", "")
    .replaceAll(/\s/g, "");
  const keyBytes = Uint8Array.from(atob(privateKey), (character) => character.charCodeAt(0));
  const key = await crypto.subtle.importKey(
    "pkcs8",
    keyBytes,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const issuedAt = Math.floor(Date.now() / 1000);
  const assertion = await signJwt(key, {
    iss: email,
    scope: FCM_SCOPE,
    aud: FCM_AUDIENCE,
    iat: issuedAt,
    exp: issuedAt + 3600,
  });
  const response = await fetch(FCM_AUDIENCE, {
    method: "POST",
    redirect: "error",
    signal: AbortSignal.timeout(15000),
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) throw new Error(`FCM OAuth token request failed (${response.status})`);
  const payload = await response.json();
  const token = String(payload.access_token ?? "");
  const expiresIn = Number(payload.expires_in ?? 0);
  if (!token || expiresIn < 60) throw new Error("FCM OAuth response was invalid");
  cachedAccessToken = token;
  accessTokenExpiresAt = Date.now() + (expiresIn - 60) * 1000;
  return token;
}

async function signJwt(key: CryptoKey, payload: Record<string, unknown>): Promise<string> {
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify(payload));
  const unsigned = `${header}.${claims}`;
  const signature = await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, encoder.encode(unsigned));
  return `${unsigned}.${base64Url(signature)}`;
}

function base64Url(value: string | ArrayBuffer): string {
  const bytes = typeof value === "string" ? encoder.encode(value) : new Uint8Array(value);
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replaceAll("+", "-").replaceAll("/", "_").replace(/=+$/, "");
}

function constantTimeEqual(left: string, right: string): boolean {
  const leftBytes = encoder.encode(left);
  const rightBytes = encoder.encode(right);
  let difference = leftBytes.length ^ rightBytes.length;
  for (let index = 0; index < Math.max(leftBytes.length, rightBytes.length); index++) {
    difference |= (leftBytes[index] ?? 0) ^ (rightBytes[index] ?? 0);
  }
  return difference === 0;
}
