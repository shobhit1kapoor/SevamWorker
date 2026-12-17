import { createClient } from "jsr:@supabase/supabase-js@2";
import { BodyTooLargeError, readBoundedBody } from "./bounded_body.ts";

export const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-kyc-document-type, x-kyc-id-type, x-file-content-type, x-kyc-notice-version",
  "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS",
};

// The project schema is managed by migrations but has no generated Database type yet.
// deno-lint-ignore no-explicit-any
export type SupabaseClient = ReturnType<typeof createClient<any>>;

export function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

export function error(message: string, status = 400): Response {
  return json({ error: message }, status);
}

export function handleOptions(request: Request): Response | null {
  return request.method === "OPTIONS" ? new Response("ok", { headers: corsHeaders }) : null;
}

export function env(name: string): string {
  const value = Deno.env.get(name);
  if (!value) throw new Error(`${name} is not configured`);
  return value;
}

export function serviceClient(): SupabaseClient {
  // deno-lint-ignore no-explicit-any
  return createClient<any>(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"));
}

export function anonClient(jwt: string): SupabaseClient {
  // deno-lint-ignore no-explicit-any
  return createClient<any>(env("SUPABASE_URL"), env("SUPABASE_ANON_KEY"), {
    global: { headers: { Authorization: `Bearer ${jwt}` } },
  });
}

export async function requireUser(request: Request) {
  const authHeader = request.headers.get("Authorization") ?? "";
  const jwt = authHeader.replace("Bearer ", "").trim();
  if (!jwt) throw new AuthError("Missing auth token");

  const { data, error: authError } = await anonClient(jwt).auth.getUser(jwt);
  if (authError || !data.user) throw new AuthError("Invalid auth token");
  const db = serviceClient();
  const link = await db.from("partner_identity_links").select("sevam_user_id").eq("auth_user_id", data.user.id).maybeSingle();
  if (link.error) throw new Error("Could not verify account identity");
  const account = await db.from("users").select("bannedAt").eq("id", link.data?.sevam_user_id ?? data.user.id).maybeSingle();
  if (account.error) throw new Error("Could not verify account status");
  if (account.data?.bannedAt) throw new SuspendedAccountError();
  return data.user;
}

export class AuthError extends Error {}
export class AccountLinkError extends Error {}
export class SuspendedAccountError extends Error {}

export function partnerAccessError(cause: unknown): Response | null {
  if (cause instanceof AuthError) return error(cause.message, 401);
  if (cause instanceof SuspendedAccountError) return error("This account is suspended. Contact support.", 403);
  if (cause instanceof AccountLinkError) return error("This phone is linked to another account. Contact support to link your accounts.", 409);
  return null;
}

export function verifiedE164Phone(value: unknown): string | null {
  const phone = String(value ?? "").trim();
  if (!/^\+?[1-9]\d{7,14}$/.test(phone)) return null;
  return phone.startsWith("+") ? phone : `+${phone}`;
}

export async function readJson(request: Request): Promise<Record<string, unknown>> {
  try {
    const bytes = await readBoundedBody(request, 64 * 1024);
    const value = bytes.length ? JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes)) : {};
    if (!value || typeof value !== "object" || Array.isArray(value)) throw new Error();
    return value;
  } catch (cause) {
    if (cause instanceof BodyTooLargeError) throw cause;
    throw new InvalidJsonError("Expected a JSON object");
  }
}

export class InvalidJsonError extends Error {}

export function requestBodyError(cause: unknown): Response | null {
  if (cause instanceof BodyTooLargeError) return error("Request body exceeds 64 KB", 413);
  if (cause instanceof InvalidJsonError) return error(cause.message, 400);
  return null;
}

export async function ensurePartnerProfile(db: SupabaseClient, user: { id: string; phone?: string | null }) {
  if (!user.phone) throw new AuthError("Phone authentication required");
  const { data, error } = await db.rpc("partner_ensure_profile", {
    p_user_id: user.id,
    p_phone: user.phone,
  });
  if (error?.code === "P1001") throw new AccountLinkError();
  if (error?.code === "P1002") throw new SuspendedAccountError();
  if (error) throw error;
  if (!data?.user || !data?.worker) throw new Error("Could not initialize partner profile");
  return { sevamUser: data.user, worker: data.worker };
}

export async function partnerContext(request: Request) {
  const user = await requireUser(request);
  if (!user.phone_confirmed_at || !verifiedE164Phone(user.phone)) throw new AuthError("Verified phone authentication required");
  const db = serviceClient();
  const { sevamUser, worker } = await ensurePartnerProfile(db, { ...user, phone: verifiedE164Phone(user.phone) });
  return { db, user, sevamUser, worker };
}

export function normaliseStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String).filter(Boolean) : [];
}

