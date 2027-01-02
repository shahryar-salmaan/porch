import { useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';

// Things from the coin shop that show around Porch (update 109): picture frames, name fonts and colours,
// profile themes and effects, and chat themes.
// Looks are asked for only for the people on screen, many at a time, and remembered for ten minutes.
const FRESH = 10 * 60 * 1000;
const looks = new Map(); // profile id -> { wears: { kind: item id }, at }
let items = {};          // shop item id -> item
const askedItems = new Map(); // shop item id -> when
let version = 0;
const waiting = new Set();
let timer = null;
const listeners = new Set();
const changed = () => { version += 1; listeners.forEach((l) => l()); };
const subscribe = (l) => { listeners.add(l); return () => listeners.delete(l); };

/** Only the things that somebody on screen wears (or a chat's theme), once each: the whole shop is big. */
async function loadShopItems(ids) {
  const now = Date.now();
  const need = [...new Set(ids)].filter((id) => !items[id] && now - (askedItems.get(id) || 0) > FRESH);
  need.forEach((id) => askedItems.set(id, now)); // also when it fails: no asking again and again
  for (let i = 0; i < need.length; i += 60) {
    const { data } = await supabase.from('shop_items').select('*').in('id', need.slice(i, i + 60));
    if (data?.length) { items = { ...items, ...Object.fromEntries(data.map((x) => [x.id, x])) }; changed(); }
  }
}

async function flush() {
  timer = null;
  const ids = [...waiting].slice(0, 100);
  // Each request owns its snapshot until another read or a local change replaces it.
  if (!ids.length) return;
  const snapshots = new Map();
  for (const id of ids) {
    waiting.delete(id);
    const snapshot = { ...looks.get(id), at: Date.now() };
    snapshots.set(id, snapshot);
    looks.set(id, snapshot);
  }
  const current = (id) => looks.get(id) === snapshots.get(id);
  if (waiting.size) timer = setTimeout(flush, 50);
  const { data } = await supabase.from('profile_looks').select('profile_id, wears, company').in('profile_id', ids);
  if (!data) return;
  await loadShopItems(data.filter((r) => current(r.profile_id)).flatMap((r) => Object.values(r.wears || {})));
  const found = Object.fromEntries(data.map((r) => [r.profile_id, r]));
  let any = false;
  for (const id of ids) {
    if (!current(id)) continue; // a change can also arrive while the artwork loads
    const old = looks.get(id);
    const wears = found[id]?.wears || {};
    const company = found[id]?.company || null;
    if (JSON.stringify([old?.wears || {}, old?.company || null]) !== JSON.stringify([wears, company])) any = true;
    looks.set(id, { wears, company, at: Date.now() });
  }
  if (any) changed();
}

function want(id) {
  if (Date.now() - (looks.get(id)?.at || 0) < FRESH || waiting.has(id)) return;
  waiting.add(id);
  timer ||= setTimeout(flush, 60);
}

/** After buying or changing what you wear: shows at once, everywhere. */
export function setLook(id, wears, known = []) {
  waiting.delete(id);
  if (known.length) items = { ...items, ...Object.fromEntries(known.map((i) => [i.id, i])) };
  looks.set(id, { wears: wears || {}, company: looks.get(id)?.company || null, at: Date.now() });
  changed();
}

/** Something about this person changed on the server: ask for it again now. */
export function lookAgain(id) {
  if (looks.has(id)) looks.set(id, { ...looks.get(id), at: 0 });
  want(id);
}

/** Where this person works ({ username, name, logo }, update 211), for the logo beside their name. */
export function useCompany(id) {
  useEffect(() => { if (id) want(id); }, [id]);
  return useSyncExternalStore(subscribe, () => (id && looks.get(id)?.company) || null);
}

/** What this profile wears: kind -> shop item ({} when nothing). */
export function useLook(id) {
  useSyncExternalStore(subscribe, () => version);
  useEffect(() => { if (id) want(id); }, [id]);
  const wears = (id && looks.get(id)?.wears) || {};
  return Object.fromEntries(Object.entries(wears).map(([kind, key]) => [kind, items[key]]).filter(([, i]) => i));
}

/** One thing this profile wears (or null); looks again only when that one changes, so every message can ask. */
export function useWorn(id, kind) {
  useEffect(() => { if (id) want(id); }, [id]);
  return useSyncExternalStore(subscribe, () => (id && items[looks.get(id)?.wears?.[kind]]) || null);
}

/** A chat theme from the shop as { a, b }, or null. [on]: whether to ask for it at all. */
export function useShopTheme(key, on = true) {
  useSyncExternalStore(subscribe, () => version);
  useEffect(() => { if (on && key) loadShopItems([key]); }, [on, key]);
  const i = items[key];
  return on && i?.kind === 'theme' ? { a: i.colors[0], b: i.colors[1] } : null;
}

/** The ten stars of the Starlight frame: x, y and size. */
export const starSpots = Array.from({ length: 10 }, (_, i) => {
  const a = (i / 10) * 2 * Math.PI - Math.PI / 2;
  return [50 + 43.5 * Math.cos(a), 50 + 43.5 * Math.sin(a), i % 2 ? 6 : 9.5];
});

/** A four-pointed star around (x, y). */
export const starPath = (x, y, r) => `M${x} ${y - r}Q${x} ${y} ${x + r} ${y}Q${x} ${y} ${x} ${y + r}Q${x} ${y} ${x - r} ${y}Q${x} ${y} ${x} ${y - r}Z`;

/** The name's CSS: colours for light and dark screens (the page picks), gradient or not. */
export function nameStyle(color) {
  if (!color) return undefined;
  const half = Math.ceil(color.colors.length / 2);
  const run = (c) => (c.length > 1 ? `linear-gradient(90deg, ${[...c, c[0]].join(', ')})` : `linear-gradient(${c[0]}, ${c[0]})`);
  return { '--name-l': run(color.colors.slice(0, half)), '--name-d': run(color.colors.slice(half)) };
}
