export const partnerCatalog: Record<string, readonly string[]> = {
  "Electrician": ["Wiring", "Fan install", "Light fitting", "Geyser repair", "MCB repair"],
  "Plumber": ["Pipe repair", "Tap repair", "Leak repair", "Drain cleaning", "Bathroom fitting", "Water tank cleaning", "Toilet repair"],
  "House Help": ["Daily cleaning", "Deep cleaning", "Dish washing", "Laundry", "Senior help"],
  "House Cooking": ["Daily cooking", "One-time cooking", "Vegetarian", "Non-vegetarian", "North Indian", "South Indian"],
  "Haircut/Grooming": ["Men's haircut", "Women's haircut", "Facial", "Massage", "Mehendi", "Waxing"],
  "Labour": ["Loading", "Unloading", "House shifting", "Gardening", "Construction help"],
  "Carpentry": ["Furniture repair", "Door repair", "Cabinet repair", "Shelf installation", "Furniture assembly"],
  "Miscellaneous": ["Small repairs", "Appliance shifting", "Errand help", "General home assistance", "Other custom service"],
  "Appliance Repair": ["AC service", "Washing machine repair", "Refrigerator repair", "Microwave repair", "RO repair"],
  "Pest Control": ["General pest control", "Cockroach control", "Ant control", "Bed bug treatment", "Kitchen pest treatment"],
};

export function validPartnerSkills(category: string, skills: string[]): boolean {
  if (!Object.hasOwn(partnerCatalog, category)) return false;
  const allowed = partnerCatalog[category];
  return Boolean(allowed && skills.every((skill) => allowed.includes(skill)));
}

export function validAdditionalServices(value: unknown, primary: string): Record<string, string[]> | null {
  if (value === undefined || value === null) return {};
  if (typeof value !== "object" || Array.isArray(value)) return null;
  const result: Record<string, string[]> = {};
  for (const [category, skills] of Object.entries(value)) {
    if (category === primary || !Array.isArray(skills) || !skills.every((skill) => typeof skill === "string") ||
      !validPartnerSkills(category, skills)) return null;
    if (skills.length) result[category] = [...new Set(skills)];
  }
  return result;
}
