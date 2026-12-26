// The hearts over a story, the same as in the Android app (StoryHearts.kt): a tap on the heart sends a handful up,
// holding it makes one big heart grow under the finger, and letting go sends it up through the story.
import { heartGrown } from './storyPlayback.js';

const PATH = 'M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5Z';
const FILLS = [['#ffb347', '#ff5a36'], ['#ff6b6b', '#e1306c'], ['#ff4d8d', '#b02ce0'], ['#b45cff', '#6a3dff'], ['#ff5252', '#ff1744']];
const between = (a, b) => a + Math.random() * (b - a);
const bigSize = (g) => 34 + 150 * g;
const fillNow = (ms) => Math.floor(ms / 420) % FILLS.length;

export class StoryHearts {
  constructor() { this.all = []; this.held = 0; this.lastDrop = 0; this.holding = false; }

  little(born) {
    return { born, life: between(1300, 2100), x: between(-14, 14), side: between(-170, 40), rise: between(420, 860), size: between(18, 44), fill: Math.floor(Math.random() * FILLS.length), turn: between(-28, 28) };
  }

  burst(ms) { for (let i = 0; i < 12; i++) this.all.push(this.little(ms + i * 45)); }
  hold(ms) { this.holding = true; this.held = ms; this.lastDrop = ms; }
  release(ms, send) {
    if (!this.holding) return;
    if (send) this.all.push({ born: ms, life: 950, big: true, size: bigSize(heartGrown(ms - this.held)), fill: fillNow(ms) });
    this.holding = false;
  }

  /** Old ones gone, new ones added. False when there is nothing left to draw. */
  frame(ms) {
    if (this.holding && ms - this.lastDrop > 110) { this.lastDrop = ms; this.all.push(this.little(ms)); }
    this.all = this.all.filter((h) => ms <= h.born + h.life);
    return this.holding || this.all.length > 0;
  }

  /** Draws on a canvas of w by h; `at` is the middle of the heart button. */
  draw(ctx, w, h, at, ms) {
    ctx.clearRect(0, 0, w, h);
    const grown = this.holding ? heartGrown(ms - this.held) : 0;
    if (grown > 0) {
      const g = ctx.createRadialGradient(at.x, at.y, 0, at.x, at.y, (0.25 + 1.15 * grown) * h);
      g.addColorStop(0, `rgba(255,61,127,${0.75 * grown})`); g.addColorStop(0.5, `rgba(176,44,224,${0.6 * grown})`); g.addColorStop(1, 'rgba(176,44,224,0)');
      ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
    }
    for (const o of this.all) {
      const t = (ms - o.born) / o.life;
      if (t < 0) continue;
      if (o.big) {
        const a = 1 - (1 - Math.min(1, t / 0.5)) ** 3;
        const b = Math.max(0, (t - 0.5) / 0.5) ** 2;
        heart(ctx, at.x + (w / 2 - at.x) * a, at.y + (h * 0.42 - at.y) * a - (h * 0.42 + o.size) * b, o.size * (1 + 0.12 * Math.sin(a * Math.PI)), o.fill, 10 * Math.sin(t * 9), 1);
      } else {
        const up = 1 - (1 - t) * (1 - t) * (1 - t * 0.4);
        heart(ctx, at.x + o.x + o.side * up + Math.sin(t * 7 + o.turn) * 10, at.y - o.rise * up, o.size * Math.min(1, t / 0.12), o.fill, o.turn, Math.min(1, (1 - t) / 0.3));
      }
    }
    if (grown > 0) {
      const size = bigSize(grown) * (1 + 0.05 * Math.sin(ms / 60));
      heart(ctx, Math.min(at.x, w - size * 0.42), at.y - size * 0.25, size, fillNow(ms), 4 * Math.sin(ms / 45), 1);
    }
  }
}

let shape;
function heart(ctx, x, y, size, fill, turn, alpha) {
  shape ||= new Path2D(PATH);
  const g = ctx.createLinearGradient(0, 3, 0, 21);
  g.addColorStop(0, FILLS[fill][0]); g.addColorStop(1, FILLS[fill][1]);
  ctx.save();
  ctx.globalAlpha = Math.max(0, alpha);
  ctx.translate(x, y); ctx.rotate((turn * Math.PI) / 180); ctx.scale(size / 24, size / 24); ctx.translate(-12, -12);
  ctx.fillStyle = g; ctx.fill(shape);
  ctx.restore();
}
