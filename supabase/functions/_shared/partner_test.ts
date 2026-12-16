import { jobDto, normalizePartnerSupportCategory } from "./partner.ts";

Deno.test("partner support categories map common labels to supported categories", () => {
  if (normalizePartnerSupportCategory("Help & Support") !== "GENERAL") throw new Error("Help label was not normalized");
  if (normalizePartnerSupportCategory("payout") !== "PAYMENT") throw new Error("Payout label was not normalized");
  if (normalizePartnerSupportCategory("job issue") !== "JOB") throw new Error("Job issue label was not normalized");
  if (normalizePartnerSupportCategory("not-a-real-category") !== null) throw new Error("Unsupported category was accepted");
});

Deno.test("unaccepted jobs do not reveal customer identity or exact address", () => {
  const dto = jobDto(
    { id: "job-1", type: "PLUMBING", address: "12 Private Street, Flat 8", status: "PENDING" },
    { name: "Amit Sharma", phone: "+919000000001" },
  );

  if (dto.customerName !== "Customer") throw new Error("Customer name leaked before acceptance");
  if (dto.customerPhone !== "") throw new Error("Customer phone leaked before acceptance");
  if (dto.fullAddress !== "Full address available after accepting") throw new Error("Exact address leaked before acceptance");
  if (dto.customerArea.includes("Private Street")) throw new Error("Street address leaked before acceptance");
});

Deno.test("active assigned jobs reveal contact details for coordination", () => {
  const dto = jobDto(
    { id: "job-2", type: "PLUMBING", address: "12 Private Street, Flat 8", status: "ACCEPTED" },
    { name: "Amit Sharma", phone: "+919000000001" },
    null,
    true,
  );

  if (dto.customerName !== "Amit Sharma") throw new Error("Active job customer name missing");
  if (dto.customerPhone !== "+919000000001") throw new Error("Active job customer phone missing");
  if (dto.fullAddress !== "12 Private Street, Flat 8") throw new Error("Active job exact address missing");
});
