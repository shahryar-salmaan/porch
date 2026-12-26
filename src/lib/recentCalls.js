/**
 * Calls with the same person right after each other become one row, like on any phone; missed ones stay apart from answered ones.
 * Android does the same (`groupCalls` in RecentCalls.kt).
 */
export function groupCalls(calls) {
  const rows = [];
  for (const c of calls) {
    const last = rows[rows.length - 1];
    if (last && last.chat_id === c.chat_id && last.mine === c.mine && last.answered === c.answered) { last.times += 1; last.seconds = (last.seconds || 0) + (c.seconds || 0); }
    else rows.push({ ...c, times: 1 });
  }
  return rows;
}
