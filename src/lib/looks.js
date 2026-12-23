import { useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';

// Things from the coin shop that show around Porch (update 109): picture frames, name fonts and colours,
// profile themes and effects, and chat themes.
// Looks are asked for only for the people on screen, many at a time, and remembered for ten minutes.
const FRESH = 10 * 60 * 1000;
const looks = new Map(); // profile id -> { wears: { kind: item id }, at }
let items = {};          // shop item id -> item
let itemsAt = 0;
let version = 0;
const waiting = new Set();
let timer = null;
const listeners = new Set();
const changed = () => { version += 1; listeners.forEach((l) => l()); };
const subscribe = (l) => { listeners.add(l); return () => listeners.delete(l); };

export async function loadShopItems() {
  if (Date.now() - itemsAt < FRESH) return;
  itemsAt = Date.now(); // also when it fails: no asking again and again
  const { data } = await supabase.from('shop_items').select('id, kind, name, style, colors');
  if (data) { items = Object.fromEntries(data.map((i) => [i.id, i])); changed(); }
}

async function flush() {
  timer = null;
  const ids = [...waiting].slice(0, 100);
  ids.forEach((id) => { waiting.delete(id); looks.set(id, { ...looks.get(id), at: Date.now() }); });
  if (waiting.size) timer = setTimeout(flush, 50);
  const { data } = await supabase.from('profile_looks').select('profile_id, wears').in('profile_id', ids);
  if (!data) return;
  if (data.some((r) => Object.keys(r.wears || {}).length)) await loadShopItems();
  const found = Object.fromEntries(data.map((r) => [r.profile_id, r]));
  let any = false;
  for (const id of ids) {
    const old = looks.get(id);
    const wears = found[id]?.wears || {};
    if (JSON.stringify(old?.wears || {}) !== JSON.stringify(wears)) any = true;
    looks.set(id, { wears, at: Date.now() });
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
  if (known.length) items = { ...items, ...Object.fromEntries(known.map((i) => [i.id, i])) };
  looks.set(id, { wears: wears || {}, at: Date.now() });
  changed();
}

/** What this profile wears: kind -> shop item ({} when nothing). */
export function useLook(id) {
  useSyncExternalStore(subscribe, () => version);
  useEffect(() => { if (id) want(id); }, [id]);
  const wears = (id && looks.get(id)?.wears) || {};
  return Object.fromEntries(Object.entries(wears).map(([kind, key]) => [kind, items[key]]).filter(([, i]) => i));
}

/** A chat theme from the shop as { a, b }, or null. [on]: whether to load the shop's list at all. */
export function useShopTheme(key, on = true) {
  useSyncExternalStore(subscribe, () => version);
  useEffect(() => { if (on && key) loadShopItems(); }, [on, key]);
  const i = items[key];
  return on && i?.kind === 'theme' ? { a: i.colors[0], b: i.colors[1] } : null;
}

/** The small shapes of a frame on a 100 × 100 picture, all inside it: the picture itself keeps the middle 80. */
export function frameShapes(style, colors) {
  const at = (i, n, r) => { const a = (i / n) * 2 * Math.PI - Math.PI / 2; return [50 + r * Math.cos(a), 50 + r * Math.sin(a)]; };
  const dots = (n, far, r) => Array.from({ length: n }, (_, i) => { const [x, y] = at(i, n, far); return { x, y, r: r(i), c: colors[i % colors.length] }; });
  if (style === 'beads') return dots(24, 46, (i) => (i % 2 ? 2.4 : 3.8));
  if (style === 'petals') return dots(16, 42.5, () => 7.4);
  if (style === 'stars') return dots(10, 43.5, (i) => (i % 2 ? 6 : 9.5));
  return [];
}

/** A four-pointed star around (x, y). */
export const starPath = (x, y, r) => `M${x} ${y - r}Q${x} ${y} ${x + r} ${y}Q${x} ${y} ${x} ${y + r}Q${x} ${y} ${x - r} ${y}Q${x} ${y} ${x} ${y - r}Z`;

/** The name's CSS: colours for light and dark screens (the page picks), gradient or not. */
export function nameStyle(color) {
  if (!color) return undefined;
  const half = Math.ceil(color.colors.length / 2);
  const run = (c) => (c.length > 1 ? `linear-gradient(90deg, ${[...c, c[0]].join(', ')})` : `linear-gradient(${c[0]}, ${c[0]})`);
  return { '--name-l': run(color.colors.slice(0, half)), '--name-d': run(color.colors.slice(half)) };
}
