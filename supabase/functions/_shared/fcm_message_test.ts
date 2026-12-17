import { fcmDataMessage } from "./fcm_message.ts";

Deno.test("partner pushes are data-only so Android can check its session", () => {
  const payload = fcmDataMessage("token", {
    title: "Sevam update", body: "Open the app", data: { type: "PARTNER_INBOX", inboxId: "123", userId: "worker-a" },
  });
  if ("notification" in payload.message || "notification" in payload.message.android ||
    payload.message.data.inboxId !== "123" || payload.message.data.userId !== "worker-a" || payload.message.data.title !== "Sevam update" ||
    payload.message.android.priority !== "HIGH") throw new Error("Unexpected FCM payload");
});
