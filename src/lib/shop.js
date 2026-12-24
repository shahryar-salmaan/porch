import { supabase } from '../supabase.js';

// The shop's drawings already downloaded, by their key (update 123): each is downloaded only once. They are the same
// for everyone, so nothing about the person is kept here. The Android app does the same (ShopArt.kt).
const KEY = 'porch.shopArt';
let known = null;

/** Puts the drawings we have back in; returns the full items and the drawings to keep (only what is in the shop now). */
export function fillArt(items, have) {
  const full = items.map((i) => (!i.art && i.art_key && have[i.art_key] ? { ...i, art: have[i.art_key] } : i));
  return { items: full, keep: Object.fromEntries(full.filter((i) => i.art && i.art_key).map((i) => [i.art_key, i.art])) };
}

/** Your shop (balance, what you wear, everything in it), as { data, error }. */
export async function loadShop() {
  if (!known) {
    try { known = JSON.parse(localStorage.getItem(KEY)) || {}; } catch { known = {}; }
  }
  const have = known;
  const { data, error } = await supabase.rpc('my_shop_light', { p_have: Object.keys(have) });
  if (error || !data) return { data, error };
  const { items, keep } = fillArt(data.items, have);
  const keys = Object.keys(keep);
  if (keys.length !== Object.keys(have).length || keys.some((k) => !have[k])) {
    known = keep;
    try { localStorage.setItem(KEY, JSON.stringify(keep)); } catch { /* full or private: asked for again next time */ }
  }
  return { data: { ...data, items }, error: null };
}
