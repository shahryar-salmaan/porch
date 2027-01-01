// Porch's file helper, a Cloudflare Worker. Guide: cloudflare/README.md.
//
// Photos and voice messages are kept in the R2 bucket PHOTOS. Who may add, open or delete a file is decided by the
// database (update 134): this asks it with the person's own sign-in, so there is no key or password in here.
//
//   GET  /photos/<profile>/<file>          a public picture (also /bot-avatars/...)
//   POST /file/<bucket>/<name>             save a file
//   POST /sign    {"name"}                 a link to a chat's file that works for ten minutes
//   GET  /object/sign/chat-media/<name>?.. that link
//   POST /copy    {"from","to","type"}     a chat's file into another chat
//   POST /remove  {"bucket","names"}       delete your files
//   POST /forget  ["photos/..."]           "these were deleted at Supabase, look again". Anyone may ask, and nothing
//                                          is taken on trust: a copy goes only when the original really is gone.
//   GET  /videos/<profile>/<file>.mp4      a post's video
//   POST /clean   {"names"}                "these videos ended". The database is asked which really did.
//   POST /call    {"call"}                 a voice call's way through Cloudflare (update 140), for the two people in it.
//                                          Needs the variable TURN_ID and the secret TURN_TOKEN (README.md).
//   every hour                             40 copies are compared with their originals, in turn; ended videos go
//
// Videos (update 139) are kept only here, never at Supabase: a post's under videos/, a chat's under chat-videos/.
// The hourly round for them needs the variable PUBLIC_KEY, the same public key that is in the website.
//
// ID pictures never come here.
const SUPABASE = 'https://lxwgiakafnutzsfbuyay.supabase.co';
// While older versions of the app are in use, new files are saved at Supabase too. false: only here. Turn it off only
// when every file is here (README.md): from then on nothing is compared with Supabase or deleted because of it.
const ALSO_AT_SUPABASE = true;

const ORIGIN = `${SUPABASE}/storage/v1/object/public/`;
const PATH = /^(photos|bot-avatars)\/[\w-]{1,64}(\/[\w.-]{1,120}){1,3}$/;
const VIDEO = /^[\da-f-]{36}\/[\w-]{1,120}\.mp4$/;
const CHAT = /^[\da-f-]{36}\/[\da-f-]{36}\/[\w.-]{1,120}$/;
const TYPES = new Set(['image/jpeg', 'image/png', 'image/gif', 'image/webp']);
const BIGGEST = 10 * 1024 * 1024;
const BOT_PHOTO = 2 * 1024 * 1024;
const BOT_VOICE = 1024 * 1024;
const AT_ONCE = 40;   // the free plan lets one run ask other servers 50 things
const LINK_MS = 600000;
const CALL_SECONDS = 6 * 3600;   // the longest call
const CORS = {
  'access-control-allow-origin': '*', 'access-control-allow-headers': 'authorization, apikey, content-type, range',
  'access-control-allow-methods': 'GET, HEAD, POST, OPTIONS', 'access-control-expose-headers': 'content-range, accept-ranges',
  'access-control-max-age': '86400', 'x-content-type-options': 'nosniff',
};

const clean = (path) => typeof path === 'string' && !path.includes('..');
const good = (path) => clean(path) && PATH.test(path);
const chatFile = (name) => clean(name) && CHAT.test(name);
const isVideo = (bucket, name) => bucket === 'videos' || (bucket === 'chat-media' && name.endsWith('.mp4'));
// where a file is kept: chats' videos apart from their photos, so they can be looked through and left out of the backup
const placeOf = (bucket, name) => `${bucket === 'chat-media' && isVideo(bucket, name) ? 'chat-videos' : bucket}/${name}`;
// the number at the end skips Supabase's own saved copies, which can outlive a deleted photo
const original = (path, method) => fetch(`${ORIGIN}${path}?check=${Date.now()}`, { method });
const no = (status, extra) => new Response(null, { status, headers: { ...CORS, 'cache-control': 'no-store', ...extra } });
const say = (status, body) => new Response(JSON.stringify(body), { status, headers: { ...CORS, 'cache-control': 'no-store', 'content-type': 'application/json' } });
const typeOf = (h) => (h.get('content-type') || '').split(';')[0].trim().toLowerCase();
const read = async (request) => { try { return JSON.parse((await request.text()).slice(0, 200000)) || {}; } catch { return {}; } };

