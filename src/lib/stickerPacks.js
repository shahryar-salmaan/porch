// Porch's own sticker packs (drawn for Porch: assets/stickers). Each sticker has the words
// you can find it by. Android has the same list in ui/chats/Stickers.kt (a test compares them).
export const STICKER_PACKS = [
  ['Mishti', [
    ['hi', 'hello hey wave salam'],
    ['love', 'heart love you crush'],
    ['hug', 'hug heart care love'],
    ['laugh', 'haha lol funny laughing'],
    ['ok', 'okay yes good thumbs up like'],
    ['please', 'please beg request cute sorry'],
    ['tea', 'cha chai tea coffee relax'],
    ['hungry', 'food biryani eat lunch dinner hungry'],
    ['shy', 'shy blush cute'],
    ['wow', 'wow shocked surprised omg'],
    ['party', 'party celebrate birthday yay dance'],
    ['work', 'work study laptop busy office exam'],
    ['sleepy', 'sleep sleepy tired good night bed'],
    ['cry', 'cry sad tears miss'],
    ['angry', 'angry mad upset no'],
  ].map(([n, words]) => [`mishti-${n}`, words])],
  ['Doel', [
    ['hi', 'hi hello hey wave salam'],
    ['morning', 'good morning sun wake up'],
    ['goodnight', 'good night sleep moon bed'],
    ['thanks', 'thank you thanks heart'],
    ['loveyou', 'love you heart kiss'],
    ['lol', 'lol haha funny laugh'],
    ['ok', 'okay ok yes done good'],
    ['yay', 'yay happy celebrate wow'],
    ['omw', 'on my way coming scooter late'],
    ['sorry', 'sorry flower forgive sad'],
    ['missyou', 'miss you sad rain'],
    ['congrats', 'congrats congratulations win trophy'],
    ['luck', 'good luck exam best wishes'],
    ['birthday', 'happy birthday cake party'],
    ['eid', 'eid mubarak ramadan moon'],
    ['getwell', 'get well soon sick fever ill'],
  ].map(([n, words]) => [`doel-${n}`, words])],
];

const names = new Set(STICKER_PACKS.flatMap(([, list]) => list.map(([n]) => n)));
export const isPorchSticker = (ref) => names.has(ref);

export const stickerAsset = (name) => `/stickers/${name}.webp`;
/** The picture for a sticker: one of ours by name, or any other by its address. */
export const stickerSrc = (ref) => (isPorchSticker(ref) ? stickerAsset(ref) : ref);

/** Is this chat photo a sticker? (photos/<profile>/stickers/..., or one of ours still being sent) */
export const isSticker = (url) => typeof url === 'string'
  && ((url.includes('/object/public/photos/') && url.includes('/stickers/')) || url.startsWith('/stickers/'));

/** What to draw in a chat: today's Porch stickers from the site itself, so one never blinks away once it is sent. */
export function stickerShown(url) {
  const name = /\/stickers\/porch2-([a-z]+-[a-z0-9]+)\.webp$/.exec(url || '')?.[1];
  return name && isPorchSticker(name) ? stickerAsset(name) : url;
}

/** One name per sticker, whoever sent it: ours by name ("mishti-hi"), any other by its address. */
export function stickerRef(url) {
  const name = /\/stickers\/(?:porch2?-)?([a-z]+-[a-z0-9]+)\.webp$/.exec(url || '')?.[1];
  return name && isPorchSticker(name) ? name : url;
}

/** Porch stickers matching every word typed. */
export function findStickers(query) {
  const wanted = query.toLowerCase().split(/\s+/).filter(Boolean);
  if (!wanted.length) return [];
  return STICKER_PACKS.flatMap(([, list]) => list)
    .filter(([name, words]) => wanted.every((w) => `${name.replace('-', ' ')} ${words}`.split(' ').some((x) => x.startsWith(w))))
    .map(([name]) => name);
}

export const RECENT_MAX = 24;
export const withRecent = (list, ref) => [ref, ...list.filter((x) => x !== ref)].slice(0, RECENT_MAX);
