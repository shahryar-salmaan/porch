// Getting the Android app onto a phone: which phone this is, and whether this browser can download it.

export const isAndroid = (ua = navigator.userAgent) => /Android/i.test(ua);
export const isIPhone = (ua = navigator.userAgent) => /iPhone|iPod|iPad/i.test(ua);

// Links tapped inside Messenger, Facebook, Instagram, TikTok... open in that app's own small browser,
// which often can't download an app file. Those people need Chrome first.
export const insideAnotherApp = (ua = navigator.userAgent) =>
  /FBAN|FBAV|FB_IAB|FBIOS|Instagram|Messenger|musical_ly|BytedanceWebview|TikTok|Snapchat|Twitter|\bLine\/|LinkedInApp|; wv\)/i.test(ua);

/** Opens an https page in Chrome from inside another Android app, or in this browser if there's no Chrome. */
export function chromeLink(url) {
  const u = new URL(url);
  return `intent://${u.host}${u.pathname}#Intent;scheme=https;package=com.android.chrome;S.browser_fallback_url=${encodeURIComponent(url)};end`;
}

const KEY = 'porch.getapp.until';
const DAY = 86400000;
/** Has this person put the "get the app" messages away for now (three days), or for good (they have the app)? */
export function appAskHidden(now = Date.now(), store = localStorage) {
  try { return Number(store.getItem(KEY)) > now; } catch { return true; }
}
export function hideAppAsk(forGood = false, now = Date.now(), store = localStorage) {
  try { store.setItem(KEY, String(now + (forGood ? 3650 : 3) * DAY)); } catch { /* private window: it shows again */ }
}
