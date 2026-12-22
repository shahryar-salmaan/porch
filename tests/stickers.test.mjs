// Porch's stickers: the website, the Android app and the pictures must all have the same ones.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { RECENT_MAX, STICKER_PACKS, findStickers, isSticker, stickerRef, stickerSrc, withRecent } from '../src/lib/stickerPacks.js';

const names = STICKER_PACKS.flatMap(([, list]) => list.map(([n]) => n));
const kotlin = fs.readFileSync('android/app/src/main/java/com/porch/app/ui/chats/Stickers.kt', 'utf8');

test('Android has the same stickers and search words', () => {
  const android = [...kotlin.matchAll(/PorchSticker\("([^"]+)", "([^"]+)"\)/g)].map((m) => [m[1], m[2]]);
  assert.deepEqual(android, STICKER_PACKS.flatMap(([, list]) => list));
});

test('every sticker has its picture in both places, and there are no spares', () => {
  for (const dir of ['public/stickers', 'android/app/src/main/assets/stickers']) {
    assert.deepEqual(fs.readdirSync(dir).sort(), names.map((n) => `${n}.webp`).sort(), dir);
  }
});

test('a sticker is the same one whoever sent it', () => {
  const at = (f) => `https://a.supabase.co/storage/v1/object/public/photos/22222222-2222-4222-8222-222222222222/stickers/${f}`;
  assert.equal(stickerRef(at('porch2-mishti-hi.webp')), 'mishti-hi');
  assert.equal(stickerRef(at('porch-doel-eid.webp')), 'doel-eid');
  assert.equal(stickerRef(stickerSrc('mishti-tea')), 'mishti-tea');
  assert.equal(stickerRef(at('1766-123456.webp')), at('1766-123456.webp'));
  assert.ok(isSticker(at('1.webp')) && isSticker('/stickers/doel-ok.webp') && !isSticker('https://a.b/stickers/x.webp') && !isSticker(null));
});

test('search finds stickers by mood, every word counts', () => {
  assert.ok(findStickers('Sorry').includes('doel-sorry'));
  assert.deepEqual(findStickers('good mor'), ['doel-morning']);
  assert.deepEqual(findStickers('  '), []);
  assert.deepEqual(findStickers('zzz'), []);
});

test('recent: newest first, no repeats, limited', () => {
  assert.deepEqual(withRecent(['a', 'b'], 'b'), ['b', 'a']);
  assert.equal(withRecent(Array.from({ length: 40 }, (_, i) => `${i}`), 'x').length, RECENT_MAX);
});
