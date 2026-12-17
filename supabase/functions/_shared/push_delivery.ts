export async function collectPages<T>(fetchPage: (offset: number, size: number) => Promise<T[]>, size = 500): Promise<T[]> {
  const rows: T[] = [];
  for (let offset = 0;; offset += size) {
    const page = await fetchPage(offset, size);
    rows.push(...page);
    if (page.length < size) return rows;
  }
}

export async function mapConcurrent<T, R>(items: T[], concurrency: number, run: (item: T) => Promise<R>): Promise<R[]> {
  if (concurrency < 1) throw new Error("Invalid concurrency");
  const results = new Array<R>(items.length);
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(concurrency, items.length) }, async () => {
    while (next < items.length) {
      const index = next++;
      results[index] = await run(items[index]);
    }
  }));
  return results;
}
