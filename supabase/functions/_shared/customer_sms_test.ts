import { sendCustomerJobCode } from "./customer_sms.ts";

const config = { accountSid: "ACfixture", authToken: "fixture", messagingServiceSid: "MGfixture" };
Deno.test("customer SMS uses the registered destination and messaging service", async () => {
  const sent = await sendCustomerJobCode(config, "+919000000001", "START", "123456", (_url, init) => {
    const form = init?.body as URLSearchParams;
    if (form.get("To") !== "+919000000001" || form.get("MessagingServiceSid") !== "MGfixture" ||
      !form.get("Body")?.includes("start code is 123456") || init?.redirect !== "error") {
      throw new Error("Invalid SMS request");
    }
    return Promise.resolve(new Response(null, { status: 201 }));
  });
  if (!sent) throw new Error("SMS request failed");
});

Deno.test("customer SMS reports provider rejection and network failure", async () => {
  for (const fetcher of [
    () => Promise.resolve(new Response(null, { status: 429 })),
    () => Promise.reject(new Error("network")),
  ]) {
    if (await sendCustomerJobCode(config, "+919000000001", "COMPLETION", "654321", fetcher)) {
      throw new Error("Failed delivery reported success");
    }
  }
});
