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

/** The choices you picked (older servers send only `mine`). */
export function chosenOf(poll) {
  if (poll.mine_all?.length) return poll.mine_all;
  return poll.mine != null ? [poll.mine] : [];
}

/** Percentages to show: pick-several polls show the share of voters who ticked each choice. */
export function pollShown(poll) {
  if (!poll.multi) return pollPercents(poll.counts);
  return poll.counts.map((n) => (poll.total ? Math.round((n * 100) / poll.total) : 0));
}

/** The poll after tapping choice i: single polls move or take back the vote, pick-several polls tick or untick. */
export function tappedLocally(poll, i) {
  if (!poll.multi) {
    const choice = poll.mine === i ? null : i;
    return { ...votedLocally(poll, choice), mine_all: choice == null ? [] : [choice] };
  }
  const counts = [...poll.counts];
  const now = new Set(chosenOf(poll));
  let total = poll.total;
  if (now.has(i)) { now.delete(i); counts[i] -= 1; if (!now.size) total -= 1; }
  else { if (!now.size) total += 1; now.add(i); counts[i] += 1; }
  const list = [...now].sort((a, b) => a - b);
  return { ...poll, counts, total, mine: list[0] ?? null, mine_all: list };
}
