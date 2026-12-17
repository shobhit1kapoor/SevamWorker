import { partnerAccessError, error, handleOptions, json, normalizePartnerSupportCategory, partnerContext, readJson, requestBodyError } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "GET" && request.method !== "POST") return error("Method not allowed", 405);
    const { db, worker, user } = await partnerContext(request);

    if (request.method === "GET") {
      const ticketId = new URL(request.url).searchParams.get("ticketId");
      if (ticketId) {
        const rawOffset = new URL(request.url).searchParams.get("offset") ?? "0";
        if (!/^\d{1,8}$/.test(rawOffset)) return error("Invalid message offset", 422);
        const offset = Number(rawOffset);
        if (!/^[0-9a-f-]{36}$/i.test(ticketId)) return error("Invalid ticket ID", 422);
        const owned = await db.from("partner_support_tickets").select("id,description,status")
          .eq("id", ticketId).eq("workerId", worker.id).maybeSingle();
        if (owned.error) throw owned.error;
        if (!owned.data) return error("Ticket not found", 404);
        const messages = await db.from("partner_support_messages").select("id,sender,body,createdAt")
          .eq("ticketId", ticketId).order("createdAt", { ascending: false }).order("id", { ascending: false })
          .range(offset, offset + 199);
        if (messages.error) throw messages.error;
        return json({ ticket: owned.data, messages: (messages.data ?? []).reverse(),
          nextOffset: messages.data?.length === 200 ? offset + 200 : null });
      }
      const tickets = await db.from("partner_support_tickets")
        .select("id,category,subject,description,status,createdAt,updatedAt")
        .eq("workerId", worker.id)
        .order("createdAt", { ascending: false })
        .limit(50);
      if (tickets.error) throw tickets.error;
      return json({ tickets: tickets.data ?? [] });
    }

    const body = await readJson(request);
    if (body.ticketId) {
      const result = await db.rpc("partner_support_reply", {
        p_actor: user.id, p_ticket: String(body.ticketId), p_body: String(body.reply ?? ""),
      });
      if (result.error) return error(result.error.message === "Ticket not found" ? "Ticket not found" : "Could not send reply", 422);
      return json({ ok: true });
    }
    const category = normalizePartnerSupportCategory(body.category);
    if (!category) {
      return error("Choose a valid support category", 422);
    }
    const subject = String(body.subject ?? "Partner support request").trim();
    const description = String(body.description ?? "").trim();
    if (subject.length < 3 || subject.length > 160) return error("Subject must be 3 to 160 characters", 422);
    if (!description || description.length > 4000) return error("Description is required and must be at most 4000 characters", 422);

    const ticket = await db.from("partner_support_tickets")
      .insert({
        workerId: worker.id,
        category,
        status: "OPEN",
        subject,
        description,
        updatedAt: new Date().toISOString(),
      })
      .select("id,category,subject,description,status,createdAt,updatedAt")
      .single();
    if (ticket.error) throw ticket.error;

    return json({ ticket: ticket.data }, 201);
  } catch (cause) {
    const bodyError = requestBodyError(cause);
    if (bodyError) return bodyError;
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    return error("Support request failed", 500);
  }
});