export function normalizePartnerSupportCategory(value: unknown): string | null {
  const requested = String(value ?? "").trim().toUpperCase().replace(/[^A-Z0-9]+/g, "_").replace(/^_|_$/g, "");
  const aliases: Record<string, string> = {
    NEED_HELP: "GENERAL",
    HELP_SUPPORT: "GENERAL",
    HELP_AND_SUPPORT: "GENERAL",
    OTHER: "GENERAL",
    JOB_ISSUE: "JOB",
    JOBS: "JOB",
    PAYOUT: "PAYMENT",
    PAYOUTS: "PAYMENT",
    APP_TECHNICAL: "TECHNICAL",
    TECH: "TECHNICAL",
  };
  const category = aliases[requested] ?? requested;
  return ["GENERAL", "JOB", "PAYMENT", "ACCOUNT", "TECHNICAL"].includes(category) ? category : null;
}

export function statusFromJob(job: Record<string, unknown>, assignment?: Record<string, unknown> | null): string {
  const workerStatus = String(assignment?.workerStatus ?? "");
  if (workerStatus) return workerStatus;
  const status = String(job.status ?? "");
  if (status === "PENDING") return "REQUESTED";
  if (status === "ACCEPTED") return "ACCEPTED";
  if (status === "IN_PROGRESS") return "STARTED";
  if (status === "COMPLETED") return "COMPLETED";
  if (status === "CANCELLED") return "REJECTED";
  return status || "REQUESTED";
}

export function workerAssignment(value: unknown, workerId: string): Record<string, unknown> | null {
  const rows = Array.isArray(value) ? value : [value];
  return rows.find((row): row is Record<string, unknown> =>
    row !== null && typeof row === "object" && !Array.isArray(row) && row.workerId === workerId
  ) ?? null;
}

export function jobAddressId(job: Record<string, unknown>): string {
  const id = job.addressId ?? job.customerAddressId;
  return typeof id === "string" ? id.trim() : "";
}

export function formatJobAddress(job: Record<string, unknown>, address?: Record<string, unknown> | null): string {
  const snapshot = job.address;
  if (typeof snapshot === "string" && snapshot.trim()) return snapshot.trim();
  const fields = snapshot && typeof snapshot === "object" && !Array.isArray(snapshot)
    ? snapshot as Record<string, unknown> : address;
  if (!fields) return "";
  // A referenced address must belong to the customer on this job.
  if (fields === address && (!job.customerId || (fields.customerId ?? fields.userId) !== job.customerId)) return "";
  return [...new Set([fields.line1 ?? fields.addressLine, fields.line2, fields.landmark,
    fields.area, fields.city, fields.state, fields.pincode].filter(
      (part): part is string => typeof part === "string" && Boolean(part.trim()),
    ).map((part) => part.trim()))].join(", ");
}

export function jobDto(
  job: Record<string, unknown>,
  customer?: Record<string, unknown> | null,
  assignment?: Record<string, unknown> | null,
  revealCustomerDetails = false,
  basisPoints: number | null = null,
  address?: Record<string, unknown> | null,
) {
  const estimatedPrice = Number(job.finalPrice ?? job.estimatedPrice ?? 0);
  const workerAmount = basisPoints === null ? null : Math.round(estimatedPrice * basisPoints / 10000);
  const sevamFee = workerAmount === null ? -1 : Math.max(0, estimatedPrice - workerAmount);
  return {
    id: job.id,
    serviceType: String(job.type ?? "OTHER"),
    serviceName: String(job.serviceName ?? job.description ?? "").split("\n")[0] || String(job.type ?? "Service"),
    customerName: revealCustomerDetails ? String(customer?.name ?? "Customer") : "Customer",
    customerPhone: revealCustomerDetails ? String(customer?.phone ?? "") : "",
    customerArea: revealCustomerDetails
      ? String(job.area ?? job.city ?? "Service area")
      : String(job.area ?? job.city ?? "Location available after accepting"),
    fullAddress: revealCustomerDetails ? formatJobAddress(job, address) : "Full address available after accepting",
    distanceKm: -1,
    scheduledAt: String(job.scheduledAt ?? job.createdAt ?? ""),
    completedAt: String(job.completedAt ?? ""),
    estimatedEarning: workerAmount ?? -1,
    customerPaid: estimatedPrice,
    quotePrice: String(job.finalPrice ?? job.estimatedPrice ?? ""),
    quoteBasisPoints: basisPoints,
    sevamFee,
    status: statusFromJob(job, assignment),
  };
}

export async function earningRates(db: SupabaseClient, jobIds: string[]) {
  const policy = await db.from("partner_earning_policy").select("worker_basis_points").eq("singleton", true).maybeSingle();
  if (policy.error) throw policy.error;
  const rows = jobIds.length ? await db.from("partner_job_earnings").select("jobId,basisPoints").in("jobId", jobIds) : { data: [], error: null };
  if (rows.error) throw rows.error;
  const rates = new Map<string, number>((rows.data ?? []).map((row) => [row.jobId, row.basisPoints]));
  return (id: unknown, assigned: boolean): number | null => rates.get(String(id)) ?? (assigned ? null : policy.data?.worker_basis_points ?? null);
}
