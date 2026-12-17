import { error, json } from "../_shared/partner.ts";
import { providerReadiness } from "../_shared/provider_readiness.ts";
import { isServiceOperator } from "../_shared/service_authorization.ts";

Deno.serve(async request => {
  if (request.method !== "POST") return error("Method not allowed", 405);
  if (!await isServiceOperator(request)) return error("Unauthorized", 401);
  return json({ ...providerReadiness(name => Deno.env.get(name)), fcmProjectId: Deno.env.get("FCM_PROJECT_ID") ?? null });
});
