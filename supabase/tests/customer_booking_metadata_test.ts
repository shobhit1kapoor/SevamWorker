import { partnerBookingMetadata } from "../../docs/integrations/customer-booking-metadata.ts";

Deno.test("customer booking metadata validates catalog and supported enum values", () => {
  const valid = partnerBookingMetadata({ category: "Plumber", serviceName: "Tap repair", city: " Pune ", area: "Kothrud" });
  if (valid?.type !== "PLUMBING" || valid.city !== "Pune") throw new Error("Valid booking rejected");
  for (const input of [
    { category: "Plumber", serviceName: "Daily cooking", city: "Pune", area: "Kothrud" },
    { category: "Unknown", serviceName: "Daily cooking", city: "Pune", area: "Kothrud" },
    { category: "Plumber", serviceName: "Tap repair", city: "Pune", area: "" },
  ]) if (partnerBookingMetadata(input)) throw new Error("Invalid booking accepted");
  if (partnerBookingMetadata({ category: "House Cooking", serviceName: "Daily cooking", city: "Pune", area: "Kothrud" })?.type !== "COOKING") {
    throw new Error("Cooking booking rejected");
  }
});
