import { AuthError, error, handleOptions, json, normalizePartnerSupportCategory, partnerContext, readJson } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "GET" && request.method !== "POST") return error("Method not allowed", 405);
    const { db, worker } = await partnerContext(request);

    if (request.method === "GET") {
      const tickets = await db.from("partner_support_tickets")
        .select("id,category,subject,description,status,createdAt,updatedAt")
        .eq("workerId", worker.id)
        .order("createdAt", { ascending: false })
        .limit(50);
      if (tickets.error) throw tickets.error;
      return json({ tickets: tickets.data ?? [] });
    }

    const body = await readJson(request);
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
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Support request failed", 500);
  }
});
