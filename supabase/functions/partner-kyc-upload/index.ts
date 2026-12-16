import { partnerAccessError, error, handleOptions, json, partnerContext } from "../_shared/partner.ts";
import { BodyTooLargeError, readBoundedBody } from "../_shared/bounded_body.ts";

const MAX_BYTES = 10 * 1024 * 1024;
const mimeToExtension: Record<string, string> = {
  "image/jpeg": "jpg",
  "image/png": "png",
  "application/pdf": "pdf",
};

Deno.serve(async (request) => {
  const options = handleOptions(request);
  if (options) return options;
  if (request.method !== "POST") return error("Method not allowed", 405);

  try {
    const { db, worker } = await partnerContext(request);
    if (request.headers.get("X-Kyc-Notice-Version") !== "2026-12-v1") {
      return error("Review and acknowledge the KYC notice before uploading", 422);
    }
    const closure = await db.from("partner_closure_requests").select("status").eq("workerId", worker.id).maybeSingle();
    if (closure.error) throw closure.error;
    if (closure.data && ["REQUESTED", "REVIEWED"].includes(closure.data.status)) return error("Account closure is pending", 409);
    if (["UNDER_REVIEW", "APPROVED"].includes(String(worker.approvalStatus))) {
      return error("Documents cannot be replaced while your application is under review or approved", 409);
    }
    const documentType = request.headers.get("X-Kyc-Document-Type") ?? "";
    const idType = request.headers.get("X-Kyc-Id-Type") ?? "Aadhaar";
    const contentType = request.headers.get("X-File-Content-Type") ?? "";
    const extension = mimeToExtension[contentType];
    if (!["id", "selfie", "address"].includes(documentType) || !extension) {
      return error("Unsupported document type or file format", 415);
    }
    if (documentType === "selfie" && extension === "pdf") {
      return error("A selfie must be a JPG or PNG image", 415);
    }
    if (documentType === "id" && !["Aadhaar", "PAN", "Voter ID", "Driving License"].includes(idType)) {
      return error("Unsupported identity document type", 400);
    }

    const bytes = await readBoundedBody(request, MAX_BYTES);
    if (!bytes.length || bytes.length > MAX_BYTES) return error("File must be between 1 byte and 10 MB", 413);
    if (!hasExpectedSignature(bytes, contentType)) return error("File content does not match its declared format", 415);

    const acknowledgement = await db.from("partner_kyc_notice_acknowledgements").insert({
      workerId: worker.id, noticeVersion: "2026-12-v1", documentType,
    });
    if (acknowledgement.error) throw acknowledgement.error;

    const objectPath = `${worker.id}/${documentType}/${crypto.randomUUID()}.${extension}`;
    // Persist cleanup intent before storage writes so interrupted uploads are recoverable.
    const queued = await db.from("partner_kyc_cleanup").insert({ path: objectPath });
    if (queued.error) throw queued.error;
    const upload = await db.storage.from("worker-kyc").upload(
      objectPath,
      bytes,
      { contentType, upsert: false },
    );
    if (upload.error) throw upload.error;

    const saved = await db.rpc("partner_save_kyc", {
      p_worker_id: worker.id,
      p_id_type: documentType === "id" ? idType : null,
      p_status: null,
      p_document_type: documentType,
      p_object_path: objectPath,
      p_submitted_at: null,
    });
    if (saved.error) {
      return error("Document could not be attached. Refresh your review status and retry.", 409);
    }

    // If this fails, the cleanup worker still protects attached documents.
    await db.from("partner_kyc_cleanup").delete().eq("path", objectPath);
    return json({ documentType, uploaded: true });
  } catch (cause) {
    const accessError = partnerAccessError(cause);
    if (accessError) return accessError;
    if (cause instanceof BodyTooLargeError) return error("File must be between 1 byte and 10 MB", 413);
    return error("KYC upload failed", 500);
  }
});

function hasExpectedSignature(bytes: Uint8Array, contentType: string): boolean {
  if (contentType === "image/jpeg") return bytes.length >= 3 && bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff;
  if (contentType === "image/png") {
    return bytes.length >= 8 && [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a].every((value, index) => bytes[index] === value);
  }
  if (contentType === "application/pdf") return bytes.length >= 5 && new TextDecoder().decode(bytes.subarray(0, 5)) === "%PDF-";
  return false;
}
