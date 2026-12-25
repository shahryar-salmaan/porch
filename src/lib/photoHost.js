import { APP } from '../config.js';

// Public photos come from Porch's helper at Cloudflare (cloudflare/photos.js) instead of Supabase, which has a
// small monthly limit on traffic. The address saved in the database stays Supabase's: it's changed only when a
// picture is shown, and if the helper doesn't answer the picture comes from Supabase as before.
const PUBLIC = '/storage/v1/object/public/';
const HOST = APP.photosUrl.replace(/\/+$/, '');
const HOME = (import.meta.env?.VITE_SUPABASE_URL || '').replace(/\/+$/, '') + PUBLIC;

export function makePhotoHost(host, home, now = Date.now) {
  const failed = new Set();
  let troubles = 0, last = 0; // three in a minute: the helper gets a minute's rest
  const resting = () => { if (now() - last > 60000) { troubles = 0; failed.clear(); } return troubles >= 3; };
  const from = (url) => (host && typeof url === 'string' && url.startsWith(home) && /^(photos|bot-avatars)\//.test(url.slice(home.length))
    ? url.slice(home.length).split('?')[0] : null);
  return {
    /** Where to load this picture from. */
    fast(url) {
      const path = !resting() && !failed.has(url) ? from(url) : null;
      return path ? `${host}/${path}` : url;
    },
    /** A picture didn't load: its address at Supabase, or null when it didn't come from the helper. */
    instead(url) {
      if (!host || typeof url !== 'string' || !url.startsWith(`${host}/`)) return null;
      const back = home + url.slice(host.length + 1);
      if (!failed.has(back)) { resting(); failed.add(back); troubles++; last = now(); }
      return back;
    },
    /** These photos were deleted: the helper drops its copies. */
    forget(paths, send = fetch) {
      if (!host) return;
      for (let i = 0; i < paths.length; i += 40) {
        Promise.resolve(send(`${host}/forget`, { method: 'POST', body: JSON.stringify(paths.slice(i, i + 40)), keepalive: true })).catch(() => {});
      }
    },
  };
}

const live = makePhotoHost(HOST, HOME);
export const fastPhoto = live.fast;
export const forgetPhotos = live.forget;

/** Any picture on the site that fails at the helper is asked from Supabase, before anything else notices. */
export function watchPhotos() {
  window.addEventListener('error', (e) => {
    const el = e.target;
    const back = el?.tagName === 'IMG' ? live.instead(el.src) : null;
    if (!back) return;
    e.stopImmediatePropagation();
    el.src = back;
  }, true);
}
