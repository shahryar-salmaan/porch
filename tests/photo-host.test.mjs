import test from 'node:test';
import assert from 'node:assert/strict';
import worker from '../cloudflare/photos.js';
import { makePhotoHost } from '../src/lib/photoHost.js';

const P = 'photos/11111111-1111-1111-1111-111111111111/1-a.jpg';

// A made-up R2 bucket and a made-up Supabase.
function setup(originals) {
  const kept = new Map(); const asked = []; const waits = [];
  const env = { PHOTOS: {
    get: async (k) => (kept.has(k) ? { body: kept.get(k).body, httpEtag: '"e"', httpMetadata: { contentType: kept.get(k).type }, text: async () => kept.get(k).body } : null),
    put: async (k, body, o) => { kept.set(k, { body, type: o?.httpMetadata?.contentType }); },
    delete: async (ks) => { for (const k of ks) kept.delete(k); },
    head: async (k) => (kept.has(k) ? { customMetadata: {} } : null),
    list: async ({ prefix = '', limit, cursor }) => {
      const all = [...kept.keys()].filter((k) => k.startsWith(prefix)).sort(); const from = Number(cursor || 0);
      return { objects: all.slice(from, from + limit).map((key) => ({ key })), truncated: from + limit < all.length, cursor: String(from + limit) };
    },
  } };
  globalThis.fetch = async (url, { method }) => {
    const path = url.split('/public/')[1].split('?')[0]; asked.push(`${method} ${path}`);
    const o = originals[path];
    if (o === 'down') return new Response('', { status: 503 });
    return o ? new Response(method === 'HEAD' ? null : o.body, { headers: { 'content-type': o.type } }) : new Response('', { status: 400 });
  };
  const call = async (method, path, body) => {
    const r = await worker.fetch(new Request(`https://h.example/${path}`, { method, body }), env, { waitUntil: (p) => waits.push(p) });
    await Promise.all(waits); return r;
  };
  return { kept, asked, env, call };
}

test('a photo is asked from Supabase once, then comes from the copy', async () => {
  const s = setup({ [P]: { body: 'pic', type: 'image/jpeg' } });
  for (let i = 0; i < 3; i++) {
    const r = await s.call('GET', P);
    assert.equal(r.status, 200); assert.equal(r.headers.get('content-type'), 'image/jpeg');
    assert.equal(await r.text(), 'pic');
  }
  assert.deepEqual(s.asked, [`GET ${P}`]);
});

test('private buckets, odd paths and things that are not pictures are never handed out', async () => {
  const page = 'photos/x/page.jpg';
  const s = setup({ [page]: { body: '<script>', type: 'text/html' }, 'chat-media/a/b.jpg': { body: 'x', type: 'image/jpeg' } });
  for (const p of ['chat-media/a/b.jpg', 'verification-ids/a/b.jpg', 'voice/a/b.m4a', 'sweep/next', 'photos/a', 'photos/a/%2e%2e%2fb', '', page]) {
    assert.equal((await s.call('GET', p)).status, 404, p);
  }
  assert.equal(s.kept.size, 0);
});

test('a copy is dropped only when the original is really gone', async () => {
  const Q = P.replace('1-a', '2-b'); const D = P.replace('1-a', '3-c');
  const originals = { [P]: { body: 'a', type: 'image/jpeg' }, [Q]: { body: 'b', type: 'image/png' }, [D]: { body: 'c', type: 'image/png' } };
  const s = setup(originals);
  for (const p of [P, Q, D]) await s.call('GET', p);
  delete originals[Q]; originals[D] = 'down';
  assert.equal((await s.call('POST', 'forget', JSON.stringify([P, Q, D, 'sweep/next', 5]))).status, 204);
  assert.deepEqual([...s.kept.keys()], [P, D]);
  assert.equal((await s.call('GET', Q)).status, 404);
  assert.equal((await s.call('POST', 'forget', 'rubbish')).status, 400);
});

test('the hourly look goes through every copy', async () => {
  const originals = {};
  for (let i = 0; i < 90; i++) originals[`photos/p/${String(i).padStart(3, '0')}.jpg`] = { body: 'x', type: 'image/jpeg' };
  const s = setup(originals);
  for (const p of Object.keys(originals)) await s.call('GET', p);
  delete originals['photos/p/085.jpg'];
  for (let i = 0; i < 3; i++) await worker.scheduled({}, s.env);
  assert.equal([...s.kept.keys()].filter((k) => k.startsWith('photos/')).length, 89);
  assert.equal(s.kept.get('sweep/next').body, '');
});

test('the site falls back to Supabase, and stops trying a helper that keeps failing', () => {
  const home = 'https://x.supabase.co/storage/v1/object/public/';
  const h = makePhotoHost('https://h.example', home);
  assert.equal(h.fast(home + 'photos/a/1.jpg'), 'https://h.example/photos/a/1.jpg');
  for (const u of [home + 'voice/a/1.m4a', 'https://x.supabase.co/storage/v1/object/sign/chat-media/a.jpg?token=1', 'blob:1', undefined]) assert.equal(h.fast(u), u);
  assert.equal(h.instead('https://h.example/photos/a/1.jpg'), home + 'photos/a/1.jpg');
  assert.equal(h.instead(home + 'photos/a/1.jpg'), null);
  assert.equal(h.fast(home + 'photos/a/1.jpg'), home + 'photos/a/1.jpg');
  h.instead('https://h.example/photos/a/2.jpg'); h.instead('https://h.example/photos/a/3.jpg');
  assert.equal(h.fast(home + 'photos/a/4.jpg'), home + 'photos/a/4.jpg');
  assert.equal(makePhotoHost('', home).fast(home + 'photos/a/9.jpg'), home + 'photos/a/9.jpg');
});
