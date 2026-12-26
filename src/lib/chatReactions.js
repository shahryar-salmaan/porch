// Reactions on chat messages: { messageId: [{ message_id, profile_id, emoji }] }.
// What you just tapped is kept apart (`pending`: messageId -> { emoji }, null = taken away) until
// the server has saved it, so a reload that was already on its way can't make it flicker.
export function withMine(map, messageId, meId, emoji) {
  const now = map[messageId] || [];
  if ((now.find((r) => r.profile_id === meId)?.emoji || null) === emoji) return map;
  const others = now.filter((r) => r.profile_id !== meId);
  return { ...map, [messageId]: emoji ? [...others, { message_id: messageId, profile_id: meId, emoji }] : others };
}

export function withPending(map, pending, meId) {
  return Object.entries(pending).reduce((m, [id, p]) => withMine(m, Number(id), meId, p.emoji), map);
}

// Forget a finished tap, unless you have already tapped something else since.
export function settle(pending, messageId, tap) {
  if (pending[messageId] !== tap) return pending;
  const { [messageId]: _, ...rest } = pending;
  return rest;
}

/** What you can pick on a message: the usual five have a black tick after them. Your own set stays as you made it. */
export const forMessages = (set, usual) => (usual ? [...set, { kind: '✔️', emoji: '✔️' }] : set);
