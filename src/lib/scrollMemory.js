// Back and Forward return you to where you were on the page, like other apps.
//
// Each page visit gets a key in the browser history. While you scroll, the
// position is saved under that key. Following a link opens the new page at
// the top; going Back finds the saved key and scrolls there again once the
// page has loaded enough to be that tall.

const STORE = 'porch-scroll';
const WAIT_MS = 4000;

function readAll() {
  try { return JSON.parse(sessionStorage.getItem(STORE)) || {}; } catch { return {}; }
}

function save(key, y) {
  if (!key) return;
  const all = readAll();
  all[key] = Math.round(y);
  const keys = Object.keys(all);
  // Keep only the most recent visits.
  if (keys.length > 60) for (const k of keys.slice(0, keys.length - 60)) delete all[k];
  try { sessionStorage.setItem(STORE, JSON.stringify(all)); } catch { /* storage full or blocked */ }
}

export function saved(key) {
  return key ? readAll()[key] : undefined;
}

const newKey = () => Math.random().toString(36).slice(2, 10);

// The key of the history entry being shown; gives a new entry its key.
// Returns { key, returning }: returning is true when the entry already had a key (Back/Forward).
export function enterEntry(history = window.history) {
  const key = history.state?.porchScroll;
  if (key) return { key, returning: true };
  const fresh = newKey();
  try { history.replaceState({ ...(history.state || {}), porchScroll: fresh }, ''); } catch { /* ignore */ }
  return { key: fresh, returning: false };
}

// Scroll to y as soon as the page is tall enough, giving up after a few seconds
// or as soon as the person scrolls themselves.
export function restoreTo(y, win = window, doc = document) {
  if (!(y > 0)) { win.scrollTo(0, 0); return () => {}; }
  let done = false;
  const stop = () => { done = true; cleanup(); };
  const events = ['wheel', 'touchstart', 'keydown', 'mousedown'];
  const cleanup = () => events.forEach((e) => win.removeEventListener(e, stop));
  events.forEach((e) => win.addEventListener(e, stop, { passive: true, once: true }));
  const started = Date.now();
  const step = () => {
    if (done) return;
    const max = doc.documentElement.scrollHeight - win.innerHeight;
    if (max >= y - 2) { win.scrollTo(0, y); stop(); return; }
    if (Date.now() - started > WAIT_MS) { win.scrollTo(0, Math.max(0, max)); stop(); return; }
    win.requestAnimationFrame(step);
  };
  step();
  return stop;
}

// Start remembering scroll positions. Call once; returns a function for hash changes.
export function startScrollMemory() {
  if ('scrollRestoration' in window.history) window.history.scrollRestoration = 'manual';
  let current = enterEntry().key;
  let pending = 0;
  window.addEventListener('scroll', () => {
    if (pending) return;
    pending = window.setTimeout(() => { pending = 0; save(current, window.scrollY); }, 150);
  }, { passive: true });
  let cancel = () => {};
  return function onRouteChange() {
    cancel();
    window.clearTimeout(pending);
    pending = 0;
    const { key, returning } = enterEntry();
    current = key;
    cancel = returning ? restoreTo(saved(key)) : (window.scrollTo(0, 0), () => {});
  };
}
