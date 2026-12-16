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
