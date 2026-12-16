// Data-only messages pass through the Android session check before display.
export function fcmDataMessage(token: string, message: {
  title: string; body: string; data: Record<string, string>;
}) {
  return { message: {
    token,
    data: { ...message.data, title: message.title, body: message.body },
    android: { priority: "HIGH" },
  } };
}
