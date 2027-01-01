// Videos on posts that play by themselves: without sound, one at a time, only the one nearest the middle of the
// screen, and only once you have stopped there for a moment. The Android app does the same (AutoPlay.kt): change both.
import { dataSaverOn } from './dataSaver.js';

const KEY = 'porch_auto_play';
const CHOICES = ['always', 'wifi', 'never'];
export function autoPlayChoice() {
  try { const v = localStorage.getItem(KEY); return CHOICES.includes(v) ? v : 'wifi'; } catch { return 'wifi'; }
}
export function setAutoPlay(v) { try { localStorage.setItem(KEY, v); } catch { /* private mode */ } }

/** `choice`: always, wifi or never. Data saver on mobile data always wins. */
export const mayAutoPlay = (choice, mobileData, saver) =>
  (choice === 'always' ? !(saver && mobileData) : choice === 'wifi' ? !mobileData : false);

/** Is this mobile data? A phone whose browser can't tell counts as yes: it is their money. */
export function onMobileData(connection, phone) {
  if (connection?.saveData || connection?.type === 'cellular') return true;
  if (connection?.type && connection.type !== 'unknown') return false;
  return phone;
}

/** The one to play. `places`: [key, { top, bottom, tall }], the part in sight and how tall it is in all. */
export function pickVideo(places, screen) {
  let best = null; let away = Infinity;
  for (const [key, p] of places) {
    const seen = p.bottom - p.top;
    if (!(seen > 0 && p.tall > 0 && (seen >= p.tall * 0.6 || seen >= screen * 0.6))) continue;
    const far = Math.abs((p.top + p.bottom) / 2 - screen / 2);
    if (far < away) { best = key; away = far; }
  }
  return best;
}

// Only one video is heard at a time: when one starts with sound, or its sound is turned on, every other one that can be heard stops.
if (typeof document !== 'undefined') {
  const alone = (e) => {
    const on = e.target;
    if (on?.tagName !== 'VIDEO' || on.muted || on.paused) return;
    for (const v of document.querySelectorAll('video')) if (v !== on && !v.paused) v.pause();
  };
  document.addEventListener('play', alone, true);
  document.addEventListener('volumechange', alone, true);
}

/** A video you listen to stops when you scroll it away (not in full screen or the browser's small window). Returns how to end this. */
export function stopsOutOfSight(video) {
  if (typeof IntersectionObserver === 'undefined') return () => {};
  const look = new IntersectionObserver(([seen]) => {
    if (seen.intersectionRatio < 0.25 && !video.paused && document.fullscreenElement !== video && document.pictureInPictureElement !== video) video.pause();
  }, { threshold: [0, 0.25] });
  look.observe(video);
  return () => look.disconnect();
}

const cards = new Map();   // element -> tells the card whether its turn has come
let chosen = null; let timer = 0;

function look() {
  const phone = matchMedia('(pointer: coarse)').matches; const choice = autoPlayChoice();
  let next = null;
  const busy = [...document.querySelectorAll('video')].some((v) => !v.paused && !v.muted);   // somebody is listening to one
  if (!document.hidden && !busy && mayAutoPlay(choice, onMobileData(navigator.connection, phone), dataSaverOn())
      && (choice === 'always' || !matchMedia('(prefers-reduced-motion: reduce)').matches)) {
    const screen = window.innerHeight; const places = [];
    for (const el of cards.keys()) {
      const r = el.getBoundingClientRect(); const top = Math.max(0, r.top); const bottom = Math.min(screen, r.bottom);
      // nothing may lie over it (a story, a menu, another tab)
      if (bottom > top && el.contains(document.elementFromPoint(r.left + r.width / 2, (top + bottom) / 2))) places.push([el, { top, bottom, tall: r.height }]);
    }
    next = pickVideo(places, screen);
  }
  if (next === chosen) return;
  cards.get(chosen)?.(false);
  chosen = next;
  cards.get(chosen)?.(true);
}
const soon = () => { clearTimeout(timer); timer = setTimeout(look, 350); };

/** Joins in with a card; what comes back takes it out again. */
export function watchVideo(el, turn) {
  if (!cards.size) for (const [on, what] of [[window, 'scroll'], [window, 'resize'], [window, 'click'], [document, 'visibilitychange']]) on.addEventListener(what, soon, { capture: true, passive: true });
  cards.set(el, turn); soon();
  return () => {
    cards.delete(el); if (chosen === el) chosen = null;
    if (!cards.size) for (const [on, what] of [[window, 'scroll'], [window, 'resize'], [window, 'click'], [document, 'visibilitychange']]) on.removeEventListener(what, soon, { capture: true });
  };
}
