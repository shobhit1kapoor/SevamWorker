export function jobActionFailure(message: string): { message: string; status: number } | null {
  if (message.includes("Invalid release reason")) return { message: "Select a valid release reason.", status: 422 };
  if (message.includes("requires customer OTP verification")) return { message: "Customer OTP verification is required.", status: 409 };
  if (message.includes("Job quote changed")) return { message: "The job quote changed. Refresh and review it before accepting.", status: 409 };
  if (message.includes("not approved")) return { message: "Admin approval is required before taking a job", status: 403 };
  if (message.includes("Worker account unavailable")) return { message: "This account is unavailable. Contact support.", status: 403 };
  if (message.includes("offline")) return { message: "Go online before accepting a job", status: 409 };
  if (message.includes("earnings policy") || message.includes("earnings agreement")) {
    return { message: "Earnings are not configured for this job. Contact support.", status: 409 };
  }
  if (message.includes("job price is required") || message.includes("financial reconciliation")) {
    return { message: "This job's price needs review. Contact support.", status: 409 };
  }
  if (message.includes("not found")) return { message: "Job not found", status: 404 };
  if (message.includes("not assigned")) return { message: "Job is not assigned to this worker", status: 403 };
  if (message.includes("already rejected")) return { message: "You already rejected this job", status: 409 };
  if (message.includes("OTP")) return { message, status: 422 };
  if (message.includes("outside the worker") || message.includes("location is unavailable")) {
    return { message: "This job is outside your approved services or area.", status: 409 };
  }
  if (message.includes("already assigned") || message.includes("Invalid job transition")) return { message, status: 409 };
  if (message.includes("Unsupported action")) return { message, status: 400 };
  return null;
}
