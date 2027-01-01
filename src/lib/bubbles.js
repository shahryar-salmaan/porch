// Chat bubbles from the shop (update 138): what their style and colours mean is at the top of
// supabase/tools/shop_bubbles.py. The Android app reads them the same way (BubbleArt.kt).
const known = new Map();

// How large everything is, of what the shop's drawings say: at their full size they were louder than the words.
const SMALLER = 0.85;

// [first], [last]: its place among messages one person sent in a row. The drawings on top belong to the first, those below to the last.
function read(item, first, last) {
  const [room, ...places] = item.style.split('|');
  const rooms = room.split(' ').map((n) => Number(n) * SMALLER);
  if (rooms.length < 5 || !rooms.every(Number.isFinite)) return null;
  const [a, z, words, edge] = item.colors;
  const all = places.map((p, g) => {
    const [at, size, x, y] = p.replace('<', '').split(' ');
    return { top: at[0] === 't', left: at[1] === 'l', behind: p[0] === '<', size: size * SMALLER, x: x * SMALLER, y: y * SMALLER, art: (item.art || []).filter((l) => (l.g || 0) === g) };
  });
  const list = all.filter((p) => (p.top ? first : last));
  // room beside the words only where a large drawing stands in front; the small ones below (paws, a coin) fit under them
  const side = (l, r) => (list.some((p) => p.left === l && !p.behind && (p.top || p.size >= 30 * SMALLER)) ? r : Math.min(r, 4));
  // the same on both sides, or the words don't stand in the middle of their bubble
  const above = first ? rooms[0] : 0, below = last ? rooms[1] : 0, beside = Math.max(side(true, rooms[2]), side(false, rooms[3])), least = list.length ? rooms[4] : 0;
  // how far the drawings stick out at the sides, so the screen's edge never cuts them (the same for all in a row, or their edges wouldn't line up)
  const out = (l) => Math.max(0, ...all.filter((p) => p.left === l).map((p) => (l ? -p.x : p.x)));
  return {
    places: list,
    css: { '--wb-a': a, '--wb-z': z, '--wb-ink': words, '--wb-edge': edge?.[0] === '#' ? edge : 'transparent', '--wb-t': `${above}px`, '--wb-b': `${below}px`,
      '--wb-x': `${beside}px`, '--wb-min': `${least}px`, '--wb-ol': `${out(true)}px`, '--wb-or': `${out(false)}px` },
  };
}

/** A shop item as { places, css }, or null when it isn't a bubble this version can draw. */
export function bubbleOf(item, first = true, last = true) {
  if (item?.kind !== 'bubble') return null;
  const key = `${item.id}/${item.style}/${item.art_key || ''}/${first}/${last}`;
  if (!known.has(key)) {
    let b = null;
    try { b = read(item, first, last); } catch { /* made for a newer version */ }
    known.set(key, b);
  }
  return known.get(key);
}
