export async function sendCustomerJobCode(
  config: { accountSid: string; authToken: string; messagingServiceSid: string },
  phone: string, kind: string, code: string, fetcher: typeof fetch = fetch,
): Promise<boolean> {
  const label = kind === "START" ? "start" : "completion";
  const form = new URLSearchParams({
    To: phone,
    MessagingServiceSid: config.messagingServiceSid,
    Body: `Your Sevam job ${label} code is ${code}. Share it only with your service professional at the ${label} of the service. It expires in 5 minutes.`,
  });
  try {
    const response = await fetcher(`https://api.twilio.com/2010-04-01/Accounts/${config.accountSid}/Messages.json`, {
      method: "POST", redirect: "error", signal: AbortSignal.timeout(15000),
      headers: {
        Authorization: `Basic ${btoa(`${config.accountSid}:${config.authToken}`)}`,
        "Content-Type": "application/x-www-form-urlencoded",
      },
      body: form,
    });
    return response.ok;
  } catch {
    return false;
  }
}
