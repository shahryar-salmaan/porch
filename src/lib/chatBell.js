// The red number on Chats: how many chats got something new since you last looked at the list. Looking at the list clears
// the number only: the chats stay unread there, and nobody is told anything. Kept in this browser, per profile.
// The Android app does the same (ChatBell.kt, same examples in both tests).
const KEY = 'porch-chats-looked:';

// The server's times have more than thousandths of a second, so they are compared as [thousandths, the digits after].
const parts = (at) => { const ms = Date.parse(at || ''); return Number.isNaN(ms) ? null : [ms, (/\.\d{3}(\d+)/.exec(at)?.[1] || '').padEnd(6, '0')]; };
const after = (a, b) => { const x = parts(a); const y = parts(b); return Boolean(x) && (!y || x[0] > y[0] || (x[0] === y[0] && x[1] > y[1])); };

/** Unread chats with something newer than `seen` (the newest message that stood in the list when you looked). */
export const freshChats = (chats, seen) => chats.filter((c) => Number(c.unread) > 0 && (!seen || after(c.last_message_at, seen))).length;

export const newestIn = (chats) => chats.reduce((best, c) => (after(c.last_message_at, best) ? c.last_message_at : best), null);

export function countChats(profile, chats, looking, store = globalThis.localStorage) {
  let seen = null;
  try {
    seen = store.getItem(KEY + profile);
    const newest = looking ? newestIn(chats) : null;
    if (newest && after(newest, seen)) { seen = newest; store.setItem(KEY + profile, newest); }
  } catch { /* storage is blocked: the number is simply every unread chat */ }
  return freshChats(chats, seen);
}
