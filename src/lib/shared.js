// Porch installed from the browser stands in the phone's Share list (share_target in public/manifest.webmanifest).
// What another app sends arrives in the address and becomes the start of a new post.

/** The words in an address such as /?shared_text=hello&shared_url=https://a.b, or ''. */
export function sharedWords(search) {
  const q = new URLSearchParams(search);
  const [title, text, url] = ['title', 'text', 'url'].map((k) => (q.get(`shared_${k}`) || '').trim());
  const words = text || (url ? '' : title);
  return [words, words.includes(url) ? '' : url].filter(Boolean).join('\n').slice(0, 4000);
}

let waiting = '';
/** Once, when the site opens: reads it and cleans the address, so a reload doesn't bring it back. */
export function readShared() {
  waiting = sharedWords(window.location.search);
  if (/[?&]shared_/.test(window.location.search)) window.history.replaceState(null, '', `${window.location.pathname}#/`);
}
export const sharedWaits = () => Boolean(waiting);
export const takeShared = () => { const w = waiting; waiting = ''; return w; };
