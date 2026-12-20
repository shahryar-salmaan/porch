// Remembers which posts you saw in the feed and how long they were on screen,
// so "For you" can show posts people actually enjoy and move ones you've seen
// down. Only the post id and seconds are sent; only you can read your own rows.
import { supabase } from '../supabase.js';

const shown = new Map();   // post id -> time it came on screen
const pending = new Map(); // post id -> ms on screen, not sent yet
const els = new Map();     // element -> post id
let observer = null;
let off = false;           // the database doesn't have update 027 yet
let sending = false;
let lastFlush = Date.now();

function leave(id) {
  const since = shown.get(id);
  if (since == null) return;
  shown.delete(id);
  const ms = Date.now() - since;
  if (ms >= 800) pending.set(id, (pending.get(id) || 0) + ms);   // a quick scroll past isn't a view
}

async function flush(wasVisible = document.visibilityState === 'visible') {
  const now = Date.now();
  // time in the feed: only while the page is in front, at most 2 minutes per batch
  const seconds = wasVisible && els.size ? Math.min(120, Math.round((now - lastFlush) / 1000)) : 0;
  lastFlush = now;
  if (off || sending || (!pending.size && !seconds)) return;
  const items = [...pending].slice(0, 100).map(([id, ms]) => ({ id, ms: Math.round(ms) }));
  sending = true;
  try {
    const { error } = await supabase.rpc('record_post_views', { p_items: items, p_seconds: seconds });
    if (error) {
      if (error.code === 'PGRST202') off = true;
      return;
    }
    for (const { id, ms } of items) {
      const remaining = (pending.get(id) || 0) - ms;
      if (remaining > 0) pending.set(id, remaining);
      else pending.delete(id);
    }
  } finally { sending = false; }
}

function start() {
  if (observer) return;
  observer = new IntersectionObserver((entries) => {
    for (const e of entries) {
      const id = els.get(e.target);
      if (id == null) continue;
      if (e.isIntersecting && document.visibilityState === 'visible') { if (!shown.has(id)) shown.set(id, Date.now()); }
      else leave(id);
    }
  }, { threshold: 0.5 });
  setInterval(() => {
    for (const id of [...shown.keys()]) { leave(id); shown.set(id, Date.now()); }
    flush();
  }, 10000);
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') { [...shown.keys()].forEach(leave); flush(true); }
    else lastFlush = Date.now();
  });
}

// Call from a post card; returns the clean-up function.
export function watchPost(el, id) {
  if (!el || !id || off || typeof IntersectionObserver === 'undefined') return () => {};
  start();
  els.set(el, id);
  observer.observe(el);
  return () => {
    observer.unobserve(el);
    els.delete(el);
    leave(id);
  };
}
