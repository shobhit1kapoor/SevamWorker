import { partnerAccessError, error, handleOptions, json, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "POST") return error("Method not allowed", 405);

  try {
    const { db, worker } = await partnerContext(request);
    const body = await readJson(request);
    const token = String(body.token ?? "").trim();
    const action = String(body.action ?? "").toUpperCase();
    if (!token || token.length > 4096) return error("A valid device token is required", 422);

    if (action === "UNREGISTER") {
      const removed = await db.from("partner_device_tokens")
        .delete()
        .eq("workerId", worker.id)
        .eq("token", token);
      if (removed.error) throw removed.error;
      return json({ registered: false });
    }
    if (action !== "REGISTER" || body.platform !== "ANDROID") {
      return error("Use REGISTER or UNREGISTER with the ANDROID platform", 422);
    }

    const now = new Date().toISOString();
    const registered = await db.from("partner_device_tokens").upsert({
      token,
      workerId: worker.id,
      platform: "ANDROID",
      lastSeenAt: now,
    }, { onConflict: "token" });
    if (registered.error) throw registered.error;

    const staleTokens = await db.from("partner_device_tokens")
      .select("token")
      .eq("workerId", worker.id)
      .order("lastSeenAt", { ascending: false })
      .range(10, 209);
    if (staleTokens.error) throw staleTokens.error;
    if (staleTokens.data?.length) {
      const cleanup = await db.from("partner_device_tokens")
        .delete()
        .eq("workerId", worker.id)
        .in("token", staleTokens.data.map((item) => item.token));
      if (cleanup.error) throw cleanup.error;
    }
    return json({ registered: true });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    console.error("Partner device token update failed", cause);
    return error("Could not update device notification registration", 500);
  }
});
