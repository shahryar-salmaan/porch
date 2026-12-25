import { cloneElement, createElement } from 'react';
import { emojify } from '../emoji.jsx';
import { fastPhoto } from '../photoHost.js';

// Every word on the site passes through here (vite.config.js builds JSX with this instead of React's own jsx),
// so an emoji looks the same everywhere: a name, a note, a chat's last line. The Android app does the same in Emoji.kt.
// Places that can hold only plain words keep the device's emoji.
const PLAIN = new Set(['option', 'textarea', 'title', 'style', 'script', 'text', 'tspan']);
// Words and pictures together go in one plain element, or a row (display: flex) would lay them out as separate things.
const swap = (c, i) => {
  if (typeof c !== 'string') return c;
  const out = emojify(c);
  if (out === c) return c;
  return out.length === 1 ? cloneElement(out[0], { key: `emo${i}` }) : createElement('emoji-words', { key: `emo${i}` }, ...out);
};

export function withPictures(type, props) {
  if (type === 'img') { const src = fastPhoto(props.src); return src === props.src ? props : { ...props, src }; }
  const kids = props?.children;
  if (typeof type !== 'string' || kids == null || PLAIN.has(type)) return props;
  if (typeof kids === 'string') { const out = swap(kids, 0); return out === kids ? props : { ...props, children: out }; }
  if (!Array.isArray(kids)) return props;
  const out = kids.map(swap);
  return out.some((c, i) => c !== kids[i]) ? { ...props, children: out } : props;
}
