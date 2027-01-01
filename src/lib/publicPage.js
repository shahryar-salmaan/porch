// The public page of a profile, porch.bd/@name (database update 173). api/page.js (at Vercel) puts the person's name and
// picture in the page's head, for the card other apps show under the link, and their page's contents in the page itself.
import { makePhotoHost } from './photoHost.js';

/** "nadia" from the path "/@Nadia", else null. */
export function atName(path) {
  const m = /^\/@([a-z0-9][a-z0-9._-]{1,18}[a-z0-9])\/?$/i.exec(path || '');
  return m ? m[1].toLowerCase() : null;
}

/** Posts in two columns that end at about the same height, the newest on top: a photo counts by its usual shape, words by how many. */
export function inColumns(posts) {
  const sides = [[], []], tall = [0, 0];
  for (const p of posts) {
    const n = p.body.length;
    const i = tall[1] < tall[0] ? 1 : 0;
    sides[i].push(p); tall[i] += p.image_url ? 1.15 : n <= 40 ? 0.7 : 0.6 + Math.min(n, 220) / 260;
  }
  return sides.filter((s) => s.length);
}

const words = (s) => String(s).replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);
const short = (s, n) => { const w = [...s.replace(/\s+/g, ' ').trim()]; return w.length > n ? `${w.slice(0, n - 1).join('')}…` : w.join(''); };

/** The site's own page with this person in it. [page]: what public_page answered, null when there is none. */
export function fillPage(html, name, page, { site, photos, supabase }) {
  const p = page?.profile;
  const fast = makePhotoHost(photos, `${supabase}/storage/v1/object/public/`).fast;
  const title = p ? `${p.display_name} (@${p.username}) on Porch` : 'Porch';
  const about = p ? short(p.bio || '', 160) || `See ${p.display_name}'s page and join them on Porch.` : 'Your friends, your stories, your chats. Free on the web and for Android.';
  const picture = p?.avatar_url ? fast(p.avatar_url) : `${site}/get/share.png`;
  const head = [
    `<title>${words(title)}</title>`,
    '<meta name="robots" content="noindex" />',
    `<meta name="description" content="${words(about)}" />`,
    `<meta property="og:type" content="${p ? 'profile' : 'website'}" />`,
    '<meta property="og:site_name" content="Porch" />',
    `<meta property="og:title" content="${words(title)}" />`,
    `<meta property="og:description" content="${words(about)}" />`,
    `<meta property="og:url" content="${site}/@${name}" />`,
    `<meta property="og:image" content="${words(picture)}" />`,
    `<meta name="twitter:card" content="${p?.avatar_url ? 'summary' : 'summary_large_image'}" />`,
    // "<" is written as \u003c, so nothing a person wrote can end the script
    `<script type="application/json" id="porch-page">${JSON.stringify({ name, page: page || null }).replace(/</g, '\\u003c')}</script>`,
  ].join('\n    ');
  return html.replace(/<title>[\s\S]*?<\/title>/, '').replace(/<meta (name="(description|twitter:card)"|property="og:)[^>]*>\s*/g, '')
    .replace('</head>', () => `  ${head}\n  </head>`);
}
