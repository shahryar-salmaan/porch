// Social links on a profile: which site, the name there, and the site's sign. SocialLinks.kt (Android) does the same.
export const cleanLink = (s) => {
  const v = (s || '').trim();
  return !v || /^https?:\/\//i.test(v) ? v : `https://${v}`;
};
// "Instagram", "YouTube"… or the site's own name.
export function linkName(url) {
  let host = '';
  try { host = new URL(cleanLink(url)).hostname.replace(/^(www|m)\./, '').toLowerCase(); } catch { return url; }
  const names = [['facebook.com', 'Facebook'], ['fb.com', 'Facebook'], ['instagram.com', 'Instagram'], ['youtube.com', 'YouTube'],
    ['youtu.be', 'YouTube'], ['tiktok.com', 'TikTok'], ['x.com', 'X'], ['twitter.com', 'X'], ['linkedin.com', 'LinkedIn'],
    ['github.com', 'GitHub'], ['behance.net', 'Behance'], ['threads.net', 'Threads'], ['snapchat.com', 'Snapchat'],
    ['spotify.com', 'Spotify'], ['t.me', 'Telegram']];
  return names.find(([h]) => host === h || host.endsWith(`.${h}`))?.[1] || host;
}

const BY_NAME = ['Instagram', 'TikTok', 'X', 'Threads', 'GitHub', 'Telegram', 'Behance', 'Facebook', 'YouTube'];
const NOT_A_NAME = ['share', 'p', 'reel', 'reels', 'explore', 'stories', 'people', 'groups', 'pages', 'profile.php', 'story.php', 'watch', 'photo', 'events', 'search', 'home', 'intent', 'i', 's', 'login'];

/** Someone's name on that site, "@ann" from "https://www.instagram.com/ann/?igsh=1", or null when the address doesn't say it. */
export function linkHandle(url) {
  const parts = url.split(/[?#]/)[0].replace(/^.*?:\/\//, '').split('/').slice(1).filter(Boolean);
  const site = linkName(url);
  let name;
  if ((site === 'Snapchat' && parts[0] === 'add') || (site === 'LinkedIn' && parts[0] === 'in')) name = parts.length === 2 ? parts[1] : '';
  else if (BY_NAME.includes(site) && parts.length === 1 && (site !== 'YouTube' || parts[0].startsWith('@'))) [name] = parts;
  name = (name || '').replace(/^@/, '');
  return NOT_A_NAME.includes(name.toLowerCase()) || !/^[A-Za-z0-9._-]{2,40}$/.test(name) ? null : `@${name}`;
}

/** What each link is called: the name on that site, else the site; two of the same get a number. The same link twice counts once. */
export function linkLabels(links) {
  const seen = {};
  const urls = new Map(links.filter(Boolean).map((u) => [u.replace(/\/+$/, ''), u]).reverse());
  return [...urls.values()].reverse().map((url) => {
    const site = linkName(url);
    const base = linkHandle(url) || site;
    const n = seen[site + base] = (seen[site + base] || 0) + 1;
    return { url, site, label: n > 1 ? `${base} ${n}` : base };
  });
}

// Simple outlines, the same as PorchIcons.Site… on Android
export const SITE_SIGNS = {
  Instagram: ['M7 2h10a5 5 0 0 1 5 5v10a5 5 0 0 1-5 5H7a5 5 0 0 1-5-5V7a5 5 0 0 1 5-5Z', 'M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z', 'M17.5 6.5h.01'],
  Facebook: ['M18 2h-3a5 5 0 0 0-5 5v3H7v4h3v8h4v-8h3l1-4h-4V7a1 1 0 0 1 1-1h3z'],
  YouTube: ['M6 5h12a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4H6a4 4 0 0 1-4-4V9a4 4 0 0 1 4-4Z', 'm10 15 5-3-5-3z'],
  TikTok: ['M9 12a4 4 0 1 0 4 4V4a5 5 0 0 0 5 5'],
  X: ['M4 4h4l12 16h-4z', 'M4 20l6.8-6.8', 'M13.2 10.8 20 4'],
};
