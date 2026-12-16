import { collectPages, mapConcurrent } from "./push_delivery.ts";

Deno.test("pagination includes all rows and handles exact page boundaries", async () => {
  const source = Array.from({ length: 1200 }, (_, i) => i);
  const result = await collectPages((offset, size) => Promise.resolve(source.slice(offset, offset + size)), 100);
  if (result.length !== source.length || result.some((value, index) => value !== index)) {
    throw new Error("Pagination lost rows");
  }
});

Deno.test("delivery limits concurrency and preserves result order", async () => {
  let active = 0, peak = 0;
  const result = await mapConcurrent([1, 2, 3, 4, 5], 2, async (value) => {
    active++;
    peak = Math.max(peak, active);
    await new Promise((resolve) => setTimeout(resolve, 1));
    active--;
    return value * 2;
  });
  if (peak !== 2 || result.join(",") !== "2,4,6,8,10") throw new Error("Invalid delivery scheduling");
});
