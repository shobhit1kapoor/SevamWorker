import { AuthError, error, handleOptions, json, partnerContext, readJson } from "../_shared/partner.ts";

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;

  try {
    if (request.method !== "POST") return error("Method not allowed", 405);
    const { db, user } = await partnerContext(request);
    const body = await readJson(request);
    const subject = String(body.subject ?? "Partner support request");
    const description = String(body.description ?? "");
    const requestedCategory = String(body.category ?? "OTHER");

    const ticket = await db.from("support_tickets")
      .insert({
        customerId: user.id,
        category: "OTHER",
        priority: "MEDIUM",
        status: "OPEN",
        subject,
        description,
        updatedAt: new Date().toISOString(),
      })
      .select("*")
      .single();
    if (ticket.error) throw ticket.error;

    return json({ ticket: ticket.data, requestedCategory });
  } catch (cause) {
    if (cause instanceof AuthError) return error(cause.message, 401);
    return error(cause instanceof Error ? cause.message : "Support request failed", 500);
  }
});
