import { env } from "./partner.ts";

// Validate the caller through PostgREST rather than comparing against a runtime
// key that may differ from the project's externally issued service credential.
export async function isServiceOperator(request: Request): Promise<boolean> {
  const key = request.headers.get("apikey") ?? "";
  if (!key) return false;
  try {
    const response = await fetch(`${env("SUPABASE_URL")}/rest/v1/rpc/partner_operations_health`, {
      method: "POST",
      headers: { apikey: key, ...(request.headers.has("Authorization")
        ? { Authorization: request.headers.get("Authorization")! } : {}), "Content-Type": "application/json" },
      body: "{}", redirect: "error", signal: AbortSignal.timeout(10000),
    });
    return response.ok;
  } catch { return false; }
}
