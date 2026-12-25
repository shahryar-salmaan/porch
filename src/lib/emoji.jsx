import names from './emojiNames.js';

// Emoji are drawn as smooth 3D pictures (Microsoft Fluent Emoji, free to use), the same on
// every phone and computer, instead of each device's own emoji font. The pictures are
// served by this website (/emoji/…); the Android app loads the same ones.
let set = null;
const has = (code) => (set ||= new Set(names.split(' '))).has(code);

const PICTO = /\p{Extended_Pictographic}|\p{Regional_Indicator}|\u20e3/u;
// Signs that are part of ordinary writing: a picture only when the person picked the emoji (it then ends in fe0f).
const SIGNS = new Set('©®™‼⁉ℹ↔↕↖↗↘↙↩↪▪▫▶◀◻◼☑♀♂♠♣♦♟✔✖✳✴❇➡⬅⬆⬇〰〽Ⓜ');
const segmenter = typeof Intl !== 'undefined' && Intl.Segmenter ? new Intl.Segmenter(undefined, { granularity: 'grapheme' }) : null;

/** The picture's name for one emoji (like "1f600" or "2764-fe0f"), or null if there's none. */
export function emojiCode(g) {
  if (!PICTO.test(g)) return null;
  if (SIGNS.has(g)) return null;
  const parts = [...g].map((c) => c.codePointAt(0).toString(16).padStart(4, '0'));
  const full = parts.join('-');
  if (has(full)) return full;
  const bare = parts.filter((p) => p !== 'fe0f');
  if (has(bare.join('-'))) return bare.join('-');
  const withVs = [bare[0], 'fe0f', ...bare.slice(1)].join('-');
  return has(withVs) ? withVs : null;
}

export const emojiUrl = (code) => `/emoji/${code}.webp`;

/** One emoji as a picture (falls back to the device's emoji if there's no picture). */
export function Emoji({ e, className = '' }) {
  const code = emojiCode(e);
  if (!code) return e;
  return <img className={`emo ${className}`} src={emojiUrl(code)} alt={e} draggable={false} loading="lazy" decoding="async" />;
}

/** Text with every emoji in it drawn as a picture. Plain text comes back unchanged. */
export function emojify(text) {
  if (!text || !segmenter || !PICTO.test(text)) return text;
  const out = [];
  let buf = '';
  let k = 0;
  for (const { segment } of segmenter.segment(text)) {
    const code = emojiCode(segment);
    if (!code) { buf += segment; continue; }
    if (buf) { out.push(buf); buf = ''; }
    out.push(<img key={`e${k++}`} className="emo" src={emojiUrl(code)} alt={segment} draggable={false} loading="lazy" decoding="async" />);
  }
  if (!out.length) return text;   // an emoji with no picture: plain words, not a list (that crashed a whole chat)
  if (buf) out.push(buf);
  return out;
}
