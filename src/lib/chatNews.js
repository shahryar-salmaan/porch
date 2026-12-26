// Catching up in an open chat after the connection was away (ChatHistoryRefresh.kt on Android does the same).
// `block`: the newest messages after `upTo`, at most `limit` asked for. When so much was missed that some may be
// missing in between, the old ones go: the chat shows what is new, and older ones load again when you scroll up.
export const leavesHole = (block, limit, upTo) => block.length >= limit && block[0].id > upTo;
export function joinNews(have, block, limit, upTo) {
  if (!block.length) return have;
  const kept = leavesHole(block, limit, upTo) ? have.filter((m) => m.id < 0 || m.id >= block[0].id) : have;
  return [...new Map([...kept, ...block].map((m) => [m.id, m])).values()].sort((a, b) => a.id - b.id);
}
