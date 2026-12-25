// The chats list, asking only for what changed (database update 133). The same rules as in the Android app (ChangedChats.kt).

/** Requests wait at the bottom; then the newest first. */
const order = (a, b) => (a.request_state === 'pending') - (b.request_state === 'pending')
  || (a.last_message_at < b.last_message_at ? 1 : a.last_message_at > b.last_message_at ? -1 : 0);

/** `had`: { chats, marks } the question was asked with. Returns the same, brought up to date. */
export function withChanges(had, { rows = [], marks = {}, gone = [] }) {
  if (!rows.length && !gone.length) return had;
  const out = new Set([...gone, ...rows.map((c) => c.id)]);
  const kept = Object.fromEntries(Object.entries(had.marks).filter(([id]) => !out.has(id)));
  return { chats: [...had.chats.filter((c) => !out.has(c.id)), ...rows].sort(order), marks: { ...kept, ...marks } };
}
