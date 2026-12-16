// Integration example for sevam-web: place in server/actions/jobs/request-job-otp.ts.
"use server";

import { createHmac } from "node:crypto";
import { getSession } from "@/lib/auth/session";

export async function requestJobOtp(jobId: string, kind: "START" | "COMPLETION") {
  const session = await getSession();
  if (!session || session.userType !== "CUSTOMER") return { ok: false, error: "Sign in as a customer." };
  if (typeof jobId !== "string" || !jobId.trim() || jobId.length > 200 ||
    !["START", "COMPLETION"].includes(kind)) return { ok: false, error: "Invalid request." };

  const secret = process.env.CUSTOMER_OTP_BRIDGE_SECRET;
  const projectUrl = process.env.SUPABASE_URL;
  if (!secret || secret.length < 32 || !projectUrl) return { ok: false, error: "OTP service unavailable." };

  // Never accept the customer ID or destination from the browser.
  const body = JSON.stringify({ customerId: session.userId, jobId: jobId.trim(), kind });
  const timestamp = String(Math.floor(Date.now() / 1000));
  const signature = createHmac("sha256", secret).update(`customer-job-otp\n${timestamp}\n${body}`).digest("hex");
  try {
    const response = await fetch(`${projectUrl.replace(/\/$/, "")}/functions/v1/customer-job-otp`, {
      method: "POST", redirect: "error", cache: "no-store", signal: AbortSignal.timeout(20000),
      headers: { "Content-Type": "application/json", "x-sevam-timestamp": timestamp, "x-sevam-signature": signature },
      body,
    });
    if (response.status === 429) return { ok: false, error: "Please wait before requesting another code." };
    if (!response.ok) return { ok: false, error: "Could not send the code for this job." };
    const result = await response.json();
    return result.sent === true ? { ok: true } : { ok: false, error: "Could not send the code." };
  } catch {
    return { ok: false, error: "OTP service unavailable. Please retry." };
  }
}
