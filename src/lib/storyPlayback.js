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
