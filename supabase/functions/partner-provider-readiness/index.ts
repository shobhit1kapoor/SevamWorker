import { env, error, json } from "../_shared/partner.ts";
import { providerReadiness } from "../_shared/provider_readiness.ts";

Deno.serve(async request => {
  if (request.method !== "POST") return error("Method not allowed", 405);
  // Delegate credential validation to PostgREST; this RPC is service-role only.
  const key = request.headers.get("apikey") ?? "";
  if (!key) return error("Unauthorized", 401);
  try {
    const response = await fetch(`${env("SUPABASE_URL")}/rest/v1/rpc/partner_operations_health`, {
      method: "POST",
      headers: { apikey: key, ...(request.headers.has("Authorization")
        ? { Authorization: request.headers.get("Authorization")! } : {}), "Content-Type": "application/json" },
      body: "{}", redirect: "error", signal: AbortSignal.timeout(10000),
    });
    if (!response.ok) return error("Unauthorized", 401);
  } catch { return error("Authorization unavailable", 503); }
  return json(providerReadiness(name => Deno.env.get(name)));
});
