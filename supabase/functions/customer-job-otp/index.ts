import { partnerAccessError, error, handleOptions, json, readJson, requestBodyError, requireUser, serviceClient, verifiedE164Phone } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "POST") return error("Method not allowed", 405);

  try {
    const user = await requireUser(request);
    const body = await readJson(request);
    const jobId = String(body.jobId ?? "").trim();
    const otpKind = String(body.kind ?? "").toUpperCase();
    if (!jobId || !["START", "COMPLETION"].includes(otpKind)) return error("A job and valid OTP kind are required", 400);

    const phone = verifiedE164Phone(user.phone);
    if (!phone || !user.phone_confirmed_at) return error("A verified customer phone number is required", 422);
    const accountSid = Deno.env.get("TWILIO_ACCOUNT_SID");
    const authToken = Deno.env.get("TWILIO_AUTH_TOKEN");
    const messagingServiceSid = Deno.env.get("TWILIO_MESSAGING_SERVICE_SID");
    if (!accountSid || !authToken || !messagingServiceSid) return error("Customer SMS delivery is not configured", 503);

    const code = randomSixDigitCode();
    const db = serviceClient();
    const stored = await db.rpc("partner_issue_customer_job_otp", {
      p_customer_id: user.id,
      p_job_id: jobId,
      p_otp_kind: otpKind,
      p_code: code,
    });
    if (stored.error) {
      const message = stored.error.message ?? "OTP request rejected";
      const status = message.includes("wait") || message.includes("limit") ? 429 : 422;
      return error(status === 429 ? message : "This OTP cannot be issued for the current job state", status);
    }

    const kindLabel = otpKind === "START" ? "start" : "completion";
    const form = new URLSearchParams({
      To: phone,
      MessagingServiceSid: messagingServiceSid,
      Body: `Your Sevam job ${kindLabel} code is ${code}. Share it only with your service professional at the ${kindLabel === "start" ? "start" : "completion"} of the service. It expires in 5 minutes.`,
    });
    let delivered = false;
    try {
      const sms = await fetch(`https://api.twilio.com/2010-04-01/Accounts/${accountSid}/Messages.json`, {
        method: "POST",
        redirect: "error",
        signal: AbortSignal.timeout(15_000),
        headers: {
          Authorization: `Basic ${btoa(`${accountSid}:${authToken}`)}`,
          "Content-Type": "application/x-www-form-urlencoded",
        },
        body: form,
      });
      delivered = sms.ok;
      if (!delivered) console.error("Twilio rejected a customer job OTP delivery", sms.status);
    } catch {
      console.error("Twilio customer job OTP request failed");
    }
    if (!delivered) {
      const cleanup = await db.rpc("partner_failed_otp_delivery", {
        p_job_id: jobId, p_kind: otpKind, p_code: code,
      });
      if (cleanup.error) console.error("Could not invalidate rejected OTP delivery");
      return error("Could not send the verification code. Please retry shortly.", 502);
    }
    return json({ sent: true, expiresInSeconds: 300 });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    console.error("Customer job OTP request failed");
    return error("Could not send the verification code", 500);
  }
});

function randomSixDigitCode(): string {
  const range = 0x1_0000_0000;
  const ceiling = Math.floor(range / 1_000_000) * 1_000_000;
  const sample = new Uint32Array(1);
  do crypto.getRandomValues(sample); while (sample[0] >= ceiling);
  return String(sample[0] % 1_000_000).padStart(6, "0");
}
