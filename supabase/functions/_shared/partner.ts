import { createClient } from "jsr:@supabase/supabase-js@2";

export const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS",
};

export type SupabaseClient = ReturnType<typeof createClient>;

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
  return createClient(env("SUPABASE_URL"), env("SUPABASE_SERVICE_ROLE_KEY"));
}

export function anonClient(jwt: string): SupabaseClient {
  return createClient(env("SUPABASE_URL"), env("SUPABASE_ANON_KEY"), {
    global: { headers: { Authorization: `Bearer ${jwt}` } },
  });
}

export async function requireUser(request: Request) {
  const authHeader = request.headers.get("Authorization") ?? "";
  const jwt = authHeader.replace("Bearer ", "").trim();
  if (!jwt) throw new AuthError("Missing auth token");

  const { data, error: authError } = await anonClient(jwt).auth.getUser(jwt);
  if (authError || !data.user) throw new AuthError("Invalid auth token");
  return data.user;
}

export class AuthError extends Error {}

export async function readJson(request: Request): Promise<Record<string, unknown>> {
  const text = await request.text();
  return text ? JSON.parse(text) : {};
}

export async function ensurePartnerProfile(db: SupabaseClient, user: { id: string; phone?: string | null }) {
  const now = new Date().toISOString();
  const phone = user.phone ?? "";

  let { data: sevamUser } = await db
    .from("users")
    .select("*")
    .eq("id", user.id)
    .maybeSingle();

  if (!sevamUser) {
    const inserted = await db
      .from("users")
      .insert({ id: user.id, phone, userType: "WORKER", updatedAt: now })
      .select("*")
      .single();
    if (inserted.error) throw inserted.error;
    sevamUser = inserted.data;
  }

  let { data: worker } = await db
    .from("worker_profiles")
    .select("*")
    .eq("userId", user.id)
    .maybeSingle();

  if (!worker) {
    const inserted = await db
      .from("worker_profiles")
      .insert({
        userId: user.id,
        skills: [],
        isOnline: false,
        isApproved: false,
        rating: 0,
        totalJobs: 0,
        totalEarnings: 0,
        lastLocUpdateMs: 0,
        updatedAt: now,
      })
      .select("*")
      .single();
    if (inserted.error) throw inserted.error;
    worker = inserted.data;
  }

  return { sevamUser, worker };
}

export async function partnerContext(request: Request) {
  const user = await requireUser(request);
  const db = serviceClient();
  const { sevamUser, worker } = await ensurePartnerProfile(db, user);
  return { db, user, sevamUser, worker };
}

export function normaliseStringArray(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String).filter(Boolean) : [];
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

export function jobDto(job: Record<string, unknown>, customer?: Record<string, unknown> | null, assignment?: Record<string, unknown> | null) {
  const estimatedPrice = Number(job.estimatedPrice ?? job.finalPrice ?? 0);
  const sevamFee = Math.round(estimatedPrice * 0.2);
  return {
    id: job.id,
    serviceType: String(job.type ?? "OTHER"),
    serviceName: String(job.description ?? "").split("\n")[0] || String(job.type ?? "Service"),
    customerName: String(customer?.name ?? "Customer"),
    customerArea: String(job.address ?? "Nearby area"),
    fullAddress: String(job.address ?? "Address visible after accepting"),
    distanceKm: 0,
    scheduledAt: String(job.createdAt ?? ""),
    estimatedEarning: Math.max(0, estimatedPrice - sevamFee),
    customerPaid: estimatedPrice,
    sevamFee,
    status: statusFromJob(job, assignment),
  };
}
