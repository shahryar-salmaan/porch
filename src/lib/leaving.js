// Pop-ups, sheets and menus leave as softly as they came. React takes a closed one off the page at once, so what it took off
// is put back for a moment, only to be looked at: nothing in it can be pressed, read out or played. One place for all of them,
// so a new pop-up needs nothing. How they move is in motion.css (.is-leaving).
export const LEAVES = ['sheet-backdrop', 'modal-backdrop', 'modal-back', 'admin-panel-backdrop', 'msg-sheet-back', 'photo-viewer', 'menu', 'react-picker', 'toast'];
const MOST = 400;   // ms; it is gone by then, whatever the animation did

/** Whether this leaves softly: it was taken off by itself, not together with its page, and not only moved. */
export const leavesSoftly = (el, parent) => el.nodeType === 1 && !el.isConnected && parent.isConnected
  && !el.classList.contains('is-leaving') && LEAVES.some((c) => el.classList.contains(c));

// how far lists are scrolled: taken off the page they forget it, and a long sheet jumped to its top while leaving
const scrolled = new WeakMap();

function leave(el, parent, before) {
  el.classList.add('is-leaving');
  el.inert = true;
  el.setAttribute('aria-hidden', 'true');
  parent.insertBefore(el, before?.parentNode === parent ? before : null);
  for (const x of [el, ...el.querySelectorAll('*')]) if (scrolled.get(x)) x.scrollTop = scrolled.get(x);
  el.querySelectorAll('video, audio').forEach((m) => m.pause());
  const gone = () => { clearTimeout(timer); el.remove(); };
  const timer = setTimeout(gone, MOST);
  el.addEventListener('animationend', (e) => { if (e.target === el) gone(); });
}

export function watchLeaving() {
  if (!window.MutationObserver || !('inert' in HTMLElement.prototype)) return;
  const still = matchMedia('(prefers-reduced-motion: reduce)');
  document.addEventListener('scroll', (e) => { if (e.target !== document) scrolled.set(e.target, e.target.scrollTop); }, { capture: true, passive: true });
  // told before the next picture is drawn, so nothing flickers
  new MutationObserver((changes) => {
    if (still.matches || document.hidden) return;
    for (const c of changes) for (const el of c.removedNodes) if (leavesSoftly(el, c.target)) leave(el, c.target, c.nextSibling);
  }).observe(document.body, { childList: true, subtree: true });
}
