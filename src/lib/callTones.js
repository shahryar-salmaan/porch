// Porch's own ringing and waiting sounds, made here (no files, nothing taken from elsewhere).
let ctx = null;
let timer = null;
const RING = [[659, 0], [784, 0.16], [988, 0.32], [784, 0.56], [988, 0.72]];   // someone calls you
const WAIT = [[523, 0], [659, 0.18]];                                          // you call: their phone is looked for
const RINGS = [[440, 0], [554, 0.02]];                                         // it rings there
const END = [[554, 0], [415, 0.16]];                                           // it is over
// how long a note sounds, how loud, and how often it all comes again (Android: tools/call_sounds.py)
const HOW = { ring: [RING, 0.45, 0.16, 2000], wait: [WAIT, 0.3, 0.05, 2000], rings: [RINGS, 1.5, 0.07, 4000], end: [END, 0.35, 0.06, 0] };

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
