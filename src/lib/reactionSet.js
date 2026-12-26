// Changing your own reactions (ReactionsEditor.jsx). The app does the same in ReactionsEditor.kt.
/** Picking `emoji` with place `at` chosen (null: none): [new set, place chosen after it], or null when there is no room. */
export function putReaction(list, at, emoji, max = 7) {
  const there = list.indexOf(emoji);
  if (at !== null && at < list.length) {
    const next = [...list];
    if (there >= 0) next[there] = list[at]; // it is in your set already: the two change places
    next[at] = emoji;
    return [next, at];
  }
  if (there >= 0) return [list, there];
  if (list.length >= max) return null;
  return [[...list, emoji], at !== null && list.length + 1 < max ? list.length + 1 : null];
}
export function moveReaction(list, from, to) {
  const next = [...list];
  next.splice(to, 0, ...next.splice(from, 1));
  return next;
}
