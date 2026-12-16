import { env, error, handleOptions, json, readJson, requestBodyError, serviceClient } from "../_shared/partner.ts";
import { isWorkerEligibleForJob, jobCategoriesByType, wantsInboxPush, wantsNewJobPush } from "../_shared/partner_push.ts";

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
      const worker = await db.from("worker_profiles").select("notificationPreferences")
        .eq("id", inbox.data.workerId).maybeSingle();
      if (worker.error) throw worker.error;
      if (!worker.data || !wantsInboxPush(inbox.data.eventKey, worker.data.notificationPreferences)) {
        return json({ sent: 0, skipped: true });
      }
      const devices = await db.from("partner_device_tokens").select("token").eq("workerId", inbox.data.workerId);
      if (devices.error) throw devices.error;
      if (!devices.data?.length) return json({ sent: 0 });
      // Keep lock-screen content generic; the authenticated inbox holds the details.
      return json(await sendNotifications(db, devices.data.map((row) => row.token), {
        title: "Sevam update", body: "Open Sevam Partner to view your latest update.",
        data: { type: "PARTNER_INBOX", inboxId: inbox.data.id },
      }));
    }
    if (event.table !== "jobs") return json({ sent: 0, skipped: true });
    if (String(record.status ?? "").toUpperCase() !== "PENDING" || record.workerId) {
      return json({ sent: 0, skipped: true });
    }

    const categories = jobCategoriesByType[String(record.type ?? "").toUpperCase()];
    const city = String(record.city ?? "").trim();
    const jobArea = String(record.area ?? "").trim();
    if (!categories || (!city && !jobArea)) return json({ sent: 0, skipped: true });

    const db = serviceClient();
    const workersResult = await db.from("worker_profiles")
      .select("id,primaryCategory,city,area,workPreferences,notificationPreferences")
      .eq("isApproved", true)
      .eq("approvalStatus", "APPROVED")
      .eq("isOnline", true)
      .gt("onlineUntil", new Date().toISOString())
      .in("primaryCategory", categories)
      .limit(500);
    if (workersResult.error) throw workersResult.error;

    const eligibleWorkers = (workersResult.data ?? []).filter((worker) =>
      isWorkerEligibleForJob({ ...worker, jobCity: city, jobArea }, record.type, record.serviceName) &&
      wantsNewJobPush({ ...worker, jobCity: city, jobArea })
    );
    if (!eligibleWorkers.length) return json({ sent: 0 });

    const workerIds = eligibleWorkers.map((worker) => worker.id);
    const devices = await db.from("partner_device_tokens")
      .select("token")
      .in("workerId", workerIds)
      .limit(1000);
    if (devices.error) throw devices.error;
    if (!devices.data?.length) return json({ sent: 0 });

    return json(await sendNotifications(db, devices.data.map((row) => row.token), {
      title: "New job request", body: "A service request is available near you. Open Sevam Partner to review it.",
      data: { type: "NEW_JOB_REQUEST", jobId: String(record.id ?? "") },
    }));
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    console.error("Partner push webhook failed", cause instanceof Error ? cause.message : "unknown error");
    return error("Could not process partner job notifications", 500);
  }
});

async function sendNotifications(
  db: ReturnType<typeof serviceClient>, tokens: string[],
  message: { title: string; body: string; data: Record<string, string> },
) {
    const projectId = env("FCM_PROJECT_ID");
    const oauthToken = await createFcmAccessToken();
    const result = await Promise.all(tokens.map(async (token: string) => {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${encodeURIComponent(projectId)}/messages:send`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${oauthToken}`,
          "Content-Type": "application/json; charset=utf-8",
        },
        body: JSON.stringify({
          message: {
            token,
            notification: { title: message.title, body: message.body },
            data: message.data,
            android: {
              priority: "HIGH",
              notification: { channel_id: "sevam_partner_jobs" },
            },
          },
        }),
      });
      if (response.ok) return { sent: true, stale: false, token: "" };
      const body = await response.text();
      const stale = body.includes("UNREGISTERED") || body.includes("registration-token-not-registered");
      if (!stale) console.error("FCM delivery failed", response.status);
      return { sent: false, stale, token };
    }));

    const staleTokens = result.filter((item) => !item.sent && item.stale).map((item) => item.token).filter(Boolean);
    if (staleTokens.length) {
      const removed = await db.from("partner_device_tokens").delete().in("token", staleTokens);
      if (removed.error) throw removed.error;
    }
    return { sent: result.filter((item) => item.sent).length, removed: staleTokens.length };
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
