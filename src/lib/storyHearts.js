// The hearts over a story, the same as in the Android app (StoryHearts.kt): a tap on the heart sends a handful up,
// holding it makes one big heart grow under the finger, and letting go sends it up through the story.
import { heartGrown } from './storyPlayback.js';

const PATH = 'M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5Z';
const FILLS = [['#ffb347', '#ff5a36'], ['#ff6b6b', '#e1306c'], ['#ff4d8d', '#b02ce0'], ['#b45cff', '#6a3dff'], ['#ff5252', '#ff1744']];
const between = (a, b) => a + Math.random() * (b - a);
// The colours that flow through the big heart and the glow, round and round.
const RING = [[255, 210, 31], [255, 138, 0], [255, 59, 78], [240, 20, 127], [196, 0, 214], [123, 53, 255], [196, 0, 214], [240, 20, 127], [255, 59, 78], [255, 138, 0]];
const mix = (a, b, k) => a.map((v, i) => Math.round(v + (b[i] - v) * k));
export function ring(p) {
  const at = (p - Math.floor(p)) * RING.length;
  const i = Math.min(RING.length - 1, Math.floor(at));
  return mix(RING[i], RING[(i + 1) % RING.length], at - i);
}
const FLOW = 4200, FLIGHT = 1900, OPEN = 420;
const flow = (ms) => (ms % FLOW) / FLOW;
const css = (c, a = 1) => `rgba(${c.join(',')},${a})`;
/** How far the glow has climbed from the finger to the top. */
export const glowGrown = (ms) => { const t = Math.min(1, Math.max(0, ms / 2300)); return t * (1.35 - 0.35 * t); };
// from the size of the button to half the screen
const bigSize = (g, w, h) => 30 + (Math.min(w, h * 0.6) * 0.54 - 30) * g;

export class StoryHearts {
  constructor() { this.all = []; this.held = 0; this.lastDrop = 0; this.holding = false; this.opened = -1e9; this.openedFrom = 0; }

  little(born) {
    return { born, life: between(1300, 2100), x: between(-14, 14), side: between(-300, 50), rise: between(420, 860), size: between(20, 46), fill: Math.floor(Math.random() * FILLS.length), turn: between(-28, 28) };
  }

  burst(ms) { for (let i = 0; i < 12; i++) this.all.push(this.little(ms + i * 45)); }
  hold(ms) { this.holding = true; this.held = ms; this.lastDrop = ms; }
  release(ms, send) {
    if (!this.holding) return;
    if (send) {
      // a crowd goes up around the big one
      for (let i = 0; i < 16; i++) this.all.push({ ...this.little(ms + 120 + i * 25), crowd: true, x: between(-80, 80), y: between(-20, 90), side: between(-160, 160), rise: between(300, 700), size: between(24, 58) });
      this.all.push({ born: ms, life: FLIGHT, big: true, size: heartGrown(ms - this.held) });
    }
    this.opened = ms; this.openedFrom = glowGrown(ms - this.held);
    this.holding = false;
  }

  /** Old ones gone, new ones added. False when there is nothing left to draw. */
  frame(ms) {
    if (this.holding && ms - this.lastDrop > 150 - 80 * heartGrown(ms - this.held)) { this.lastDrop = ms; this.all.push(this.little(ms)); }
    this.all = this.all.filter((h) => ms <= h.born + h.life);
    return this.holding || this.all.length > 0 || ms - this.opened < OPEN;
  }

  /** Draws on a canvas of w by h; `at` is the middle of the heart button. */
  draw(ctx, w, h, at, ms) {
    ctx.clearRect(0, 0, w, h);
    if (this.holding) glow(ctx, w, h, at, glowGrown(ms - this.held), 0, ms);
    else if (ms - this.opened < OPEN) { const k = (ms - this.opened) / OPEN; glow(ctx, w, h, at, this.openedFrom, k * (0.6 + 0.4 * k), ms); }
    const middle = { x: w / 2, y: h * 0.58 };
    for (const o of this.all) {
      const t = (ms - o.born) / o.life;
      if (t < 0) continue;
      if (o.big) {
        const size = bigSize(o.size, w, h);
        const a = 1 - (1 - Math.min(1, t / 0.17)) ** 2;
        const k = Math.max(0, (t - 0.1) / 0.9); const b = k * (0.45 + 0.55 * k);
        heart(ctx, at.x + (middle.x - at.x) * a, at.y + (middle.y - at.y) * a - (middle.y + size * 0.6) * b, size * (1 + 0.1 * Math.sin(a * Math.PI)), flowing(ms), 9 * Math.sin(t * 10), 1);
      } else {
        const from = o.crowd ? middle : at;
        const up = 1 - (1 - t) * (1 - t) * (1 - t * 0.4);
        heart(ctx, from.x + o.x + o.side * up + Math.sin(t * 7 + o.turn) * 10, from.y + (o.y || 0) - o.rise * up, o.size * Math.min(1, t / 0.12), FILLS[o.fill], o.turn, Math.min(1, (1 - t) / 0.25));
      }
    }
    if (this.holding) {
      // it trembles more the bigger it gets, and stays on the screen
      const g = heartGrown(ms - this.held);
      const size = bigSize(g, w, h) * (1 + 0.035 * g * Math.sin(ms / 40));
      heart(ctx, Math.min(at.x, w - size * 0.4), at.y - size * 0.12, size, flowing(ms), (2 + 5 * g) * Math.sin(ms / 38), 1);
    }
  }
}

const flowing = (ms) => [0.3, 0.2, 0.1, 0].map((x) => css(ring(flow(ms) + x)));

// The heart's colours climbing from the finger to the top; `open` 0..1: it opens up again from below.
function glow(ctx, w, h, at, far, open, ms) {
  const all = Math.hypot(Math.max(at.x, w - at.x), at.y) * 1.3;
  if (all * far < 1) return;
  const g = ctx.createRadialGradient(at.x, at.y, 0, at.x, at.y, all * far);
  const slide = 0.9 * Math.sin(flow(ms) * 2 * Math.PI); // a little up and down the same colours as the heart's flow
  [[0, 0.72], [0.22, 0.72], [0.48, 0.7], [0.7, 0.68], [0.86, 0.55]].forEach(([stop, alpha], i) => g.addColorStop(stop, css(ring((i + 1 + slide) / RING.length), alpha)));
  g.addColorStop(1, 'rgba(123,53,255,0)');
  ctx.save();
  if (open > 0) { ctx.beginPath(); ctx.rect(0, 0, w, h); ctx.arc(at.x, at.y, all * open, 0, Math.PI * 2); ctx.clip('evenodd'); }
  ctx.fillStyle = g; ctx.fillRect(0, 0, w, h);
  ctx.restore();
}

let shape;
function heart(ctx, x, y, size, fill, turn, alpha) {
  shape ||= new Path2D(PATH);
  const g = ctx.createLinearGradient(0, 3, 0, 21);
  fill.forEach((c, i) => g.addColorStop(i / (fill.length - 1), c));
  ctx.save();
  ctx.globalAlpha = Math.max(0, alpha);
  ctx.translate(x, y); ctx.rotate((turn * Math.PI) / 180); ctx.scale(size / 24, size / 24); ctx.translate(-12, -12);
  ctx.fillStyle = g; ctx.fill(shape);
  ctx.restore();
}
