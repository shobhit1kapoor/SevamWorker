// Data-only messages pass through the Android session check before display.
export function fcmDataMessage(token: string, message: {
  title: string; body: string; data: Record<string, string>;
}) {
  const data: Record<string, string> = { ...message.data, title: message.title, body: message.body };
  return { message: {
    token,
    data,
    android: { priority: "HIGH" },
  } };
}
