// Link previews (migration 062): the first web link in a post or message gets a card with the
// page's picture, title and site. The server keeps one copy per link; this file asks for it
// once per link while the page is open.
import { supabase } from '../supabase.js';
import { tokenize, sameSiteHash } from './richText.js';

const cache = new Map(); // url -> Promise<preview | null>

/** The first outside web link in the text, tidied as the server keeps it, or null. */
export function firstLink(text) {
  for (const part of tokenize(text || '')) {
    if (part.type !== 'url' || sameSiteHash(part.value)) continue;
    try {
      const u = new URL(part.value);
      u.hash = '';
      return u.toString();
    } catch { /* not a link after all */ }
  }
  return null;
}

async function load(url) {
  // Most links were seen before: read the kept copy first, ask the server only when it's new.
  const { data } = await supabase.from('link_previews').select('url, ok, title, description, image, site').eq('url', url).maybeSingle();
  if (data) return data.ok ? data : null;
  const { data: fresh, error } = await supabase.functions.invoke('link-preview', { body: { url } });
  if (error || !fresh?.ok) return null;
  return fresh;
}

/** The preview for a link, or null when the page has nothing to show (or it can't be read now). */
export function linkPreview(url) {
  if (!cache.has(url)) {
    const p = load(url).catch(() => null);
    cache.set(url, p);
    // a failure may be passing (offline, busy): allow another try later
    p.then((v) => { if (!v) setTimeout(() => cache.delete(url), 60_000); });
  }
  return cache.get(url);
}
