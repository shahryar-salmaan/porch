// Porch's own ringing and waiting sounds, made here (no files, nothing taken from elsewhere).
let ctx = null;
let timer = null;
const RING = [[392, 0], [494, 0.2], [587, 0.4], [784, 0.6]];   // soft notes, nothing high or shaking: someone calls you
const WAIT = [[392, 0]];                                       // you call: their phone is looked for
const RINGS = [[330, 0], [392, 0.3], [523, 0.6]];               // it rings there
const END = [[392, 0], [330, 0.18]];                           // it is over
// how long a note sounds, how loud, and how often it all comes again (Android: tools/call_sounds.py)
const HOW = { ring: [RING, 1.3, 0.13, 3000], wait: [WAIT, 0.9, 0.035, 2600], rings: [RINGS, 1.9, 0.05, 4000], end: [END, 0.6, 0.045, 0] };

function play(notes, long, loud) {
  if (!ctx || ctx.state !== 'running') { ctx?.resume?.().catch(() => {}); return; }
  for (const [pitch, at] of notes) {
    const o = ctx.createOscillator(); const g = ctx.createGain(); const from = ctx.currentTime + at;
    o.type = 'sine'; o.frequency.value = pitch;
    g.gain.setValueAtTime(0, from); g.gain.linearRampToValueAtTime(loud, from + 0.02); g.gain.exponentialRampToValueAtTime(0.0001, from + long);
    o.connect(g).connect(ctx.destination); o.start(from); o.stop(from + long);
  }
}
/** [kind]: 'ring' | 'wait' | 'rings' | 'end' | null for silence. */
export function tone(kind) {
  clearInterval(timer); timer = null;
  if (!kind) return;
  try { ctx ||= new (window.AudioContext || window.webkitAudioContext)(); } catch { return; }
  const [notes, long, loud, every] = HOW[kind];
  const once = () => play(notes, long, loud);
  once(); if (every) timer = setInterval(once, every);
}
