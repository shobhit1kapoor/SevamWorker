import { partnerAccessError, error, handleOptions, json, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  try {
    if (request.method !== "GET" && request.method !== "POST") return error("Method not allowed", 405);
    const { db, worker } = await partnerContext(request);
    const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
    if (!/^\d{1,8}$/.test(rawOffset)) return error("Invalid inbox offset", 422);
    const offset = Number(rawOffset);
    if (request.method === "POST") {
      const body = await readJson(request);
      const id = String(body.id ?? "");
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)) {
        return error("Invalid notification ID", 422);
      }
      const update = await db.from("partner_inbox").update({ readAt: new Date().toISOString() })
        .eq("workerId", worker.id).eq("id", id).is("readAt", null);
      if (update.error) throw update.error;
    }
    const result = await db.from("partner_inbox").select("id,title,body,createdAt,readAt")
      .eq("workerId", worker.id).order("createdAt", { ascending: false }).order("id", { ascending: false })
      .range(offset, offset + 99);
    if (result.error) throw result.error;
    return json({ notifications: result.data ?? [], nextOffset: result.data?.length === 100 ? offset + 100 : null });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Could not load notifications", 500);
  }
});
