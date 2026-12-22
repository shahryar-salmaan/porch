// Poll maths shared by the poll card (kept apart so it can be tested).

/** Whole percentages for each choice that always add up to 100 (largest remainder), or all 0. */
export function pollPercents(counts) {
  const total = counts.reduce((a, b) => a + b, 0);
  if (!total) return counts.map(() => 0);
  const raw = counts.map((n) => (n * 100) / total);
  const out = raw.map(Math.floor);
  let left = 100 - out.reduce((a, b) => a + b, 0);
  const order = raw.map((r, i) => [r - Math.floor(r), i]).sort((a, b) => b[0] - a[0]);
  for (const [, i] of order) { if (left <= 0) break; out[i] += 1; left -= 1; }
  return out;
}

/** The poll after you tap a choice, shown at once before the server answers. */
export function votedLocally(poll, choice) {
  const counts = [...poll.counts];
  let total = poll.total;
  if (poll.mine != null) { counts[poll.mine] -= 1; total -= 1; }
  if (choice != null) { counts[choice] += 1; total += 1; }
  return { ...poll, counts, total, mine: choice };
}
