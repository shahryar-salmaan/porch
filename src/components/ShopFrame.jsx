import { useId } from 'react';
import { starPath, starSpots } from '../lib/looks.js';

// A picture frame from the coin shop, drawn on top of a profile picture. Most frames are drawings kept in the database
// (shop_items.art, update 111; what the letters mean is in supabase/tools/shop_frames.py), so a new frame needs no new
// website or app. The Android app draws the same (Looks.kt). Things move only on bigger pictures, and not when the
// phone or computer asks for less movement.
const TURN = { twinkle: 2.4, glow: 4.4, sway: 3.5, bob: 3.1, flap: 1.17, throb: 1.4, shake: 2.8 };

export default function ShopFrame({ item, moving }) {
  const art = item.art || (item.style === 'stars'
    ? [{ d: 'M7 50a43 43 0 1 0 86 0a43 43 0 1 0-86 0z', s: item.colors, w: 3 },
      ...starSpots.map(([x, y, r], i) => ({ d: starPath(x, y, r), f: item.colors[i % item.colors.length], m: 'twinkle', p: ((i * 37) % 24) / 24 }))]
    : [{ d: 'M3.5 50a46.5 46.5 0 1 0 93 0a46.5 46.5 0 1 0-93 0z', s: item.colors, w: 7 }]);
  return <Drawing layers={art} moving={moving} className="frame-art" />;
}

/** The layers of a drawing on a 100 x 100 square. */
export function Drawing({ layers, moving, className }) {
  const id = useId();
  const gradients = [];
  const paint = (v) => {
    if (!Array.isArray(v)) return v || 'none';
    gradients.push(v);
    return `url(#${id}-${gradients.length - 1})`;
  };
  const paths = layers.map((l, i) => (
    <path key={i} d={l.d} fill={paint(l.f)} stroke={paint(l.s)} strokeWidth={l.w} strokeLinecap={l.c === 0 ? 'butt' : 'round'} strokeLinejoin="round" opacity={l.o}
      className={moving && l.m ? `m-${l.m}` : undefined} style={moving && TURN[l.m] ? { animationDelay: `${-(l.p || 0) * TURN[l.m]}s`, ...(l.q && { transformOrigin: `${l.q[0]}px ${l.q[1]}px`, '--lean': `${l.q[2] || 0}deg` }) } : undefined} />
  ));
  return (
    <svg className={className} viewBox="0 0 100 100" aria-hidden="true">
      <defs>{gradients.map((c, n) => (
        <linearGradient key={n} id={`${id}-${n}`} gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="100" y2="100">
          {c.map((k, i) => <stop key={i} offset={c.length > 1 ? i / (c.length - 1) : 0} stopColor={k} />)}
        </linearGradient>
      ))}</defs>
      {paths}
    </svg>
  );
}
