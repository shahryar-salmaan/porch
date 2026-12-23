import { lazy } from 'react';

// Screens you may not need are downloaded when first opened, so Porch starts faster on slow internet.
// After an update, a tab left open asks for files that no longer exist: reload once to get the new
// version, instead of showing an error.
const KEY = 'porch.reloadedForUpdate';
const RELOAD_GAP = 60_000;

/** Whether a failed download should reload the page: only online, and not again right after a reload. */
export function shouldReload(lastReload, now, online = true) {
  return online && !(Number(lastReload) > 0 && now - Number(lastReload) < RELOAD_GAP);
}

/** `load` is `() => import('./Page.jsx')`; `name` picks one component from it. */
export function lazyPage(load, name = 'default') {
  const get = async () => {
    try {
      return { default: (await load())[name] };
    } catch (first) {
      // a hiccup in the connection: try once more before anything else
      await new Promise((r) => { setTimeout(r, 800); });
      try {
        return { default: (await load())[name] };
      } catch {
        let last = 0;
        try { last = sessionStorage.getItem(KEY); } catch { /* private mode */ }
        if (shouldReload(last, Date.now(), navigator.onLine !== false)) {
          try { sessionStorage.setItem(KEY, String(Date.now())); } catch { throw first; } // can't remember it: don't risk a loop
          window.location.reload();
          return new Promise(() => {}); // the page is going away
        }
        throw first;
      }
    }
  };
  const Page = lazy(get);
  Page.preload = () => load().catch(() => {});
  return Page;
}
