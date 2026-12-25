// Your stickers on the website: recent ones (kept in this browser), favourites and your own
// (kept in the database, the same as in the Android app). Sending one of Porch's stickers copies
// it once into your photos folder, so every app shows it.
import { supabase } from '../supabase.js';
import { RECENT_MAX, isPorchSticker, stickerAsset, withRecent } from './stickerPacks.js';

export * from './stickerPacks.js';

const sent = new Map();
async function porchStickerUrl(profileId, name) {
  const key = `${profileId}/${name}`;
  if (sent.has(key)) return sent.get(key);
  // "porch2-": the pictures were redrawn in Dec 2026; stickers sent before keep the old drawing
  const path = `${profileId}/stickers/porch2-${name}.webp`;
  const file = await fetch(stickerAsset(name));
  if (!file.ok) throw new Error('Failed to fetch');
  const { error } = await supabase.storage.from('photos').upload(path, await file.blob(), { contentType: 'image/webp', upsert: false });
  // already there from an earlier send: use it
  if (error && !/exist|duplicate|409/i.test(`${error.message} ${error.statusCode || ''}`)) throw error;
  const url = supabase.storage.from('photos').getPublicUrl(path).data.publicUrl;
  sent.set(key, url);
  return url;
}
/** The address to send for a sticker. */
export const stickerUrl = async (profileId, ref) => (isPorchSticker(ref) ? porchStickerUrl(profileId, ref) : ref);

const RECENT = 'porch-recent-stickers:';
export function recentStickers(profileId) {
  try {
    const list = JSON.parse(localStorage.getItem(RECENT + profileId));
    return Array.isArray(list) ? list.filter((x) => typeof x === 'string').slice(0, RECENT_MAX) : [];
  } catch { return []; }
}
export function rememberSticker(profileId, ref) {
  try { localStorage.setItem(RECENT + profileId, JSON.stringify(withRecent(recentStickers(profileId), ref))); } catch { /* storage is off */ }
}
// signed out: nothing stays for the next person on this browser
supabase.auth?.onAuthStateChange?.((event) => {
  if (event !== 'SIGNED_OUT') return;
  sent.clear();
  try { Object.keys(localStorage).filter((k) => k.startsWith(RECENT)).forEach((k) => localStorage.removeItem(k)); } catch { /* storage is off */ }
});

async function rows(query) {
  const { data, error } = await query;
  if (error) throw error;
  return data || [];
}
export const loadFavourites = async (profileId) => (await rows(supabase.from('favourite_stickers').select('sticker')
  .eq('profile_id', profileId).order('created_at', { ascending: false }))).map((r) => r.sticker);
export async function setFavourite(profileId, ref, on) {
  const { error } = on
    ? await supabase.from('favourite_stickers').insert({ profile_id: profileId, sticker: ref })
    : await supabase.from('favourite_stickers').delete().match({ profile_id: profileId, sticker: ref });
  if (error && error.code !== '23505') throw error;
}

export const loadMine = async (profileId) => (await rows(supabase.from('my_stickers').select('url')
  .eq('profile_id', profileId).order('created_at', { ascending: false }))).map((r) => r.url);
export async function saveMine(profileId, url) {
  const { error } = await supabase.from('my_stickers').insert({ profile_id: profileId, url });
  if (error && error.code !== '23505') throw error;
}
export async function removeMine(profileId, url) {
  const { error } = await supabase.from('my_stickers').delete().match({ profile_id: profileId, url });
  if (error) throw error;
}

/** Makes a sticker from a photo: see-through pictures are kept whole, others get a rounded white edge. */
export async function makeSticker(profileId, file) {
  const src = URL.createObjectURL(file);
  let blob;
  try {
    const img = new Image();
    img.src = src;
    await img.decode();
    blob = await new Promise((done, fail) => drawSticker(img).toBlob((b) => (b ? done(b) : fail(new Error('bad photo'))), 'image/webp', 0.88));
  } catch {
    throw Object.assign(new Error('bad photo'), { badPhoto: true });
  } finally { URL.revokeObjectURL(src); }
  const ext = blob.type === 'image/webp' ? 'webp' : 'png'; // some browsers can't write WebP
  const path = `${profileId}/stickers/${Date.now()}-${Math.floor(Math.random() * 900000) + 100000}.${ext}`;
  const { error } = await supabase.storage.from('photos').upload(path, blob, { contentType: blob.type });
  if (error) throw error;
  const url = supabase.storage.from('photos').getPublicUrl(path).data.publicUrl;
  await saveMine(profileId, url);
  return url;
}

function drawSticker(img) {
  const SIZE = 512;
  const c = document.createElement('canvas');
  c.width = c.height = SIZE;
  const g = c.getContext('2d');
  const fit = Math.min(SIZE / img.naturalWidth, SIZE / img.naturalHeight);
  const w = img.naturalWidth * fit;
  const h = img.naturalHeight * fit;
  g.drawImage(img, (SIZE - w) / 2, (SIZE - h) / 2, w, h);
  // see-through corners of the picture itself mean it's already cut out
  const at = (x, y) => g.getImageData(Math.round(x), Math.round(y), 1, 1).data[3];
  const l = (SIZE - w) / 2 + 2; const t = (SIZE - h) / 2 + 2; const r = (SIZE + w) / 2 - 3; const b = (SIZE + h) / 2 - 3;
  if ([[l, t], [r, t], [l, b], [r, b]].filter(([x, y]) => at(x, y) < 128).length >= 2) return c;
  g.clearRect(0, 0, SIZE, SIZE);
  const side = Math.min(img.naturalWidth, img.naturalHeight);
  g.fillStyle = '#fff';
  g.beginPath(); g.roundRect(8, 8, SIZE - 16, SIZE - 16, 92); g.fill();
  g.beginPath(); g.roundRect(26, 26, SIZE - 52, SIZE - 52, 76); g.clip();
  g.drawImage(img, (img.naturalWidth - side) / 2, (img.naturalHeight - side) / 2, side, side, 26, 26, SIZE - 52, SIZE - 52);
  return c;
}
