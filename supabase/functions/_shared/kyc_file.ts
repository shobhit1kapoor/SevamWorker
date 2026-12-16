// Structural checks reject truncated files; reviewers must still treat uploads as untrusted.
export function validKycFile(bytes: Uint8Array, type: string): boolean {
  if (type === "image/png") {
    const signature = [137, 80, 78, 71, 13, 10, 26, 10];
    if (bytes.length < 33 || !signature.every((v, i) => bytes[i] === v)) return false;
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    let offset = 8, header = false, image = false;
    while (offset + 12 <= bytes.length) {
      const size = view.getUint32(offset);
      if (size > bytes.length - offset - 12) return false;
      const name = String.fromCharCode(...bytes.subarray(offset + 4, offset + 8));
      if (!header && (name !== "IHDR" || size !== 13 || !view.getUint32(offset + 8) || !view.getUint32(offset + 12))) return false;
      if (header && name === "IHDR") return false;
      if (name === "IHDR") header = true;
      if (name === "IDAT" && size > 0) image = true;
      offset += size + 12;
      if (name === "IEND") return size === 0 && header && image && offset === bytes.length;
    }
    return false;
  }
  if (type === "image/jpeg") {
    if (bytes.length < 12 || bytes[0] !== 255 || bytes[1] !== 216 ||
      bytes[bytes.length - 2] !== 255 || bytes[bytes.length - 1] !== 217) return false;
    let offset = 2, frame = false;
    while (offset + 3 < bytes.length) {
      if (bytes[offset++] !== 255) return false;
      while (bytes[offset] === 255) offset++;
      const marker = bytes[offset++];
      if (marker === 218) return frame && offset + 2 < bytes.length - 2;
      if (marker === 0 || marker === 216 || marker === 217 || offset + 2 > bytes.length) return false;
      const size = (bytes[offset] << 8) | bytes[offset + 1];
      if (size < 2 || offset + size > bytes.length) return false;
      if ([192, 193, 194, 195].includes(marker)) {
        if (size < 8 || !(bytes[offset + 3] | bytes[offset + 4]) || !(bytes[offset + 5] | bytes[offset + 6])) return false;
        frame = true;
      }
      offset += size;
    }
    return false;
  }
  if (type === "application/pdf") {
    const decoder = new TextDecoder("latin1");
    const start = decoder.decode(bytes.subarray(0, 8));
    const end = decoder.decode(bytes.subarray(Math.max(0, bytes.length - 1024)));
    return /^%PDF-[12]\.\d/.test(start) && /startxref\s+\d+\s+%%EOF\s*$/.test(end);
  }
  return false;
}
