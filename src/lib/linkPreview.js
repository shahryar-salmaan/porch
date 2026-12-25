// Link previews (migration 062): the first web link in a post or message gets a card with the
// page's picture, title and site. The server keeps one copy per link; this file asks for it
// once per link while the page is open.
import { supabase } from '../supabase.js';
import { tokenize } from './richText.js';
import { porchLabel, porchPlace } from './porchLinks.js';

const cache = new Map(); // url -> Promise<preview | null>

/** The first outside web link in the text, tidied as the server keeps it, or null. */
export function firstLink(text) {
  for (const part of tokenize(text || '')) {
    if (part.type !== 'url' || porchPlace(part.value)) continue;
    try {
      const u = new URL(part.value);
      u.hash = '';
      return u.toString();
    } catch { /* not a link after all */ }
  }
  return null;
}

/** "facebook.com": the site, without www. */
export function siteOf(url) {
  try { return new URL(url).hostname.replace(/^(www|m)\./, ''); } catch { return url; }
}

const TRACKING = /^(utm_|fbclid|gclid|igsh|igshid|si=|mibextid|ref=|ref_src)/i;

/** The address without https://, www. and tracking bits, cut short when long. A link to Porch says what it is: "@nadia". */
export function shortLink(url, max = 42) {
  const porch = porchLabel(url);
  if (porch) return porch;
  const [path, query = ''] = url.replace(/^https?:\/\/(www\.)?/i, '').split('#')[0].split(/\?(.*)/s);
  const kept = query.split('&').filter((q) => q && !TRACKING.test(q)).join('&');
  const s = (kept ? `${path}?${kept}` : path).replace(/\/+$/, '');
  return s.length <= max ? s : `${s.slice(0, max - 1)}…`;
}

// Sites that show our server a sign-in or "are you a robot" page: that title says nothing about the link.
const WALL = /^(log ?in|sign ?(in|up)|login)\b|\b(log ?in|sign ?up)$|just a moment|attention required|access denied|are you a robot|captcha|page not found|^(403|404|error)\b/i;

/** The page's title, or null when it is only a sign-in page's. */
export function usefulTitle(p) {
  const t = p?.title?.trim();
  return t && !WALL.test(t) ? t : null;
}

/** True when the message is a link to another site and nothing else. */
export function isOnlyLink(text) {
  return /^https?:\/\/\S+$/.test((text || '').trim()) && firstLink(text) !== null;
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
