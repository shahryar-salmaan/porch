import { shareFriendProfiles } from '../src/lib/friendProfiles.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import { reactionsAsked, replaceReactions } from '../src/lib/reactionsAsked.js';
import { notificationRefresh, receiptOnly } from '../src/lib/liveRefresh.js';

test('only changed reactions reload, even in a burst, and a missed event checks the window', () => {
  const messages = Array.from({ length: 200 }, (_, i) => ({ id: i + 1 }));
  const asked = reactionsAsked();
  const ids = asked.needed('chat', messages);
  assert.equal(ids.length, 200);
  asked.done('chat', ids);
  asked.changed(7);
  const revision = asked.revision;
  assert.deepEqual(asked.needed('chat', messages), [7]);
  asked.changed(12);
  assert.notEqual(asked.revision, revision);
  assert.deepEqual(asked.needed('chat', messages), [7, 12]);
  asked.done('chat', [7, 12], ids);
  assert.deepEqual(asked.needed('chat', messages), []);
  asked.changed(null);
  assert.deepEqual(asked.needed('chat', messages), ids);
});

test('removing the final reaction leaves its neighbours alone', () => {
  const old = { 1: [{ emoji: 'A' }], 2: [{ emoji: 'B' }] };
  assert.deepEqual(replaceReactions(old, [1], [], [1, 2]), { 2: old[2] });
  assert.equal(old[1].length, 1);
});

test('the read echo counts unread only and social alerts keep the bell live', () => {
  assert.deepEqual(notificationRefresh('UPDATE', { read: true }), { screens: false, unread: true, list: false });
  assert.deepEqual(notificationRefresh('INSERT', { kind: 'like' }), { screens: false, unread: true, list: true });
  assert.equal(notificationRefresh('INSERT', { kind: 'notice' }).screens, true);
  assert.equal(notificationRefresh('DELETE', {}).list, true);
  assert.equal(notificationRefresh('INSERT', { kind: 'mention', chat_id: 'a' }).list, false);
});

test('only known delivery echoes can skip checking the list', () => {
  const row = { last_read_id: 2, last_delivered_id: 3, nickname: 'a' };
  assert.equal(receiptOnly(null, row), false);
  assert.equal(receiptOnly(row, { ...row, last_delivered_id: 4 }), true);
  assert.equal(receiptOnly(row, { ...row, last_read_id: 3 }), false);
  assert.equal(receiptOnly(row, { ...row, nickname: 'b' }), false);
});

test('only matching friend lists share work, failed reads and stale answers are retried', async () => {
  let time = 0, calls = 0;
  const load = shareFriendProfiles(async (ids) => {
    calls++;
    return calls === 1 ? { error: true } : { data: ids };
  }, () => time);
  const friends = new Set(['a', 'b']);
  await load(friends);
  await Promise.all([load(friends), load(friends, 500)]);
  assert.equal(calls, 2);
  await load(new Set(friends));
  assert.equal(calls, 3);
  time = 15000;
  await load(friends);
  assert.equal(calls, 4);
  assert.deepEqual((await load(friends, 1)).data, ['a']);
});
