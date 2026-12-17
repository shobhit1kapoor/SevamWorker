import { partnerCatalog, validPartnerSkills } from "../functions/_shared/partner_catalog.ts";

Deno.test("server catalog matches the Android category and service labels", async () => {
  const source = await Deno.readTextFile(new URL(
    "../../app/src/main/java/com/sevam/customer/partner/data/PartnerRepositories.kt", import.meta.url,
  ));
  const block = source.split("val skillsByCategory = mapOf(")[1]?.split("val workTypes")[0];
  if (!block) throw new Error("Android catalog not found");
  const android = Object.fromEntries([...block.matchAll(/"([^"]+)" to listOf\(([^)]*)\)/g)]
    .map((match) => [match[1], [...match[2].matchAll(/"([^"]+)"/g)].map((item) => item[1])]));
  if (Object.keys(android).length !== Object.keys(partnerCatalog).length) throw new Error("Category count differs");
  for (const [category, skills] of Object.entries(partnerCatalog)) {
    if (JSON.stringify(android[category]) !== JSON.stringify(skills)) throw new Error(`Catalog differs: ${category}`);
    if (!validPartnerSkills(category, [...skills])) throw new Error(`Valid skills rejected: ${category}`);
  }
  if (validPartnerSkills("Plumber", ["Daily cooking"]) || validPartnerSkills("Unknown", [])) {
    throw new Error("Invalid service accepted");
  }
});

Deno.test("operator rate readiness covers every canonical partner skill", async () => {
  const sql = await Deno.readTextFile(new URL(
    "../migrations/202612160055_partner_service_rates.sql", import.meta.url,
  ));
  const types: Record<string, string> = {
    Electrician: "ELECTRICAL", Plumber: "PLUMBING", "House Help": "CLEANING", "House Cooking": "COOKING",
    "Haircut/Grooming": "GROOMING", Labour: "LABOUR", Carpentry: "CARPENTRY", Miscellaneous: "OTHER",
    "Appliance Repair": "APPLIANCE_REPAIR", "Pest Control": "PEST_CONTROL",
  };
  for (const [category, skills] of Object.entries(partnerCatalog)) {
    const row = sql.match(new RegExp(`\\('${types[category]}', array\\[([^\\]]+)\\]\\)`));
    if (!row) throw new Error(`Missing rate category: ${category}`);
    const names = [...row[1].matchAll(/'((?:[^']|'')*)'/g)].map(match => match[1].replaceAll("''", "'"));
    if (JSON.stringify(names) !== JSON.stringify(skills)) throw new Error(`Rate catalog differs: ${category}`);
  }
});
