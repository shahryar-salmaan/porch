import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../cloudflare/photos.js';
import { makeFileHost } from '../src/lib/fileHost.js';

const ME = '11111111-1111-4111-8111-111111111111'; const CHAT = '22222222-2222-4222-8222-222222222222'; const CHAT2 = '33333333-3333-4333-8333-333333333333';
const PIC = `${ME}/1-a.jpg`; const NOTE = `${ME}/${CHAT}/1-a.m4a`;
const HOST = 'https://h.example';

// A made-up bucket, and a made-up Supabase that remembers what it was asked.
function setup({ may = 'ok', opens = [NOTE], db = 200, there = {}, supabase = 200 } = {}) {
  const kept = new Map(); const asked = []; const s = { kept, asked, may, opens, db, there, supabase };
  const file = (k, range) => {
    const o = kept.get(k); if (!o) return null;
    const bytes = range ? o.bytes.slice(range.offset, range.offset + range.length) : o.bytes;
    return { body: bytes, size: o.bytes.length, httpEtag: '"e"', httpMetadata: { contentType: o.type }, customMetadata: o.custom, text: async () => new TextDecoder().decode(bytes), arrayBuffer: async () => bytes.slice().buffer };
  };
  const env = { PHOTOS: {
    get: async (k, o) => file(k, o?.range), head: async (k) => file(k),
    put: async (k, b, o) => { if (o?.onlyIf && kept.has(k)) return null; kept.set(k, { bytes: typeof b === 'string' ? new TextEncoder().encode(b) : new Uint8Array(b), type: o?.httpMetadata?.contentType, custom: o?.customMetadata }); },
    delete: async (ks) => { for (const k of ks) kept.delete(k); },
    list: async ({ prefix = '' }) => ({ objects: [...kept.keys()].filter((k) => k.startsWith(prefix)).map((key) => ({ key })), truncated: false }),
  } };
  globalThis.fetch = async (url, init = {}) => {
    const path = new URL(url).pathname; asked.push(`${init.method || 'GET'} ${path}`);
    if (path.startsWith('/rest/')) {
      if (s.db !== 200) return new Response('{}', { status: s.db });
      const a = JSON.parse(init.body);
      if (path.includes('/bot_file')) return s.bot ? Response.json(s.bot(path, a)) : Response.json({ message: 'invalid bot key' }, { status: 400 });
      return Response.json(path.endsWith('file_add') ? s.may : path.endsWith('file_open') ? a.p_names.filter((n) => s.opens.includes(n)) : a.p_names.filter((n) => n.startsWith(ME)));
    }
    if (init.method === 'POST' || init.method === 'DELETE') return new Response(s.supabase === 400 ? '{"message":"The resource already exists"}' : '{}', { status: s.supabase });
    const o = there[path.replace(/^\/storage\/v1\/object\/(public|authenticated)\//, '')];
    return o ? new Response(init.method === 'HEAD' ? null : o.body, { headers: { 'content-type': o.type } }) : new Response('', { status: 400 });
  };
  s.env = env;
  s.call = (method, path, body, headers = { authorization: `Bearer ${'t'.repeat(30)}`, 'content-type': 'image/jpeg' }) =>
    worker.fetch(new Request(path.startsWith('http') ? path : `${HOST}/${path}`, { method, body, headers }), env, { waitUntil() {} });
  s.json = async (path, body) => { const r = await s.call('POST', path, JSON.stringify(body)); return [r.status, await r.json()]; };
  return s;
}

test('a file is saved only when the database says yes', async () => {
  for (const [may, status] of [['no', 403], ['type', 415], ['big', 413], ['limit', 429], ['full', 507]]) {
    const s = setup({ may });
    assert.equal((await s.call('POST', `file/photos/${PIC}`, 'pic')).status, status);
    assert.equal(s.kept.size, 0);
  }
  const s = setup();
  assert.equal((await s.call('POST', `file/photos/${PIC}`, 'pic')).status, 200);
  assert.equal(await (await s.call('GET', `photos/${PIC}`)).text(), 'pic');
  assert.ok(s.asked.includes(`POST /storage/v1/object/photos/${PIC}`), 'older apps find it at Supabase');
  assert.equal((await s.call('POST', `file/photos/${PIC}`, 'other')).status, 409, 'never written over');
});

test('nobody without a sign-in, no other place, and nothing when the database is down', async () => {
  const s = setup();
  assert.equal((await s.call('POST', `file/photos/${PIC}`, 'x', {})).status, 401);
  for (const p of [`file/secret/links`, `file/verification-ids/${PIC}`, `file/chat-media/${PIC}`, `file/sweep/next`]) assert.ok((await s.call('POST', p, 'x')).status >= 400, p);
  s.db = 500; assert.equal((await s.call('POST', `file/photos/${PIC}`, 'x')).status, 502);
  s.db = 401; assert.equal((await s.call('POST', `file/photos/${PIC}`, 'x')).status, 401);
  assert.equal(s.kept.size, 0);
});

test('a file that Supabase had no room for is never taken for deleted', async () => {
  const s = setup({ supabase: 402 });
  assert.equal((await s.call('POST', `file/photos/${PIC}`, 'pic')).status, 200);
  await s.call('POST', 'forget', JSON.stringify([`photos/${PIC}`]));
  await worker.scheduled({}, s.env);
  assert.ok(s.kept.has(`photos/${PIC}`));
});

test('a chat file opens only with a link, the link only for that file and time', async () => {
  const s = setup({ there: { [`chat-media/${NOTE}`]: { body: 'hello voice', type: 'audio/mp4' } } });
  assert.equal((await s.call('GET', `chat-media/${NOTE}`)).status, 404);
  const [status, { url }] = await s.json('sign', { name: NOTE });
  assert.equal(status, 200);
  const r = await s.call('GET', url, undefined, {});
  assert.equal(await r.text(), 'hello voice'); assert.equal(r.headers.get('cache-control'), 'private, no-store');
  const part = await s.call('GET', url, undefined, { range: 'bytes=6-' });
  assert.equal(part.status, 206); assert.equal(await part.text(), 'voice'); assert.equal(part.headers.get('content-range'), 'bytes 6-10/11');
  assert.equal(await (await s.call('GET', url, undefined, { range: 'bytes=-5' })).text(), 'voice');
  assert.equal((await s.call('GET', url, undefined, { range: 'bytes=50-' })).status, 416);
  assert.equal((await s.call('GET', url.replace('1-a', '2-b'))).status, 403);
  assert.equal((await s.call('GET', url.replace(/until=\d/, 'until=9'))).status, 403);
  const real = Date.now; Date.now = () => real() + 601000;
  try { assert.equal((await s.call('GET', url)).status, 403); } finally { Date.now = real; }
  s.opens = [];
  assert.deepEqual(await s.json('sign', { name: NOTE }), [404, { error: 'gone' }]);
  assert.equal((await s.call('GET', 'secret/links')).status, 404);
});

test('forwarding copies only what you may open', async () => {
  const s = setup({ there: { [`chat-media/${NOTE}`]: { body: 'v', type: 'audio/mp4' } } });
  const to = `${ME}/${CHAT2}/9-z.m4a`;
  assert.equal((await s.json('copy', { from: NOTE, to }))[0], 200);
  assert.equal(s.kept.get(`chat-media/${to}`).type, 'audio/mp4');
  s.opens = []; assert.equal((await s.json('copy', { from: NOTE, to: to.replace('9', '8') }))[0], 404);
});

test('deleting takes away both, and only your own', async () => {
  const s = setup(); await s.call('POST', `file/photos/${PIC}`, 'pic');
  const other = PIC.replace(ME, CHAT); await s.env.PHOTOS.put(`photos/${other}`, 'x');
  assert.deepEqual(await s.json('remove', { bucket: 'photos', names: [PIC, other] }), [200, { names: [PIC] }]);
  assert.deepEqual([...s.kept.keys()], [`photos/${other}`]);
  assert.equal((await s.json('remove', { bucket: 'chat-media', names: [NOTE] }))[0], 403);
});

function client(answer, over = {}) {
  const did = []; let time = 1000; const c = { did, tick: (ms) => { time += ms; }, answer };
  const at = (what, r) => async (...a) => { did.push(`${what} ${a[0]}`); return over[what] || { data: r, error: null }; };
  c.files = makeFileHost({
    host: HOST, apikey: 'k', token: async () => 'token', now: () => time, looking: () => c.looking,
    storage: () => ({ upload: at('upload'), remove: at('remove'), copy: at('copy'), download: at('download', new Blob(['s'])), createSignedUrl: at('sign', { signedUrl: 'https://s/x' }) }),
    send: async (url) => { did.push(`helper ${new URL(url).pathname}`); if (!c.answer) throw new TypeError('Failed to fetch'); return Response.json(c.answer[1], { status: c.answer[0] }); },
  });
  return c;
}

test('the site uses the helper, and Supabase when the helper cannot answer', async () => {
  const c = client([200, { url: `${HOST}/l` }]);
  await c.files.upload('photos', 'a', new Blob(['x']), 'image/jpeg'); assert.equal(await c.files.link('b'), `${HOST}/l`);
  assert.deepEqual(c.did, ['helper /file/photos/a', 'helper /sign']);
  c.answer = null; c.did.length = 0;
  assert.equal(await c.files.link('b'), 'https://s/x'); await c.files.upload('photos', 'a', new Blob(['x']), 'image/jpeg');
  assert.deepEqual(c.did, ['helper /sign', 'sign b', 'upload a'], 'the helper rests for a minute');
  c.tick(61000); c.answer = [200, { names: [] }]; c.did.length = 0;
  await c.files.remove('photos', ['a']); assert.deepEqual(c.did, ['helper /remove']);
});

test('a refusal is final, a lost answer is not a mistake', async () => {
  const c = client([429, { error: 'limit' }]);
  await assert.rejects(c.files.upload('photos', 'a', new Blob(['x']), 'image/jpeg'), /file_day_limit/);
  assert.deepEqual(c.did, ['helper /file/photos/a']);
  const lost = client(null, { upload: { error: { message: 'The resource already exists' } } });
  await lost.files.upload('photos', 'a', new Blob(['x']), 'image/jpeg');
});

test('the read-only view only opens files', async () => {
  const c = client([200, { url: 'u' }], { upload: { error: { message: 'read_only_view' } } }); c.looking = true;
  await assert.rejects(c.files.upload('photos', 'a', new Blob(['x']), 'image/jpeg'), { message: 'read_only_view' });
  assert.equal(await c.files.link('b'), 'u');
  assert.deepEqual(c.did, ['upload a', 'helper /sign']);
});

test('videos are only here, play in parts, and go when the database says they ended', async () => {
  const s = setup(); const vid = `${ME}/1-a.mp4`; const chatVid = `${ME}/${CHAT}/1-a.mp4`; s.opens = [chatVid];
  const old = globalThis.fetch;
  globalThis.fetch = async (url, init) => (String(url).endsWith('videos_gone') ? (s.asked.push('gone?'), Response.json(s.ended || [])) : old(url, init));
  assert.equal((await s.call('POST', `file/videos/${vid}`, 'moving')).status, 200);
  assert.equal((await s.call('POST', `file/chat-media/${chatVid}`, 'private')).status, 200);
  assert.ok(!s.asked.some((a) => a.includes('/storage/')), 'nothing goes to Supabase');
  assert.deepEqual([...s.kept.keys()], [`videos/${vid}`, `chat-videos/${chatVid}`]);
  const part = await s.call('GET', `videos/${vid}`, undefined, { range: 'bytes=0-1' });
  assert.equal(part.status, 206); assert.equal(await part.text(), 'mo');
  assert.equal((await s.call('GET', `chat-videos/${chatVid}`)).status, 404, 'a chat video has no public address');
  const { url } = (await s.json('sign', { name: chatVid }))[1];
  assert.equal(await (await s.call('GET', url, undefined, {})).text(), 'private');
  assert.deepEqual((await s.json('clean', { names: [vid, 'photos/x', '../secret/links'] }))[1], { gone: 0 });
  s.ended = [vid, chatVid];
  assert.deepEqual((await s.json('clean', { names: [vid] }))[1], { gone: 1 });
  await worker.scheduled({}, s.env); assert.ok(s.kept.has(`chat-videos/${chatVid}`), 'no key, no round');
  s.env.PUBLIC_KEY = 'k'; await worker.scheduled({}, s.env); assert.ok(!s.kept.has(`chat-videos/${chatVid}`));
  for (const n of [`${ME}/x.html`, `${ME}/a/b.mp4`]) assert.equal((await s.call('POST', `file/videos/${n}`, 'x')).status, 403);
});

test('a bot saves and opens photos with its own key', async () => {
  const s = setup(); const key = { 'x-porch-bot': `porchbot_${'a'.repeat(40)}`, apikey: 'public', 'content-type': 'image/png' };
  assert.equal((await s.call('POST', 'bot/photo', 'pic', { 'content-type': 'image/png' })).status, 401);
  assert.deepEqual(await (await s.call('POST', 'bot/photo', 'pic', key)).json(), { error: 'invalid bot key' });
  s.bot = (path, a) => (path.endsWith('_add') ? (a.p_type === 'image/png' ? (a.p_chat ? `${ME}/${CHAT}/1-b.png` : `${ME}/1-b.png`) : 'no: only pictures') : a.p_name === `${ME}/${CHAT}/1-b.png`);
  assert.deepEqual(await (await s.call('POST', 'bot/photo', 'pic', { ...key, 'content-type': 'text/html' })).json(), { error: 'only pictures' });
  const { photo } = await (await s.call('POST', `bot/photo?chat=${CHAT}`, 'pic', key)).json();
  assert.equal(photo, `chat-media/${ME}/${CHAT}/1-b.png`);
  assert.equal(s.kept.get(photo).custom.home, 'here', 'there is no other copy, so it is never deleted for that');
  const { url } = await (await s.call('POST', 'bot/open', JSON.stringify({ photo }), key)).json();
  assert.equal(await (await s.call('GET', url)).text(), 'pic');
  assert.equal((await s.call('POST', 'bot/open', JSON.stringify({ photo: `chat-media/${NOTE}` }), key)).status, 404);
  assert.match((await (await s.call('POST', 'bot/photo', 'pic', key)).json()).photo, /\/object\/public\/photos\//);
  const mp3 = { ...key, 'content-type': 'audio/mpeg' };
  s.bot = (path, a) => (a.p_chat && a.p_type === 'audio/mpeg' ? `${ME}/${CHAT}/1-b.mp3` : 'no: only m4a, mp3 and wav');
  const { voice } = await (await s.call('POST', `bot/voice?chat=${CHAT}`, 'hello', mp3)).json();
  assert.equal(voice, `chat-media/${ME}/${CHAT}/1-b.mp3`); assert.equal(s.kept.get(voice).custom.home, 'here');
  for (const [path, h] of [['bot/voice', mp3], [`bot/voice?chat=${CHAT}`, key], [`bot/photo?chat=${CHAT}`, mp3], [`bot/voice?chat=${CHAT}`, { ...key, 'content-type': 'audio/ogg' }]]) assert.equal((await s.call('POST', path, 'x', h)).status, 403, path);
  assert.equal((await s.call('POST', `bot/voice?chat=${CHAT}`, 'x', { ...mp3, 'content-length': String(1024 * 1024 + 1) })).status, 413);
  assert.equal((await s.call('POST', 'bot/photo', 'x'.repeat(2 * 1024 * 1024 + 1), { ...key, 'content-length': String(2 * 1024 * 1024 + 1) })).status, 413);
});
