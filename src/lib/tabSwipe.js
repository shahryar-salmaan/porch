// On a phone: slide left or right on a main page to go to the next one in the bar at the bottom.
// Only on the main pages themselves, and never where something of its own slides sideways (stories, photos, chips).

const FAR = 60;    // how far a slide goes at least, in pixels
const EDGE = 24;   // the browser's own "back" starts here

/** 1: the next tab, -1: the one before, 0: not a slide. */
export function slideTo({ dx, dy, ms, x, width }) {
  if (x < EDGE || x > width - EDGE || ms > 700) return 0;
  if (Math.abs(dx) < FAR || Math.abs(dx) < Math.abs(dy) * 2) return 0;
  return dx < 0 ? 1 : -1;
}

/** The address of the tab beside this one, or null at the ends and on other pages. */
export function tabBeside(hrefs, hash, step) {
  const at = hrefs.indexOf(!hash || hash === '#' ? '#/' : hash);
  return at < 0 ? null : hrefs[at + step] || null;
}

/** Something that is held or slides by itself, from the finger up to the page. */
function takesSlides(el, page) {
  for (let e = el; e && e !== page; e = e.parentElement) {
    if (e.matches('input, textarea, select, video, audio, canvas, [contenteditable="true"], [role="dialog"], [role="slider"]')) return true;
    const look = getComputedStyle(e);
    if (look.position === 'fixed' || look.touchAction === 'none') return true;
    if (e.scrollWidth > e.clientWidth + 1 && /auto|scroll/.test(look.overflowX)) return true;
  }
  return false;
}

function go(href, step) {
  const root = document.documentElement;
  if (!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches) { window.location.hash = href; return; }
  root.dataset.slide = step > 0 ? 'next' : 'back';
  const move = document.startViewTransition(() => new Promise((done) => { window.location.hash = href; setTimeout(done, 60); }));
  move.ready.catch(() => {});   // not drawn (the page is hidden, say): the new page is there anyway
  move.finished.catch(() => {}).then(() => { delete root.dataset.slide; });
}

/** Call once; gives back how to stop. */
export function startTabSwipe() {
  let from = null;
  const start = (e) => {
    from = null;
    const page = document.querySelector('main.container');
    if (e.touches.length !== 1 || !matchMedia('(max-width: 640px)').matches || !page?.contains(e.target) || takesSlides(e.target, page)) return;
    from = { x: e.touches[0].clientX, y: e.touches[0].clientY, at: e.timeStamp };
  };
  const end = (e) => {
    const f = from; from = null;
    if (!f || e.touches.length || document.documentElement.dataset.slide || String(window.getSelection() || '')) return;
    const p = e.changedTouches[0];
    const step = slideTo({ dx: p.clientX - f.x, dy: p.clientY - f.y, ms: e.timeStamp - f.at, x: f.x, width: window.innerWidth });
    if (!step) return;
    const hrefs = [...document.querySelectorAll('.topbar .tabs > a')].filter((a) => a.offsetParent || a.getClientRects().length).map((a) => a.getAttribute('href'));
    const href = tabBeside(hrefs, window.location.hash, step);
    if (href) go(href, step);
  };
  const stop = () => { from = null; };   // a second finger, or the page began to scroll
  const on = [['touchstart', start], ['touchend', end], ['touchcancel', stop]];
  on.forEach(([k, f]) => window.addEventListener(k, f, { passive: true }));
  return () => on.forEach(([k, f]) => window.removeEventListener(k, f));
}
