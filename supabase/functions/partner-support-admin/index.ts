import { AuthError, error, handleOptions, json, readJson, requestBodyError, requireUser, serviceClient } from "../_shared/partner.ts";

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
      const ticket = await db.from("partner_support_tickets").select("*").eq("id", ticketId).maybeSingle();
      if (ticket.error) throw ticket.error;
      if (!ticket.data) return error("Ticket not found", 404);
      const messages = await db.from("partner_support_messages").select("id,sender,body,createdAt")
        .eq("ticketId", ticketId).order("createdAt").order("id").limit(200);
      if (messages.error) throw messages.error;
      return json({ ticket: ticket.data, messages: messages.data ?? [] });
    }
    const tickets = await db.from("partner_support_tickets").select("*").order("updatedAt", { ascending: false }).limit(100);
    if (tickets.error) throw tickets.error;
    return json({ tickets: tickets.data ?? [] });
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error("Support request failed", 500);
  }
});
