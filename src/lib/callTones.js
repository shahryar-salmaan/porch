// Porch's own ringing and waiting sounds, made here (no files, nothing taken from elsewhere).
let ctx = null;
let timer = null;
const RING = [[659, 0], [784, 0.16], [988, 0.32], [784, 0.56], [988, 0.72]];   // someone calls you
const WAIT = [[440, 0], [554, 0.02]];                                          // you wait for them

function play(notes, long, loud) {
  if (!ctx || ctx.state !== 'running') { ctx?.resume?.().catch(() => {}); return; }
  for (const [pitch, at] of notes) {
    const o = ctx.createOscillator(); const g = ctx.createGain(); const from = ctx.currentTime + at;
    o.type = 'sine'; o.frequency.value = pitch;
    g.gain.setValueAtTime(0, from); g.gain.linearRampToValueAtTime(loud, from + 0.02); g.gain.exponentialRampToValueAtTime(0.0001, from + long);
    o.connect(g).connect(ctx.destination); o.start(from); o.stop(from + long);
  }
}
/** [kind]: 'ring' | 'wait' | null for silence. */
export function tone(kind) {
  clearInterval(timer); timer = null;
  if (!kind) return;
  try { ctx ||= new (window.AudioContext || window.webkitAudioContext)(); } catch { return; }
  const once = () => (kind === 'ring' ? play(RING, 0.45, 0.16) : play(WAIT, 1.1, 0.05));
  once(); timer = setInterval(once, kind === 'ring' ? 2000 : 3500);
}
