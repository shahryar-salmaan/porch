// porch.bd/@name, porch.bd/g/group and porch.bd/j/secret (a group chat's link) (vercel.json sends them here): Porch's own page with that person's or group's public page inside, so that it is there at
// once and other apps can show a card under the link. Kept a minute at Vercel: many visitors are one question to the database.
import { atName, fillGroup, fillPage, groupAt, chatLinkAt } from '../src/lib/publicPage.js';
import { APP } from '../src/config.js';

const SITE = 'https://porch.bd';

export default async function handler(req, res) {
  const group = groupAt(`/g/${[].concat(req.query.g || '')[0] || ''}`);
  const chat = chatLinkAt(`/j/${[].concat(req.query.j || '')[0] || ''}`);
  const name = group || chat || atName(`/@${[].concat(req.query.u || '')[0] || ''}`);
  const url = (process.env.VITE_SUPABASE_URL || '').replace(/\/+$/, '');
  const key = process.env.VITE_SUPABASE_ANON_KEY || '';
  // the page of this very version, never of an address the visitor sent
  const shell = fetch(`https://${process.env.VERCEL_PROJECT_PRODUCTION_URL || 'porch.bd'}/index.html`, { signal: AbortSignal.timeout(6000) });
  const asked = name && fetch(`${url}/rest/v1/rpc/${chat ? 'public_chat_link' : group ? 'public_group' : 'public_page'}`, {
    method: 'POST', signal: AbortSignal.timeout(5000), body: JSON.stringify(chat ? { p_code: chat } : group ? { p_slug: group } : { p_username: name }),
    headers: { apikey: key, 'content-type': 'application/json' },
  }).then((r) => (r.ok ? r.json() : undefined)).catch(() => undefined);
  try {
    const [html, page] = [await shell.then((r) => { if (!r.ok) throw new Error(`shell ${r.status}`); return r.text(); }), await asked];
    res.setHeader('Content-Type', 'text/html; charset=utf-8');
    res.setHeader('X-Robots-Tag', 'noindex');
    // no answer from the database: the site itself asks again, and nothing is kept
    res.setHeader('Cache-Control', page === undefined && name ? 'no-store' : 'public, max-age=0, s-maxage=60');
    if (page === undefined && name) return res.status(200).send(html);
    return res.status(page ? 200 : 404).send((group || chat ? fillGroup : fillPage)(html, name || '', page, { site: SITE, photos: APP.photosUrl, supabase: url, chat: !!chat }));
  } catch {
    res.setHeader('Cache-Control', 'no-store');
    return res.redirect(302, chat ? `/#/j/${chat}` : group ? `/#/g/${group}` : name ? `/#/u/${name}` : '/');
  }
}
