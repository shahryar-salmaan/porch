// Muted words: a private list per profile (database update 060). Posts and comments that
// contain one are folded away for you, with "Show anyway". Whole words only, any case,
// so muting "art" does not hide "party"; "#word" counts too. Works for Bangla.
import { useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';

const EDGE = '[\\p{L}\\p{M}\\p{N}_]';
const escape = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');

/** The muted word found in text, or null. */
export function mutedMatch(text, words) {
  if (!text || !words?.length) return null;
  for (const w of words) {
    const re = new RegExp(`(?<!${EDGE})${escape(w).replace(/\s+/g, '\\s+')}(?!${EDGE})`, 'iu');
    if (re.test(text)) return w;
  }
  return null;
}

/** How a typed word is stored: trimmed, lower case, single spaces, no leading #. */
export function cleanMutedWord(w) {
  return String(w || '').trim().replace(/^#+/, '').replace(/\s+/g, ' ').toLowerCase();
}

// One copy of the list for the whole page.
let state = { owner: null, words: [] };
const listeners = new Set();
const set = (next) => { state = next; listeners.forEach((l) => l()); };

export async function loadMutedWords(owner) {
  const { data, error } = await supabase.from('muted_words').select('word').eq('owner_id', owner).order('created_at');
  if (!error) set({ owner, words: (data || []).map((r) => r.word) });   // quietly empty before update 060
  return error;
}

// Every post on screen uses the list: they all wait for one answer (each used to ask by itself).
let asking = null;
function loadOnce(owner) {
  if (asking?.owner === owner) return;
  const mine = { owner };
  asking = mine;
  const done = () => { if (asking === mine) asking = null; };
  loadMutedWords(owner).then(done, done);
}

export function useMutedWords(owner) {
  const snap = useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l); }, () => state);
  useEffect(() => { if (owner && state.owner !== owner) loadOnce(owner); }, [owner]);
  return snap.owner === owner ? snap.words : [];
}

export async function addMutedWord(owner, word) {
  const w = cleanMutedWord(word);
  if (w.length < 2) return null;
  const { error } = await supabase.from('muted_words').insert({ owner_id: owner, word: w.slice(0, 40) });
  if (!error || error.code === '23505') await loadMutedWords(owner);
  return error?.code === '23505' ? null : error;
}

export async function removeMutedWord(owner, word) {
  const { error } = await supabase.from('muted_words').delete().match({ owner_id: owner, word });
  if (!error) await loadMutedWords(owner);
  return error;
}
