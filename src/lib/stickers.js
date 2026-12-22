// Porch's own sticker packs (drawn for Porch: assets/stickers). The pictures ship with the
// website (public/stickers). Sending one copies it once into your photos folder
// (photos/<profile>/stickers/porch-<name>.webp), like the Android app, so every app shows it.
import { supabase } from '../supabase';

export const STICKER_PACKS = [
  ['Mishti', ['hi', 'love', 'laugh', 'hug', 'ok', 'tea', 'shy', 'wow', 'party', 'sleepy', 'cry', 'angry'].map((n) => `mishti-${n}`)],
  ['Doel', ['hi', 'thanks', 'loveyou', 'lol', 'ok', 'yay', 'sorry', 'missyou', 'goodnight', 'congrats', 'getwell', 'eid'].map((n) => `doel-${n}`)],
];

export const stickerAsset = (name) => `/stickers/${name}.webp`;

const sent = new Map();
export async function porchStickerUrl(profileId, name) {
  const key = `${profileId}/${name}`;
  if (sent.has(key)) return sent.get(key);
  const path = `${profileId}/stickers/porch-${name}.webp`;
  const blob = await (await fetch(stickerAsset(name))).blob();
  const { error } = await supabase.storage.from('photos').upload(path, blob, { contentType: 'image/webp', upsert: false });
  // already there from an earlier send: use it
  if (error && !/exist|duplicate|409/i.test(`${error.message} ${error.statusCode || ''}`)) throw error;
  const url = supabase.storage.from('photos').getPublicUrl(path).data.publicUrl;
  sent.set(key, url);
  return url;
}