function picture(body, type, etag, method) {
  return new Response(method === 'HEAD' ? null : body, {
    headers: { ...CORS, 'content-type': type, etag, 'cache-control': 'public, max-age=2592000, immutable' },
  });
}

/** Something at Supabase, asked as the person who is asking us. */
const asThem = (request, path, init = {}) => fetch(`${SUPABASE}${path}`, {
  ...init, headers: { authorization: request.headers.get('authorization') || '', apikey: request.headers.get('apikey') || '', ...init.headers },
});
class Refused extends Error { constructor(status, why) { super(why); this.status = status; } }
async function ask(request, name, args) {
  let r;
  try { r = await asThem(request, `/rest/v1/rpc/${name}`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(args) }); } catch { throw new Refused(502, 'busy'); }
  if (r.ok) return r.json();
  throw new Refused(r.status === 401 || r.status === 403 ? 401 : 502, r.status === 401 || r.status === 403 ? 'sign_in' : 'busy');
}

// "home: here": there is no original at Supabase, so this one is never compared with it or deleted because of it.
const keep = (env, key, bytes, type, here) => env.PHOTOS.put(key, bytes, { httpMetadata: { contentType: type }, ...(here && { customMetadata: { home: 'here' } }) });

/** Saves a new file. Returns the answer. */
async function save(request, env, bucket, name, bytes, type) {
  const key = placeOf(bucket, name); const video = isVideo(bucket, name);
  const may = await ask(request, 'file_add', { p_bucket: bucket, p_name: name, p_bytes: bytes.byteLength, p_type: type });
  if (may !== 'ok') return say({ big: 413, type: 415, limit: 429, full: 507, video_limit: 429, video_room: 507 }[may] || 403, { error: may });
  if (await env.PHOTOS.head(key)) return say(409, { error: 'exists' });
  let here = true;
  if (ALSO_AT_SUPABASE && !video) {
    const there = await asThem(request, `/storage/v1/object/${key}`, { method: 'POST', body: bytes, headers: { 'content-type': type, 'cache-control': 'max-age=3600', 'x-upsert': 'false' } }).catch(() => null);
    if (there?.ok) here = false;
    else if (there && there.status < 500 && /exist|duplicate/i.test(await there.text().catch(() => ''))) return say(409, { error: 'exists' });
    // anything else (busy, over its limit): it is safe here
  }
  await keep(env, key, bytes, type, here);
  return say(200, { name });
}

/** Makes sure a chat's file is here (files from before come over the first time somebody opens them). */
async function bring(request, env, name) {
  const key = placeOf('chat-media', name);
  if (await env.PHOTOS.head(key)) return true;
  if (isVideo('chat-media', name)) return false;
  const r = await asThem(request, `/storage/v1/object/authenticated/${key}`).catch(() => null);
  if (!r?.ok) { if (!r || r.status >= 500 || r.status === 429 || r.status === 402) throw new Refused(502, 'busy'); return false; }
  const bytes = await r.arrayBuffer();
  if (bytes.byteLength > BIGGEST) return false;
  await keep(env, key, bytes, typeOf(r.headers));
  return true;
}

