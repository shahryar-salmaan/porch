// An @username in a post, comment or message is shown as the person's name. The text keeps the
// username, so a changed name is right everywhere. Names are asked for together, once a visit;
// a username nobody has (or that you may not see) stays as it is written. MentionNames.kt does the same.
import { useSyncExternalStore } from 'react';

const names = new Map(); // username -> name, or '' when nobody was found
const waiting = new Set();
const listeners = new Set();
let ask = null;
let timer = null;
let version = 0;

const changed = () => { version += 1; for (const l of listeners) l(); };

/** How names are looked up: (usernames) => Promise<[{ username, display_name }]>, set by the app. */
export function namesFrom(fn) { ask = fn; }

/** People already on the screen (a chat's members, suggestions). */
export function knowNames(people) {
  let news = false;
  for (const p of people || []) {
    if (!p?.username || !p.display_name) continue;
    const u = p.username.toLowerCase();
    if (names.get(u) !== p.display_name) { names.set(u, p.display_name); news = true; }
  }
  if (news) changed();
}

async function look() {
  timer = null;
  const now = [...waiting].slice(0, 60);
  now.forEach((u) => waiting.delete(u));
  if (!now.length) return;
  if (waiting.size) timer = setTimeout(look, 150);
  const found = await ask(now).catch(() => null);
  if (!found) { now.forEach((u) => names.delete(u)); return; } // another try when it is shown again
  for (const u of now) if (!names.get(u)) names.set(u, '');
  for (const p of found) names.set((p.asked || p.username).toLowerCase(), p.display_name || ''); // asked: an old username leads to them too
  changed();
}

/** The name for a username, or null while it isn't known. */
export function mentionName(username) {
  const u = username.toLowerCase();
  if (u === 'everyone') return null;
  if (!names.has(u) && ask) {
    names.set(u, '');
    waiting.add(u);
    timer ||= setTimeout(look, 60);
  }
  return names.get(u) || null;
}

const MENTION = /(?<![\w@./-])@([a-z0-9][a-z0-9._-]{1,18}[a-z0-9])/gi;
/** One line of text with names instead of usernames (the chats list, a quoted message). */
export const plainNames = (text, chat = false) => (text && text.includes('@') ? text.replace(MENTION, (all, u) => { const n = mentionName(u); return n ? (chat ? '@' : '') + n : all; }) : text);

/** Draw again when names arrive. */
export function useMentionNames() {
  return useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l); }, () => version, () => version);
}
