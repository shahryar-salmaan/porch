// "Interested in posts from ...?" (update 112): asked under a post in For You now and then, at most twice a visit and
// not again for three hours. The database says which posts it makes sense for (post.ask); this picks among them.
// The Android app does the same (pickAsk in FeedCards.kt).
const REST = 3 * 3600000;
const FIRST = 3, GAP = 12, MOST = 2; // never at the very top, never close together

/** The ids to ask about: [asked] and up to MOST in all, going down the list. */
export function pickAsk(posts, asked) {
  const out = new Set(asked);
  let last = -GAP;
  posts.forEach((p, i) => {
    if (out.has(p.id)) last = i;
    else if (p.ask && out.size < MOST && i >= FIRST && i - last >= GAP) { out.add(p.id); last = i; }
  });
  return out;
}

const key = (me) => `porch.asked.${me}`;
export const mayAsk = (me, now = Date.now()) => now - Number(localStorage.getItem(key(me)) || 0) >= REST;
export const didAsk = (me, now = Date.now()) => localStorage.setItem(key(me), String(now));
