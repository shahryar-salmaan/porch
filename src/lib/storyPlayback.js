export function storyKeyAction(event, inEditor) {
  if (event.repeat || event.isComposing || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return null;
  if (event.key === 'Escape') return 'close';
  if (inEditor) return null;
  if (event.key === 'ArrowLeft') return 'prev';
  if (event.key === 'ArrowRight') return 'next';
  return null;
}

export function storyProgress(elapsed, duration) {
  return Math.max(0, Math.min(1, elapsed / duration));
}

/** A side of the turning cube: `away` is how many people it is from the front (-1 to 1). Degrees round the shared edge. */
export const cubeTurn = (away) => 90 * Math.max(-1, Math.min(1, away));

/** How big the heart under the finger is after `ms` of holding: 0 at first, 1 when it is full. */
export function heartGrown(ms) {
  const t = Math.max(0, Math.min(1, ms / 2600));
  return 1 - (1 - t) * (1 - t);
}

/** Where a person's stories start: the first one you haven't seen, or the first of all. */
export const firstUnseen = (stories) => Math.max(0, stories.findIndex((s) => !s.seen));

/** What the phone does under the finger while the heart grows: a tick at once, then a slow rhythm that gets faster and longer. Tick, pause, tick, pause… */
export function heartBuzz() {
  const out = [];
  for (let at = 0; at < 6000;) {
    const t = Math.min(1, at / 2600);
    const tick = Math.round(18 + 6 * t); const pause = Math.round(210 - 176 * (1 - (1 - t) ** 2));
    out.push(tick, pause); at += tick + pause;
  }
  return out;
}
