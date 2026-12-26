// Your own reactions, like Messenger: everyone picks the emojis in their picker.
// The first one is what a double-click on a message gives. Posts and comments always start with a heart.
// The set is saved in the database (table reaction_sets, update 016), so it follows
// you between the website and the app. Until then it lives in this browser only.
import { useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';
import { REACTIONS } from './posts.js';

export const DEFAULT_SET = REACTIONS.map(([, e]) => e);
export const MAX_SET = 7;

const KEYS = Object.fromEntries(REACTIONS.map(([k, e]) => [e, k]));
// What gets saved: the old names for the five built-in ones (so older app versions
// still understand them), the emoji itself for anything else.
export const toKind = (emoji) => KEYS[emoji] || emoji;

// True for a short emoji, the same rule as the database (update 016).
const EMOJI_RE = /^[\u00A9\u00AE\u203C\u2049\u2122\u2139\u2194-\u2BFF\u3030\u303D\u3297\u3299\uFE0F\u200D\u20E3\u{1F000}-\u{1FAFF}\u{E0020}-\u{E007F}]{1,16}$/u;
export const isEmoji = (s) => typeof s === 'string' && s.length > 0 && [...s].length <= 16 && EMOJI_RE.test(s);

// The first emoji in some typed text, or null.
export function firstEmoji(text) {
  const seg = typeof Intl !== 'undefined' && Intl.Segmenter ? new Intl.Segmenter() : null;
  const parts = seg ? [...seg.segment(text || '')].map((s) => s.segment) : [...(text || '')];
  return parts.find((p) => isEmoji(p)) || null;
}

let current = DEFAULT_SET;
let usual = true; // until you choose your own; a set you made can hold the same five
let owner = null;
const listeners = new Set();
const emit = () => listeners.forEach((l) => l());
const cacheKey = (id) => `porch.reactions.${id}`;

function set(list) {
  current = list || DEFAULT_SET;
  usual = !list;
  emit();
}

export async function loadReactionSet(profileId) {
  if (!profileId) return;
  owner = profileId;
  try {
    const cached = JSON.parse(localStorage.getItem(cacheKey(profileId)) || 'null');
    set(Array.isArray(cached) && cached.length ? cached : null);
  } catch { set(null); }
  const { data, error } = await supabase.from('reaction_sets').select('emojis').eq('profile_id', profileId).maybeSingle();
  if (error || owner !== profileId) return; // before update 016: keep the browser's copy
  const list = data?.emojis?.length ? data.emojis : null;
  localStorage.setItem(cacheKey(profileId), JSON.stringify(list));
  set(list);
}

// Saves your set (null: the usual ones again). Returns an error, or null when it worked.
export async function saveReactionSet(profileId, list) {
  const before = usual ? null : current;
  set(list);
  localStorage.setItem(cacheKey(profileId), JSON.stringify(list));
  let error;
  if (!list) {
    ({ error } = await supabase.from('reaction_sets').delete().eq('profile_id', profileId));
  } else {
    // change it if it is there, otherwise add it (not an upsert: only the emojis may change)
    const row = { emojis: list, updated_at: new Date().toISOString() };
    const { data, error: e1 } = await supabase.from('reaction_sets').update(row).eq('profile_id', profileId).select('profile_id');
    error = e1;
    if (!error && !data?.length) ({ error } = await supabase.from('reaction_sets').insert({ profile_id: profileId, ...row }));
  }
  // before update 016 there is no table yet: keep the set in this browser
  if (error && !/schema cache|does not exist/.test(error.message || '')) {
    set(before);
    localStorage.setItem(cacheKey(profileId), JSON.stringify(before));
    return error;
  }
  return null; // saved (or, before update 016, kept in this browser)
}

/** Your reaction set: [{ kind, emoji }], the first is the quick one. */
export function useReactionSet(profileId) {
  useEffect(() => { if (profileId && profileId !== owner) loadReactionSet(profileId); }, [profileId]);
  const list = useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l); }, () => current);
  return list.map((emoji) => ({ kind: toKind(emoji), emoji }));
}

/** True until you choose your own reactions. */
export const useUsual = () => useSyncExternalStore((l) => { listeners.add(l); return () => listeners.delete(l); }, () => usual);
