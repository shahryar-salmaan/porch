// Porch's photo helper, a Cloudflare Worker. Guide: cloudflare/README.md.
//
// Photos are still uploaded to Supabase, so its rules about who may upload and delete stay in charge. The first
// time a photo is asked for, this copies it into the R2 bucket PHOTOS and hands it out from there afterwards.
// Only pictures that already have a public address are here: never chat photos, voice messages or IDs.
//
//   GET  /photos/<profile>/<file>   the picture (also /bot-avatars/...)
//   POST /forget  ["photos/..."]    "these were deleted, look again". Anyone may ask, and nothing is taken on
//                                   trust: a copy goes only when the original really is gone.
//   every hour                      40 copies are compared with their originals, in turn
const ORIGIN = 'https://lxwgiakafnutzsfbuyay.supabase.co/storage/v1/object/public/';
const PATH = /^(photos|bot-avatars)\/[\w-]{1,64}(\/[\w.-]{1,120}){1,3}$/;
const TYPES = new Set(['image/jpeg', 'image/png', 'image/gif', 'image/webp']);
const BIGGEST = 10 * 1024 * 1024;
const AT_ONCE = 40;   // the free plan lets one run ask other servers 50 things
const CORS = { 'access-control-allow-origin': '*', 'access-control-allow-headers': 'content-type', 'x-content-type-options': 'nosniff' };

const good = (path) => typeof path === 'string' && PATH.test(path) && !path.includes('..');
// the number at the end skips Supabase's own saved copies, which can outlive a deleted photo
const original = (path, method) => fetch(`${ORIGIN}${path}?check=${Date.now()}`, { method });
const no = (status, extra) => new Response(null, { status, headers: { ...CORS, 'cache-control': 'no-store', ...extra } });

function picture(body, type, etag, method) {
  return new Response(method === 'HEAD' ? null : body, {
    headers: { ...CORS, 'content-type': type, etag, 'cache-control': 'public, max-age=2592000, immutable' },
  });
}

// Deletes the copies whose original is gone. When Supabase is slow or down, nothing is deleted.
async function dropGone(env, paths) {
  const gone = (await Promise.all(paths.map(async (path) => {
    try { return [400, 404].includes((await original(path, 'HEAD')).status) ? path : null; } catch { return null; }
  }))).filter(Boolean);
  if (gone.length) await env.PHOTOS.delete(gone);
  return gone.length;
}

export default {
  async fetch(request, env, ctx) {
    const path = new URL(request.url).pathname.slice(1);
    const { method } = request;
    if (method === 'OPTIONS') return no(204);

    if (method === 'POST' && path === 'forget') {
      let asked;
      try { asked = JSON.parse((await request.text()).slice(0, 20000)); } catch { return no(400); }
      if (!Array.isArray(asked)) return no(400);
      await dropGone(env, [...new Set(asked)].filter(good).slice(0, AT_ONCE));
      return no(204);
    }
    if ((method !== 'GET' && method !== 'HEAD') || !good(path)) return no(404);

    const kept = await env.PHOTOS.get(path);
    if (kept) {
      if (request.headers.get('if-none-match') === kept.httpEtag) return no(304, { etag: kept.httpEtag, 'cache-control': 'public, max-age=2592000, immutable' });
      return picture(kept.body, kept.httpMetadata?.contentType || 'image/jpeg', kept.httpEtag, method);
    }

    const answer = await original(path, 'GET');
    const type = (answer.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
    if (!answer.ok || !TYPES.has(type)) return no(answer.status >= 500 || answer.status === 429 ? 502 : 404);
    if (Number(answer.headers.get('content-length')) > BIGGEST) return no(404);
    const bytes = await answer.arrayBuffer();
    if (bytes.byteLength > BIGGEST) return no(404);
    ctx.waitUntil(env.PHOTOS.put(path, bytes, { httpMetadata: { contentType: type } }));
    return picture(bytes, type, `"${bytes.byteLength}-new"`, method);
  },

  async scheduled(event, env) {
    const place = await env.PHOTOS.get('sweep/next');
    const cursor = place ? await place.text() : '';
    const page = await env.PHOTOS.list({ limit: AT_ONCE, ...(cursor && { cursor }) });
    await dropGone(env, page.objects.map((o) => o.key).filter(good));
    await env.PHOTOS.put('sweep/next', page.truncated ? page.cursor : '');
  },
};
