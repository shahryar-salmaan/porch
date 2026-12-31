import { canForward } from './forward.js';

// Several messages at once: "Select messages" in a message's menu, then click the others; copy, forward or unsend them
// together. The app has the same rules (PickMessages.kt, same examples in both tests).

/** More than this at once and the server would think a script is sending. */
export const MOST_PICKED = 30;

/** Only what is really there and stays: not one on its way, a line about the group, or one that was unsent. */
export const canPick = (m, now = Date.now()) => Boolean(m && m.id > 0 && !m.deleted_at && m.kind !== 'system' && !(m.expires_at && new Date(m.expires_at) <= now));

/** One tap: the picked ids after it. null = nothing is picked any more; the same list again = no more fit. */
export function tapPick(ids, id) {
  if (ids.includes(id)) { const left = ids.filter((x) => x !== id); return left.length ? left : null; }
  return ids.length >= MOST_PICKED ? ids : [...ids, id];
}

/** The words of the picked messages, oldest first. With more than one writer each line says whose it is. */
export function pickedWords(picked, name) {
  const words = picked.filter((m) => m.body?.trim());
  const names = new Set(words.map((m) => m.sender_id)).size > 1;
  return words.map((m) => (names ? `${name(m.sender_id)}: ${m.body}` : m.body)).join('\n');
}

/** What can be done with all of them. */
export const pickedCan = (picked, meId) => ({
  copy: picked.some((m) => m.body?.trim()),
  forward: picked.length > 0 && picked.every(canForward),
  unsend: picked.length > 0 && picked.every((m) => m.sender_id === meId),
});
