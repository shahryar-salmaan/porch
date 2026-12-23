import { useId } from 'react';
import { frameShapes, starPath } from '../lib/looks.js';

// A picture frame from the coin shop, drawn around a profile picture. The Android app draws the same shapes (Looks.kt).
// A style ending in "-spin" turns slowly; "glow" breathes and "stars" twinkle (not on tiny pictures, nor when the
// phone or computer asks for less movement).
export default function ShopFrame({ item, moving }) {
  const id = useId();
  const c = item.colors;
  const [style, anim] = item.style.split('-');
  const cls = `frame-art ${moving && anim === 'spin' ? 'spin' : ''}`;
  if (style === 'beads' || style === 'petals') {
    return <svg className={cls} viewBox="0 0 100 100" aria-hidden="true">{frameShapes(style, c).map((s, i) => <circle key={i} cx={s.x} cy={s.y} r={s.r} fill={s.c} />)}</svg>;
  }
  if (style === 'stitch') {
    const step = (2 * Math.PI * 46) / 24;
    return (
      <svg className={cls} viewBox="0 0 100 100" aria-hidden="true">
        <circle cx="50" cy="50" r="46" fill="none" stroke={c[0]} strokeWidth="8" />
        <circle cx="50" cy="50" r="46" fill="none" stroke={c[1]} strokeWidth="2.6" strokeDasharray={`${step * 0.6} ${step * 0.4}`} />
        <circle cx="50" cy="50" r="41.4" fill="none" stroke={c[2] || c[0]} strokeWidth="2" />
      </svg>
    );
  }
  const fill = `url(#${id})`;
  const gradient = <defs><linearGradient id={id} x1="0" y1="0" x2="1" y2="1">{c.map((k, i) => <stop key={k} offset={c.length > 1 ? i / (c.length - 1) : 0} stopColor={k} />)}</linearGradient></defs>;
  if (style === 'stars') {
    return (
      <svg className={cls} viewBox="0 0 100 100" aria-hidden="true">
        {gradient}<circle cx="50" cy="50" r="43" fill="none" stroke={fill} strokeWidth="3" />
        {frameShapes(style, c).map((s, i) => <path key={i} className={moving ? 'twinkle' : ''} style={{ animationDelay: `${(i * 37) % 24 / -10}s` }} d={starPath(s.x, s.y, s.r)} fill={s.c} />)}
      </svg>
    );
  }
  return (
    <svg className={cls} viewBox="0 0 100 100" aria-hidden="true">
      {gradient}
      {style === 'glow' && <circle className={moving ? 'glow' : ''} cx="50" cy="50" r="45.5" fill="none" stroke={fill} strokeWidth="9" opacity="0.45" />}
      <circle cx="50" cy="50" r={style === 'glow' ? 43 : 46.5} fill="none" stroke={fill} strokeWidth={style === 'glow' ? 4 : 7} />
    </svg>
  );
}
