// Chat themes and the quick reaction ("like button"), like Messenger.
// The same list is in the Android app (ChatStyle.kt) and the database (migration 019):
// keep all three in step when adding one.
export const QUICK_DEFAULT = '❤️';

export const THEMES = [
  { key: null, a: null, b: null },               // Classic: Porch's own colours
  { key: 'sunset', a: '#FF8A3D', b: '#E8436F' },
  { key: 'ocean', a: '#00B4DB', b: '#2F6FED' },
  { key: 'forest', a: '#34B36B', b: '#0F766E' },
  { key: 'berry', a: '#D6336C', b: '#7B2CBF' },
  { key: 'lavender', a: '#B79CFF', b: '#7C5CE0' },
  { key: 'candy', a: '#FF9A8B', b: '#FF5FA2' },
  { key: 'midnight', a: '#4B5D8A', b: '#1E2A4A' },
  { key: 'mono', a: '#6B6B6B', b: '#2A2A2A' },
  { key: 'gold', a: '#D9920A', b: '#B45F00' },
  { key: 'love', a: '#FF5C7A', b: '#C9184A' },
];

export function themeOf(key) {
  return THEMES.find((x) => x.key === key) || THEMES[0];
}

/** CSS variables for a chat's theme (nothing for Classic). */
export function themeVars(key, shop) {
  const th = shop || themeOf(key);
  if (!th.a) return undefined;
  return { '--mine-a': th.a, '--mine-b': th.b, '--chat-accent': th.b };
}

// A message that is only one to three emoji shows big, with no bubble.
const EMOJI_ONLY = /^(?:\p{Extended_Pictographic}|\p{Emoji_Modifier}|\p{Regional_Indicator}|[\u200d\ufe0f\u20e3#*0-9]|\s)+$/u;
export function bigEmoji(text) {
  const s = (text || '').trim();
  if (!s || s.length > 40 || !EMOJI_ONLY.test(s) || /^[#*0-9\s]+$/.test(s)) return 0;
  const n = typeof Intl !== 'undefined' && Intl.Segmenter
    ? [...new Intl.Segmenter(undefined, { granularity: 'grapheme' }).segment(s.replace(/\s/g, ''))].length
    : [...s.replace(/\s/g, '')].length;
  return n <= 3 ? n : 0;
}

/** Prefer above the message, then below, otherwise fit inside the viewport. */
export function messageActionTop(anchor, height, viewportHeight) {
  const margin = 8;
  const above = anchor.top - height - margin;
  if (above >= margin) return above;
  return Math.max(margin, Math.min(anchor.bottom + margin, viewportHeight - height - margin));
}
