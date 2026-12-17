import { assertEquals } from "jsr:@std/assert@1";
import { eligibleRequestPage } from "./eligible_request_page.ts";

const source = Array.from({ length: 740 }, (_, i) => i);
const fetchBatch = (offset: number, size: number) => Promise.resolve(source.slice(offset, offset + size));

Deno.test("scans past ineligible rows and resumes using the source cursor", async () => {
  const filter = (rows: number[]) => Promise.resolve(rows.filter(n => n >= 60 && n % 2 === 0));
  const first = await eligibleRequestPage(0, fetchBatch, filter);
  assertEquals(first.rows.length, 50);
  assertEquals(first.rows[0], 60);
  assertEquals(first.rows[49], 158);
  assertEquals(first.nextOffset, 159);
  const second = await eligibleRequestPage(first.nextOffset!, fetchBatch, filter);
  assertEquals(second.rows[0], 160);
});

Deno.test("bounds sparse scans without losing the remaining source", async () => {
  const filter = (rows: number[]) => Promise.resolve(rows.filter(n => n === 700));
  const first = await eligibleRequestPage(0, fetchBatch, filter);
  assertEquals(first, { rows: [], nextOffset: 500 });
  assertEquals(await eligibleRequestPage(first.nextOffset!, fetchBatch, filter), { rows: [700], nextOffset: null });
});

Deno.test("does not advertise a cursor after the last row", async () => {
  const result = await eligibleRequestPage(0, (offset, size) => Promise.resolve(source.slice(0, 50).slice(offset, offset + size)),
    rows => Promise.resolve(rows));
  assertEquals(result.nextOffset, null);
});
