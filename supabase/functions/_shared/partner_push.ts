export const jobCategoriesByType: Record<string, string[]> = {
  PLUMBING: ["Plumber"],
  ELECTRICAL: ["Electrician"],
  CLEANING: ["House Help"],
  COOKING: ["House Cooking"],
  LABOUR: ["Labour"],
  CARPENTRY: ["Carpentry"],
  GROOMING: ["Haircut/Grooming"],
  APPLIANCE_REPAIR: ["Appliance Repair"],
  AC_REPAIR: ["Appliance Repair"],
  PEST_CONTROL: ["Pest Control"],
  OTHER: ["Miscellaneous"],
  MISCELLANEOUS: ["Miscellaneous"],
};

export interface PartnerPushWorker {
  primaryCategory?: unknown;
  city?: unknown;
  area?: unknown;
  jobCity?: unknown;
  jobArea?: unknown;
  workPreferences?: unknown;
  notificationPreferences?: unknown;
}

export function isWorkerEligibleForJob(
  worker: PartnerPushWorker,
  jobType: unknown,
  jobServiceName?: unknown,
): boolean {
  const categories = jobCategoriesByType[String(jobType ?? "").toUpperCase()];
  if (!categories) return false;
  const requestedService = normalizeService(jobServiceName);
  const preferences = asObject(worker.workPreferences);
  const extra = asObject(preferences.additionalServices);
  const selections = categories.flatMap((category) => {
    const skills = category === worker.primaryCategory ? preferences.selectedSkills : extra[category];
    return Array.isArray(skills) ? skills.map(normalizeService).filter(Boolean) : [];
  });
  const selectedSkills = selections;
  if (!requestedService || !selectedSkills.some((skill) => containsServicePhrase(requestedService, skill))) return false;
  return matchesJobLocation(worker);
}

export function wantsNewJobPush(worker: PartnerPushWorker): boolean {
  const preferences = asObject(worker.notificationPreferences);
  if (preferences.jobRequests === false) return false;
  return matchesJobLocation(worker);
}

function matchesJobLocation(worker: PartnerPushWorker): boolean {
  const serviceArea = String(asObject(worker.workPreferences).serviceArea ?? "");
  const jobCity = String(worker.jobCity ?? "").trim();
  const jobArea = String(worker.jobArea ?? "").trim();
  if (jobCity) {
    if (!sameLocation(worker.city, jobCity)) return false;
    return !jobArea || areaMatches(worker.area, jobArea) || areaMatches(serviceArea, jobArea);
  }
  return Boolean(jobArea) && (
    areaMatches(worker.city, jobArea) ||
    areaMatches(worker.area, jobArea) ||
    areaMatches(serviceArea, jobArea)
  );
}

function asObject(value: unknown): Record<string, unknown> {
  return value && typeof value === "object" && !Array.isArray(value)
    ? value as Record<string, unknown>
    : {};
}

function normalizeLocation(value: unknown): string {
  return String(value ?? "").toLowerCase().replace(/[^a-z0-9\u0080-\u{10ffff}]+/gu, "");
}

function normalizeService(value: unknown): string {
  return String(value ?? "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
}

function containsServicePhrase(service: string, skill: string): boolean {
  const candidate = skill === "vegetarian" ? service.replace(/\bnon vegetarian\b/g, "nonvegetarian") : service;
  return Boolean(skill) && ` ${candidate} `.includes(` ${skill} `);
}

function sameLocation(left: unknown, right: unknown): boolean {
  const normalized = normalizeLocation(left);
  return Boolean(normalized) && normalized === normalizeLocation(right);
}

function areaMatches(available: unknown, requested: string): boolean {
  const availableArea = normalizeLocation(available);
  const requestedArea = normalizeLocation(requested);
  if (!availableArea || !requestedArea) return false;
  return availableArea.includes(requestedArea) || requestedArea.includes(availableArea);
}
export function wantsInboxPush(eventKey: string, preferences: unknown): boolean {
  const prefs = asObject(preferences);
  const key = eventKey.split(":", 1)[0];
  const preference: Record<string, string> = {
    review: "accountUpdates", support: "accountUpdates", progress: "jobUpdates",
    completed: "earnings", settlement: "earnings", release: "jobUpdates", announcement: "promotions",
  };
  const setting = preference[key];
  if (!setting) return false;
  return typeof prefs[setting] === "boolean" ? prefs[setting] as boolean : setting !== "promotions";
}

