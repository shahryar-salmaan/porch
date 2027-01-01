// The public page of a profile, porch.bd/@name (database update 173). api/page.js (at Vercel) puts the person's name and
// picture in the page's head, for the card other apps show under the link, and their page's contents in the page itself.
import { makePhotoHost } from './photoHost.js';

/** "nadia" from the path "/@Nadia", else null. */
export function atName(path) {
  const m = /^\/@([a-z0-9][a-z0-9._-]{1,18}[a-z0-9])\/?$/i.exec(path || '');
  return m ? m[1].toLowerCase() : null;
}

/** "old-dhaka-walks" from the path "/g/old-dhaka-walks" (database update 195), else null. */
export function groupAt(path) {
  const m = /^\/g\/([a-z0-9-]{3,40})\/?$/i.exec(path || '');
  return m ? m[1].toLowerCase() : null;
}
/** The secret of a group chat's link, porch.bd/j/<secret>, else null. */
export function chatLinkAt(path) {
  const m = /^\/j\/([a-f0-9]{20})\/?$/i.exec(path || '');
  return m ? m[1].toLowerCase() : null;
}
export const chatLink = (code) => `https://porch.bd/j/${code}`;
export const groupLink = (slug) => `https://porch.bd/g/${slug}`;

/** Where "#/join/<this>" and "#/signin/<this>" lead once somebody is in: a person, a group as "g:<its name>" or a group chat as "j:<its secret>". */
export const afterJoining = (to) => (/^(g:[a-z0-9-]{3,40}|j:[a-f0-9]{20})$/.test(to) ? `#/${to.replace(':', '/')}` : `#/u/${encodeURIComponent(to)}`);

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
  return putHead(html, { title, about, picture, type: p ? 'profile' : 'website', big: !p?.avatar_url, url: `${site}/@${name}`, data: { name, page: page || null } });
}

/** The same for a group, porch.bd/g/name, or a group chat ([chat]), porch.bd/j/secret. [group]: what the database answered, null when there is none. */
export function fillGroup(html, slug, group, { site, photos, supabase, chat = false }) {
  const cover = group?.cover_url || group?.avatar_url;
  const fast = makePhotoHost(photos, `${supabase}/storage/v1/object/public/`).fast;
  const title = group ? `${group.name} · ${chat ? 'group chat' : 'group'} on Porch` : 'Porch';
  const about = group ? short(group.description || '', 160) || `Join ${group.name} on Porch.` : 'Your friends, your stories, your chats. Free on the web and for Android.';
  return putHead(html, { title, about, picture: cover ? fast(cover) : `${site}/get/share.png`, type: 'website', big: !chat || !cover, url: `${site}/${chat ? 'j' : 'g'}/${slug}`, data: { slug, group: group || null } });
}

function putHead(html, { title, about, picture, type, big, url, data }) {
  const head = [
    `<title>${words(title)}</title>`,
    '<meta name="robots" content="noindex" />',
    `<meta name="description" content="${words(about)}" />`,
    `<meta property="og:type" content="${type}" />`,
    '<meta property="og:site_name" content="Porch" />',
    `<meta property="og:title" content="${words(title)}" />`,
    `<meta property="og:description" content="${words(about)}" />`,
    `<meta property="og:url" content="${url}" />`,
    `<meta property="og:image" content="${words(picture)}" />`,
    `<meta name="twitter:card" content="${big ? 'summary_large_image' : 'summary'}" />`,
    // "<" is written as \u003c, so nothing a person wrote can end the script
    `<script type="application/json" id="porch-page">${JSON.stringify(data).replace(/</g, '\\u003c')}</script>`,
  ].join('\n    ');
  return html.replace(/<title>[\s\S]*?<\/title>/, '').replace(/<meta (name="(description|twitter:card)"|property="og:)[^>]*>\s*/g, '')
    .replace('</head>', () => `  ${head}\n  </head>`);
}
