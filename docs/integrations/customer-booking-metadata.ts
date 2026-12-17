// When copied into sevam-web, change this import to "./partner_catalog".
import { partnerCatalog } from "../../supabase/functions/_shared/partner_catalog.ts";

// Requires migration 202612160045 and matching customer Prisma enum values.
const customerJobTypes = {
  Plumber: "PLUMBING",
  Electrician: "ELECTRICAL",
  "House Help": "CLEANING",
  Carpentry: "CARPENTRY",
  "Appliance Repair": "APPLIANCE_REPAIR",
  Miscellaneous: "OTHER",
  "House Cooking": "COOKING",
  Labour: "LABOUR",
  "Haircut/Grooming": "GROOMING",
  "Pest Control": "PEST_CONTROL",
} as const;

export function partnerBookingMetadata(input: unknown) {
  if (!input || typeof input !== "object" || Array.isArray(input)) return null;
  const { category, serviceName, city, area } = input as Record<string, unknown>;
  if (typeof category !== "string" || typeof serviceName !== "string" ||
    typeof city !== "string" || typeof area !== "string") return null;
  if (!Object.hasOwn(customerJobTypes, category) || !Object.hasOwn(partnerCatalog, category)) return null;
  const cleanCity = city.trim(), cleanArea = area.trim();
  if (!partnerCatalog[category].includes(serviceName) || !cleanCity || !cleanArea ||
    cleanCity.length > 120 || cleanArea.length > 200) return null;
  return { type: customerJobTypes[category as keyof typeof customerJobTypes], serviceName, city: cleanCity, area: cleanArea };
}
