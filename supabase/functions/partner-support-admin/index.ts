import { partnerAccessError, error, handleOptions, json, readJson, requestBodyError, requireUser, serviceClient } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  try {
    if (!["GET", "POST"].includes(request.method)) return error("Method not allowed", 405);
    const user = await requireUser(request);
    const db = serviceClient();
    const admin = await db.from("partner_admins").select("role").eq("userId", user.id).maybeSingle();
    if (admin.error) throw admin.error;
    if (!admin.data) return error("Admin access required", 403);
    if (request.method === "POST") {
      const body = await readJson(request);
      const result = await db.rpc("partner_support_reply", {
        p_actor: user.id, p_ticket: String(body.ticketId ?? ""), p_body: String(body.reply ?? ""),
        p_status: body.status ? String(body.status) : null,
        p_as_admin: true,
      });
      if (result.error) return error("Could not update ticket", 422);
      return json({ ok: true });
    }
    const ticketId = new URL(request.url).searchParams.get("ticketId");
    if (ticketId) {
      if (!/^[0-9a-f-]{36}$/i.test(ticketId)) return error("Invalid ticket ID", 422);
      const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
      if (!/^\d{1,8}$/.test(rawOffset)) return error("Invalid message offset", 422);
      const offset = Number(rawOffset);
      const ticket = await db.from("partner_support_tickets").select("*").eq("id", ticketId).maybeSingle();
      if (ticket.error) throw ticket.error;
      if (!ticket.data) return error("Ticket not found", 404);
      const messages = await db.from("partner_support_messages").select("id,sender,body,createdAt")
        .eq("ticketId", ticketId).order("createdAt", { ascending: false }).order("id", { ascending: false })
        .range(offset, offset + 199);
      if (messages.error) throw messages.error;
      return json({ ticket: ticket.data, messages: (messages.data ?? []).reverse(),
        nextOffset: messages.data?.length === 200 ? offset + 200 : null });
    }
    const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
    if (!/^\d{1,8}$/.test(rawOffset) || Number(rawOffset) > 10000000) return error("Invalid ticket offset", 422);
    const offset = Number(rawOffset);
    const tickets = await db.from("partner_support_tickets").select("*").order("updatedAt", { ascending: false })
      .order("id", { ascending: false }).range(offset, offset + 100);
    if (tickets.error) throw tickets.error;
    return json({ tickets: (tickets.data ?? []).slice(0, 100), nextOffset: (tickets.data ?? []).length > 100 ? offset + 100 : null });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Support request failed", 500);
  }
});