// The links are signed with a random key made here the first time and kept in the bucket, where no address reaches it.
let linkKey = null;
async function signer(env) {
  if (linkKey) return linkKey;
  const place = 'secret/links';
  let saved = await env.PHOTOS.get(place);
  if (!saved) {
    await env.PHOTOS.put(place, crypto.getRandomValues(new Uint8Array(32)), { onlyIf: new Headers({ 'if-none-match': '*' }) });
    saved = await env.PHOTOS.get(place);
  }
  linkKey = await crypto.subtle.importKey('raw', await saved.arrayBuffer(), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign', 'verify']);
  return linkKey;
}
const words = (name, until) => new TextEncoder().encode(`${until}\n${name}`);
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');

async function linkTo(env, url, file) {
  const until = Date.now() + LINK_MS;
  return `${url.origin}/object/sign/chat-media/${file}?until=${until}&sig=${hex(await crypto.subtle.sign('HMAC', await signer(env), words(file, until)))}`;
}

/** What a bot asks for: it has a secret key of its own instead of a sign-in, and the database knows it (migration 152). */
async function forBot(request, env, url, what) {
  const key = request.headers.get('x-porch-bot') || '';
  if (!/^porchbot_\w{10,100}$/.test(key)) return say(401, { error: 'invalid bot key' });
  if (what === 'photo') {   // the photo itself is what is sent; ?chat=… for a chat, without it for a post
    if (Number(request.headers.get('content-length')) > BOT_PHOTO) return say(413, { error: 'a photo can be 2 MB at most' });
    const bytes = await request.arrayBuffer(); const type = typeOf(request.headers); const chat = url.searchParams.get('chat');
    if (type.startsWith('audio/')) return say(403, { error: 'only jpg, png, webp and gif' });
    const name = await askBot(request, 'bot_file_add', { p_key: key, p_chat: chat || null, p_bytes: bytes.byteLength, p_type: type });
    if (typeof name !== 'string' || name.startsWith('no: ')) return say(403, { error: String(name).slice(4) });
    const place = `${chat ? 'chat-media' : 'photos'}/${name}`;
    await keep(env, place, bytes, type, true);
    return say(200, { photo: chat ? place : `${SUPABASE}/storage/v1/object/public/${place}` });
  }
  if (what === 'voice') {   // a voice message for a chat: ?chat=…
    if (Number(request.headers.get('content-length')) > BOT_VOICE) return say(413, { error: 'a voice message can be 1 MB at most' });
    const bytes = await request.arrayBuffer(); const type = typeOf(request.headers);
    const chat = url.searchParams.get('chat');
    if (!chat || !type.startsWith('audio/')) return say(403, { error: 'a voice message needs ?chat=… and its Content-Type' });
    const name = await askBot(request, 'bot_file_add', { p_key: key, p_chat: chat, p_bytes: bytes.byteLength, p_type: type });
    if (typeof name !== 'string' || name.startsWith('no: ')) return say(403, { error: String(name).slice(4) });
    await keep(env, `chat-media/${name}`, bytes, type, true);
    return say(200, { voice: `chat-media/${name}` });
  }
  if (what === 'open') {
    const file = String((await read(request)).photo || '').replace(/^chat-media\//, '');
    if (!chatFile(file) || await askBot(request, 'bot_file_open', { p_key: key, p_name: file }) !== true || !await env.PHOTOS.head(placeOf('chat-media', file))) return say(404, { error: 'photo not found' });
    return say(200, { url: await linkTo(env, url, file) });
  }
  return no(404);
}
async function askBot(request, name, args) {
  const r = await asThem(request, `/rest/v1/rpc/${name}`, { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(args) }).catch(() => null);
  const answer = await r?.json().catch(() => null);
  if (r?.ok) return answer;
  // what the database says is written for the person who makes the bot
  throw r?.status === 400 ? new Refused(400, String(answer?.message || 'no').slice(0, 200)) : new Refused(502, 'busy');
}

/** A chat's file by its link. Voice messages are played while they load, so parts can be asked for. */
async function byLink(request, env, url, name) {
  const until = url.searchParams.get('until') || ''; const sig = url.searchParams.get('sig') || '';
  if (!chatFile(name) || !/^\d{13}$/.test(until) || !/^[\da-f]{64}$/.test(sig) || Number(until) < Date.now()) return no(403);
  const bytes = new Uint8Array(sig.match(/../g).map((x) => parseInt(x, 16)));
  if (!await crypto.subtle.verify('HMAC', await signer(env), bytes, words(name, until))) return no(403);
  return playable(request, env, placeOf('chat-media', name), 'private, no-store');
}

/** A file that is played while it loads: the player asks for parts. */
async function playable(request, env, key, cache) {
  const about = await env.PHOTOS.head(key);
  if (!about) return no(404);
  const headers = { ...CORS, 'content-type': about.httpMetadata?.contentType || 'application/octet-stream', 'cache-control': cache, 'accept-ranges': 'bytes', 'content-length': String(about.size) };
  if (request.method === 'HEAD') return new Response(null, { headers });
  const part = /^bytes=(\d*)-(\d*)$/.exec(request.headers.get('range') || '');
  if (part && (part[1] || part[2])) {
    const last = about.size - 1;
    const from = part[1] ? Number(part[1]) : Math.max(0, about.size - Number(part[2]));
    const to = part[1] && part[2] ? Math.min(Number(part[2]), last) : last;
    if (from > to) return no(416, { 'content-range': `bytes */${about.size}` });
    const file = await env.PHOTOS.get(key, { range: { offset: from, length: to - from + 1 } });
    return file ? new Response(file.body, { status: 206, headers: { ...headers, 'content-length': String(to - from + 1), 'content-range': `bytes ${from}-${to}/${about.size}` } }) : no(404);
  }
  const file = await env.PHOTOS.get(key);
  return file ? new Response(file.body, { headers }) : no(404);
}

/** Deletes those of these videos that the database says ended. [headers]: who is asking. */
async function dropEnded(env, keys, headers) {
  if (!keys.length) return 0;
  const r = await fetch(`${SUPABASE}/rest/v1/rpc/videos_gone`, { method: 'POST', headers: { 'content-type': 'application/json', ...headers }, body: JSON.stringify({ p_names: keys.map((k) => k.slice(k.indexOf('/') + 1)) }) });
  if (!r.ok) return 0;
  const ended = new Set(await r.json());
  const files = keys.filter((k) => ended.has(k.slice(k.indexOf('/') + 1)));
  if (files.length) await env.PHOTOS.delete(files);
  return files.length;
}

/** The hourly round: up to 1000 of each kind, going on where the last one stopped. */
async function sweepVideos(env) {
  if (!env.PUBLIC_KEY) return;
  for (const place of ['videos', 'chat-videos']) {
    const mark = await env.PHOTOS.get(`sweep/${place}`);
    const cursor = mark ? await mark.text() : '';
    const page = await env.PHOTOS.list({ prefix: `${place}/`, limit: 1000, ...(cursor && { cursor }) });
    await dropEnded(env, page.objects.map((o) => o.key), { apikey: env.PUBLIC_KEY }).catch(() => 0);
    const next = page.truncated ? page.cursor : '';
    if (next !== cursor) await env.PHOTOS.put(`sweep/${place}`, next);
  }
}

// Deletes the copies whose original is gone. When Supabase is slow or down, nothing is deleted.
async function dropGone(env, paths) {
  if (!ALSO_AT_SUPABASE) return 0;
  const gone = (await Promise.all(paths.map(async (path) => {
    try { return [400, 404].includes((await original(path, 'HEAD')).status) ? path : null; } catch { return null; }
  }))).filter(Boolean);
  const copies = [];
  for (const path of gone) if ((await env.PHOTOS.head(path))?.customMetadata?.home !== 'here') copies.push(path);
  if (copies.length) await env.PHOTOS.delete(copies);
  return copies.length;
}

async function post(request, env, url, path) {
  if (path === 'forget') {
    const asked = await read(request);
    if (!Array.isArray(asked)) return no(400);
    await dropGone(env, [...new Set(asked)].filter(good).slice(0, AT_ONCE));
    return no(204);
  }
  if (path.startsWith('bot/')) return forBot(request, env, url, path.slice(4));
  if (!/^bearer .{20,}/i.test(request.headers.get('authorization') || '')) return say(401, { error: 'sign_in' });

  const [, bucket, name] = /^file\/(photos|bot-avatars|chat-media|videos)\/(.+)$/.exec(path) || [];
  if (bucket) {
    if (bucket === 'chat-media' ? !chatFile(name) : bucket === 'videos' ? !VIDEO.test(name) : !good(`${bucket}/${name}`)) return say(403, { error: 'no' });
    if (Number(request.headers.get('content-length')) > BIGGEST) return say(413, { error: 'big' });
    const bytes = await request.arrayBuffer();
    if (bytes.byteLength > BIGGEST) return say(413, { error: 'big' });
    return save(request, env, bucket, name, bytes, typeOf(request.headers));
  }
  if (path === 'sign') {
    const { name: file } = await read(request);
    if (!chatFile(file) || !(await ask(request, 'file_open', { p_names: [file] })).includes(file) || !await bring(request, env, file)) return say(404, { error: 'gone' });
    return say(200, { url: await linkTo(env, url, file) });
  }
  if (path === 'copy') {
    const { from, to } = await read(request);
    if (!chatFile(from) || !chatFile(to)) return say(403, { error: 'no' });
    if (!(await ask(request, 'file_open', { p_names: [from] })).includes(from) || !await bring(request, env, from)) return say(404, { error: 'gone' });
    const file = await env.PHOTOS.get(placeOf('chat-media', from));
    return save(request, env, 'chat-media', to, await file.arrayBuffer(), file.httpMetadata?.contentType || '');
  }
  if (path === 'call') {
    const { call } = await read(request);
    if (!env.TURN_ID || !env.TURN_TOKEN) return say(503, { error: 'off' });
    if (!/^[\da-f-]{36}$/.test(call) || await ask(request, 'call_open', { p_call: call }) !== true) return say(403, { error: 'no' });
    const r = await fetch(`https://rtc.live.cloudflare.com/v1/turn/keys/${env.TURN_ID}/credentials/generate-ice-servers`, {
      method: 'POST', headers: { authorization: `Bearer ${env.TURN_TOKEN}`, 'content-type': 'application/json' }, body: JSON.stringify({ ttl: CALL_SECONDS }),
    }).catch(() => null);
    const way = r?.ok ? await r.json().catch(() => null) : null;
    return way?.iceServers ? say(200, { iceServers: way.iceServers }) : say(502, { error: 'busy' });
  }
  if (path === 'clean') {
    const { names } = await read(request);
    if (!Array.isArray(names)) return say(400, { error: 'no' });
    const keys = names.slice(0, 1000).flatMap((n) => (typeof n !== 'string' ? [] : VIDEO.test(n) ? [`videos/${n}`] : chatFile(n) && n.endsWith('.mp4') ? [`chat-videos/${n}`] : []));
    return say(200, { gone: await dropEnded(env, keys, { authorization: request.headers.get('authorization'), apikey: request.headers.get('apikey') || '' }) });
  }
  if (path === 'remove') {
    const { bucket: from, names } = await read(request);
    if (!['photos', 'bot-avatars'].includes(from) || !Array.isArray(names)) return say(403, { error: 'no' });
    const mine = await ask(request, 'file_remove', { p_bucket: from, p_names: names.filter((n) => good(`${from}/${n}`)).slice(0, 1000) });
    if (!mine.length) return say(200, { names: [] });
    // the originals first: while one is still there, the photo would only come back
    const there = await asThem(request, `/storage/v1/object/${from}`, { method: 'DELETE', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ prefixes: mine }) }).catch(() => null);
    await env.PHOTOS.delete(mine.map((n) => `${from}/${n}`));
    return there?.ok || !ALSO_AT_SUPABASE ? say(200, { names: mine }) : say(502, { error: 'busy' });
  }
  return no(404);
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const path = url.pathname.slice(1);
    const { method } = request;
    if (method === 'OPTIONS') return no(204);
    if (method === 'POST') {
      try { return await post(request, env, url, path); } catch (e) {
        if (e instanceof Refused) return say(e.status, { error: e.message });
        return say(502, { error: 'busy' });
      }
    }
    if (method !== 'GET' && method !== 'HEAD') return no(404);
    if (path.startsWith('object/sign/chat-media/')) return byLink(request, env, url, path.slice(23));
    if (path.startsWith('videos/')) return VIDEO.test(path.slice(7)) ? playable(request, env, path, 'public, max-age=86400') : no(404);
    // roughly where this connection is, for the app that asks; nothing is kept here
    if (path === 'where') return say(200, { country: request.cf?.country || null, region: request.cf?.region || null, city: request.cf?.city || null });
    if (!good(path)) return no(404);

    const kept = await env.PHOTOS.get(path);
    if (kept) {
      if (request.headers.get('if-none-match') === kept.httpEtag) return no(304, { etag: kept.httpEtag, 'cache-control': 'public, max-age=2592000, immutable' });
      return picture(kept.body, kept.httpMetadata?.contentType || 'image/jpeg', kept.httpEtag, method);
    }

    const answer = await original(path, 'GET');
    const type = typeOf(answer.headers);
    if (!answer.ok || !TYPES.has(type)) return no(answer.status >= 500 || answer.status === 429 || answer.status === 402 ? 502 : 404);
    if (Number(answer.headers.get('content-length')) > BIGGEST) return no(404);
    const bytes = await answer.arrayBuffer();
    if (bytes.byteLength > BIGGEST) return no(404);
    ctx.waitUntil(keep(env, path, bytes, type));
    return picture(bytes, type, `"${bytes.byteLength}-new"`, method);
  },

  async scheduled(event, env) {
    await sweepVideos(env).catch(() => {});   // never in the way of the photos' round
    if (!ALSO_AT_SUPABASE) return;
    const place = await env.PHOTOS.get('sweep/next');
    const cursor = place ? await place.text() : '';
    // public photos in turn; once a day the few bot pictures
    if (new Date(event.scheduledTime || 0).getUTCHours() === 3) return void await dropGone(env, (await env.PHOTOS.list({ prefix: 'bot-avatars/', limit: AT_ONCE })).objects.map((o) => o.key).filter(good));
    const page = await env.PHOTOS.list({ prefix: 'photos/', limit: AT_ONCE, ...(cursor && { cursor }) });
    await dropGone(env, page.objects.map((o) => o.key).filter(good));
    await env.PHOTOS.put('sweep/next', page.truncated ? page.cursor : '');
  },
};
