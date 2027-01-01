// Double tap on a photo, a video or a card in a chat reacts, like on words. These open something on a tap, so the
// tap waits a moment: a second one means "react", none means "open it after all".
export const OPENS = '.msg-img, button.video-box, a.shared-post, a.link-card';
export const WAIT = 260;

/** `wait` is kept by the caller between taps. Give it every click before the photo or card gets it. */
export function tapOrTwice(e, wait, twice, later = setTimeout, never = clearTimeout) {
  if (!e.detail || e.ctrlKey || e.metaKey || e.shiftKey) return; // the keyboard, our own click below, "open in a new tab"
  const on = e.target.closest?.(OPENS);
  if (!on) return;
  e.preventDefault();
  e.stopPropagation();
  const again = wait.on === on;
  never(wait.timer);
  wait.on = null;
  if (again) { wait.at = Date.now(); twice(); return; }
  if (Date.now() - (wait.at || 0) < 400) return; // a third quick tap
  wait.on = on;
  wait.timer = later(() => { wait.on = null; if (on.isConnected) on.click(); }, WAIT);
}
