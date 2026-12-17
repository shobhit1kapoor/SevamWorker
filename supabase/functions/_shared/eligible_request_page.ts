// Scan a bounded number of source rows, retaining the source cursor rather
// than the number of matches. This also allows sparse pages to be resumed.
export async function eligibleRequestPage<T>(
  offset: number,
  fetchBatch: (offset: number, size: number) => Promise<T[]>,
  filterBatch: (rows: T[]) => Promise<T[]>,
): Promise<{ rows: T[]; nextOffset: number | null }> {
  const rows: T[] = [];
  let cursor = offset;
  for (let batch = 0; batch < 10; batch++) {
    const source = await fetchBatch(cursor, 51);
    const page = source.slice(0, 50);
    const eligible = new Set(await filterBatch(page));
    for (const item of page) {
      cursor++;
      if (eligible.has(item)) rows.push(item);
      if (rows.length === 50) {
        return { rows, nextOffset: cursor < offset + batch * 50 + source.length ? cursor : null };
      }
    }
    if (source.length <= 50) return { rows, nextOffset: null };
  }
  return { rows, nextOffset: cursor };
}
