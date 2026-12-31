// What you were writing in each chat, kept in this browser until you send it (the Android app does the same: Drafts).
// Never in the owner's view, never for a chat whose messages disappear, and gone when you sign out.
import { viewAs } from './viewAs.js';

const KEY = 'porch.draft.';
const key = (me, chat) => `${KEY}${me}:${chat}`;

export function draftOf(me, chat) {
  if (viewAs) return '';
  try { return localStorage.getItem(key(me, chat)) || ''; } catch { return ''; }
}

export function keepDraft(me, chat, text) {
  if (viewAs) return;
  try { if (text.trim()) localStorage.setItem(key(me, chat), text); else localStorage.removeItem(key(me, chat)); } catch { /* storage is off or full */ }
}

/** Its first line, for the chats list. */
export const draftLine = (me, chat) => draftOf(me, chat).trim().split('\n')[0].trim();

export function forgetDrafts() {
  try { Object.keys(localStorage).filter((k) => k.startsWith(KEY)).forEach((k) => localStorage.removeItem(k)); } catch { /* storage is off */ }
}
