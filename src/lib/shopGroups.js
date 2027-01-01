// The shop's collections, one after the other. Neighbours with a single thing here (the matching sets,
// one of each kind) share a heading (pack null), or every row would hold one card and nothing else.
// The Android app does the same (shopGroups in CoinShop.kt).
export function shopGroups(list, together = true) {
  const packs = new Map();
  for (const i of list) packs.set(i.pack || '', [...(packs.get(i.pack || '') || []), i]);
  const out = [];
  const all = [...packs];
  for (let n = 0; n < all.length; n++) {
    let end = n;
    while (together && end < all.length && all[end][0] && all[end][1].length === 1) end++;
    if (end - n > 1) { out.push({ pack: null, items: all.slice(n, end).flatMap(([, items]) => items) }); n = end - 1; }
    else out.push({ pack: all[n][0], items: all[n][1] });
  }
  return out;
}
