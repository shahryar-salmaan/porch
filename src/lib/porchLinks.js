import { atName, chatLinkAt, groupAt } from './publicPage.js';
import { APP } from '../config.js';

// Links to Porch itself, sent in a chat. The app does the same: `sharedProfileName` in SendPost.kt.
const HOSTS = ['porch-alpha.vercel.app', 'porch.bd', 'www.porch.bd'];
const here = () => (typeof window === 'undefined' ? '' : window.location.host);

/** "#/u/nadia" of a link to Porch, else null. */
export function porchPlace(url) {
  try {
    const u = new URL(url);
    if (!HOSTS.includes(u.host) && u.host !== here()) return null;
    const name = atName(u.pathname); // their public page, porch.bd/@nadia
    const group = groupAt(u.pathname); // a group, porch.bd/g/old-dhaka-walks
    if (group && !u.hash) return `#/g/${group}`;
    const secret = chatLinkAt(u.pathname);
    if (secret && !u.hash) return `#/j/${secret}`;
    return name && !u.hash ? `#/u/${name}` : u.hash.startsWith('#/') ? u.hash : null;
  } catch { return null; }
}

const nameIn = (place) => {
  const m = /^#\/u\/([^/?#]+)\/?$/.exec(place || '');
  try { return m ? decodeURIComponent(m[1]).toLowerCase() : null; } catch { return null; }
};

/** The username when a whole message is just a link to a Porch profile, else null. */
export const sharedProfileName = (body) => (/^https?:\/\/\S+$/.test((body || '').trim()) ? nameIn(porchPlace(body.trim())) : null);

/** A link to Porch in a few words: "@nadia", "Porch post"... Null for other sites. */
export function porchLabel(url) {
  const place = porchPlace(url);
  const name = nameIn(place);
  return name ? `@${name}` : place ? `${APP.name} ${{ p: 'post', g: 'group', j: 'group chat' }[place.split('/')[1]] || 'link'}` : null;
}
