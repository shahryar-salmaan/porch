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
  const t = Math.max(0, Math.min(1, ms / 1400));
  return 1 - (1 - t) * (1 - t);
}

/** Where a person's stories start: the first one you haven't seen, or the first of all. */
export const firstUnseen = (stories) => Math.max(0, stories.findIndex((s) => !s.seen));
