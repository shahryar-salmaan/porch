import { useLayoutEffect, useMemo, useRef } from 'react';
import { bubbleOf } from '../lib/bubbles.js';
import { Drawing } from './ShopFrame.jsx';

// A chat bubble from the shop (update 138): goes inside the box with the words, which gets `worn-bubble` and
// bubbleStyle(b). The drawings sit at its corners, behind or in front. The Android app draws the same (BubbleArt.kt).
export default function WornBubble({ b, words }) {
  const fill = useRef(null);
  // One line stands in the middle of its bubble. Several lines get only the room each side needs, or a drawing at the
  // right leaves a wide empty stripe at the left.
  useLayoutEffect(() => {
    const box = fill.current?.parentElement; const text = box?.querySelector(':scope > .msg-text, :scope > .wb-words');
    if (!box) return;
    delete box.dataset.tall;
    if (text && text.offsetHeight > 1.5 * parseFloat(getComputedStyle(text).lineHeight)) box.dataset.tall = '1';
  }, [b, words]);
  return (
    <>
      <span ref={fill} className="wb-fill" aria-hidden="true" />
      {b.places.map((p, i) => (
        <span key={i} className={`wb-art ${p.behind ? 'behind' : ''}`} aria-hidden="true"
          style={{ width: p.size, height: p.size, [p.top ? 'top' : 'bottom']: p.top ? p.y : -p.y, [p.left ? 'left' : 'right']: p.left ? p.x : -p.x }}>
          <Drawing layers={p.art} />
        </span>
      ))}
    </>
  );
}

/** Some words in a bubble, for the shop. */
export function BubbleWords({ item, words, small = 1, first = true, last = true }) {
  const b = useMemo(() => bubbleOf(item, first, last), [item, first, last]);
  if (!b) return null;
  return <span className="worn-bubble in-shop" style={{ ...b.css, zoom: small }}><WornBubble b={b} words={words} /><span className="wb-words">{words}</span></span>;
}
