import { useId } from 'react';
import { Icon } from './Icons.jsx';

// A badge as a small six-sided medal: [light top, deep bottom, symbol]. The Android app draws the same ones.
// Only metals and Porch's orange, so badges sit well together and beside the blue tick; the metal says how rare it is.
const SILVER = ['#f1f3f7', '#a4acba', '#343a46'];
const BRONZE = ['#d9a67f', '#8a5433'];
const GRAPHITE = ['#7b8290', '#424854'];
const TONES = {
  trophy: ['#45413a', '#14120f', '#f0cb6b'], crown: ['#f7dc8b', '#c08a2b', '#4a3208'], shield: ['#f08a55', '#c04a1c'],
  sparkles: SILVER, pen: SILVER, heart: SILVER, music: SILVER, camera: SILVER,
  zap: BRONZE, award: BRONZE, flame: BRONZE, rocket: BRONZE,
};
// symbols that stay readable when filled in; the others keep their lines
const SOLID = new Set(['crown', 'shield', 'zap', 'heart', 'star', 'flame', 'sparkles', 'sprout', 'trophy']);

const HEX = (() => {
  const pts = Array.from({ length: 6 }, (_, i) => {
    const a = ((-90 + 60 * i) * Math.PI) / 180;
    return [50 + 48 * Math.cos(a), 50 + 48 * Math.sin(a)];
  });
  const at = (p, q) => p.map((v, k) => (v + (q[k] - v) * 0.28).toFixed(1)).join(' ');
  return pts.map((p, i) => `${i ? 'L' : 'M'}${at(p, pts[(i + 5) % 6])} Q${p.map((v) => v.toFixed(1)).join(' ')} ${at(p, pts[(i + 1) % 6])}`).join('') + 'Z';
})();

export function BadgeMedal({ icon, size = 17, locked = false }) {
  const id = useId();
  const [top, bottom, glyph = '#fff'] = TONES[icon] || GRAPHITE;
  return (
    <span className={`medal ${locked ? 'locked' : ''} ${!locked && SOLID.has(icon) ? 'solid' : ''}`} style={{ width: size, height: size, color: locked ? undefined : glyph }}>
      <svg viewBox="0 0 100 100" width={size} height={size} aria-hidden="true">
        <defs>
          <linearGradient id={`${id}m`} x1="0" y1="0" x2="1" y2="1"><stop stopColor={top} /><stop offset="1" stopColor={bottom} /></linearGradient>
          <linearGradient id={`${id}r`} x1="0" y1="0" x2="0" y2="1"><stop stopColor="#fff" stopOpacity=".55" /><stop offset="1" stopColor="#fff" stopOpacity=".05" /></linearGradient>
        </defs>
        <path d={HEX} fill={locked ? 'var(--line)' : `url(#${id}m)`} stroke={locked ? 'none' : `url(#${id}r)`} strokeWidth="5" />
      </svg>
      <Icon name={locked ? 'lock' : icon} size={size * (locked ? 0.44 : 0.56)} strokeWidth={2.4} />
    </span>
  );
}
