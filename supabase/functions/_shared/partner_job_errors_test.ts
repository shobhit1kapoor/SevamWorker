import { jobActionFailure } from "./partner_job_errors.ts";

Deno.test("job action maps price and eligibility guards to conflicts", () => {
  for (const message of ["A valid unchanged job price is required for acceptance",
    "A positive job price is required before completion", "Booked partner earnings require financial reconciliation",
    "Job is outside the worker selected services", "Job is outside the worker service category", "Job location is unavailable"]) {
    if (jobActionFailure(message)?.status !== 409) throw new Error(`Unexpected response for ${message}`);
  }
});

Deno.test("job action preserves OTP errors and hides unknown database failures", () => {
  if (jobActionFailure("Job quote changed")?.status !== 409) throw new Error("Stale quote not mapped");
  if (jobActionFailure("Invalid OTP")?.status !== 422 || jobActionFailure("unexpected database error") !== null) {
    throw new Error("Unexpected error mapping");
  }
});
