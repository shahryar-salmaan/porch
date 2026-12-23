import assert from 'node:assert/strict';
import test from 'node:test';
import { viewFetch, viewRule } from '../src/lib/viewAs.js';

test('the read-only view looks as them, and refuses every change', () => {
  assert.equal(viewRule('GET', '/rest/v1/posts'), 'them');
  assert.equal(viewRule('POST', '/rest/v1/rpc/my_chats'), 'them');
  assert.equal(viewRule('POST', '/rest/v1/rpc/owner_view_as_end'), 'self');
  assert.equal(viewRule('POST', '/auth/v1/token'), 'self');
  assert.equal(viewRule('POST', '/storage/v1/object/sign/chat-media/a.jpg'), 'self');
  for (const [m, p] of [['POST', '/rest/v1/posts'], ['PATCH', '/rest/v1/chat_members'], ['DELETE', '/rest/v1/likes'], ['PUT', '/auth/v1/user'],
    ['POST', '/auth/v1/logout'], ['POST', '/storage/v1/object/photos/a.jpg'], ['DELETE', '/storage/v1/object/photos'], ['POST', '/functions/v1/link-preview'], ['GET', '/functions/v1/x']]) {
    assert.equal(viewRule(m, p), 'refuse', m + p);
  }
});

test('opening a chat is logged once, before its messages are asked for', async () => {
  const sent = [];
  const go = viewFetch({ session: 's1' }, async (url, init) => { sent.push([String(url), new Headers(init.headers).get('x-porch-view')]); return new Response('true'); });
  await go('https://x.test/rest/v1/messages?select=*&chat_id=eq.c1', { headers: { apikey: 'k' } });
  await go('https://x.test/rest/v1/messages?select=*&chat_id=eq.c1&id=lt.5', {});
  assert.deepEqual(sent.map(([u, v]) => [u.split('/rest/v1/')[1].split('?')[0], v]), [['rpc/owner_view_as_open_chat', null], ['messages', 's1'], ['messages', 's1']]);
  const refused = await go('https://x.test/rest/v1/posts', { method: 'POST', body: '{}' });
  assert.equal(refused.status, 403);
  assert.equal(sent.length, 3);
});
