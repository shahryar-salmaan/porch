// Chat bubbles from the shop (update 138): what their style and colours mean is at the top of
// supabase/tools/shop_bubbles.py. The Android app reads them the same way (BubbleArt.kt).
const known = new Map();

function read(item) {
  const [room, ...places] = item.style.split('|');
  const [above, below, left, right, least] = room.split(' ').map(Number);
  if (![above, below, left, right, least].every(Number.isFinite)) return null;
  const [a, z, words, edge] = item.colors;
  const list = places.map((p, g) => {
    const [at, size, x, y] = p.replace('<', '').split(' ');
    return { top: at[0] === 't', left: at[1] === 'l', behind: p[0] === '<', size: Number(size), x: Number(x), y: Number(y), art: (item.art || []).filter((l) => (l.g || 0) === g) };
  });
  // how far the drawings stick out at the sides, so the screen's edge never cuts them
  const out = (l) => Math.max(0, ...list.filter((p) => p.left === l).map((p) => (l ? -p.x : p.x)));
  return {
    places: list,
    css: { '--wb-a': a, '--wb-z': z, '--wb-ink': words, '--wb-edge': edge?.[0] === '#' ? edge : 'transparent', '--wb-t': `${above}px`, '--wb-b': `${below}px`,
      '--wb-l': `${left}px`, '--wb-r': `${right}px`, '--wb-min': `${least}px`, '--wb-ol': `${out(true)}px`, '--wb-or': `${out(false)}px` },
  };
}

/** A shop item as { places, css }, or null when it isn't a bubble this version can draw. */
export function bubbleOf(item) {
  if (item?.kind !== 'bubble') return null;
  const key = `${item.id}/${item.style}/${item.art_key || ''}`;
  if (!known.has(key)) {
    let b = null;
    try { b = read(item); } catch { /* made for a newer version */ }
    known.set(key, b);
  }
  return known.get(key);
}
