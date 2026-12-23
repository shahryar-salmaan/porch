import { starPath } from '../lib/looks.js';

// A cover effect from the coin shop: rain, glow bugs, petals or stars over the top of a profile. [tall]: over the
// cover and on down behind the picture, name and bio, fading out; else inside one box (the shop's small pictures). Fixed places, so it
// looks the same each time; the movement is CSS and stops where people asked for less movement. As in Looks.kt.
const COUNT = { rain: 26, bugs: 14, petals: 14, stars: 20 };
export const effectSpot = (i) => ({ x: (i * 75.488 + 7) % 100, y: (i * 56.984 + 13) % 100, size: 0.6 + ((i * 7) % 10) / 14, delay: ((i * 29) % 40) / 10 });

export default function ShopEffect({ item, tall }) {
  const n = (COUNT[item.style] || 0) * (tall ? 2 : 1);
  return (
    <span className={`cover-effect fx-${item.style} ${tall ? 'tall' : ''}`} aria-hidden="true">
      {Array.from({ length: n }, (_, i) => {
        const s = effectSpot(i);
        return (
          <i key={i} style={{ left: `${s.x}%`, top: `${s.y}%`, '--c': item.colors[i % item.colors.length], '--s': s.size, animationDelay: `-${s.delay * (tall ? 5 : 1)}s` }}>
            {item.style === 'stars' && <svg viewBox="0 0 20 20" width="14" height="14"><path d={starPath(10, 10, 9)} fill="currentColor" /></svg>}
          </i>
        );
      })}
    </span>
  );
}
