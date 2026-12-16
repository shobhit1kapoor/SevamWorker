import { validKycFile } from "./kyc_file.ts";

function assert(value: boolean) { if (!value) throw new Error("KYC validation failed"); }
const encode = (value: string) => new TextEncoder().encode(value);

Deno.test("KYC structural checks reject truncated and mislabeled files", () => {
  const png = Uint8Array.from(atob("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/aX8AAAAASUVORK5CYII="), c => c.charCodeAt(0));
  assert(validKycFile(png, "image/png"));
  assert(!validKycFile(png.subarray(0, 8), "image/png"));
  assert(!validKycFile(png.subarray(0, png.length - 1), "image/png"));
  assert(!validKycFile(png, "image/jpeg"));
  assert(!validKycFile(new Uint8Array([255, 216, 255, 217]), "image/jpeg"));
  assert(!validKycFile(encode("%PDF-1.7"), "application/pdf"));
  assert(validKycFile(encode("%PDF-1.7\nstartxref\n12\n%%EOF\n"), "application/pdf"));
});
