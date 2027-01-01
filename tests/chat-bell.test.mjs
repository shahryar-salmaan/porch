import test from 'node:test';
import assert from 'node:assert/strict';
import { countChats, freshChats, newestIn } from '../src/lib/chatBell.js';

// The same examples as ChatBellTest.kt.
const chat = (id, unread, at) => ({ id, unread, last_message_at: at });
const list = [chat('a', 2, '2026-12-26T20:00:00.5+00:00'), chat('b', 1, '2026-12-26T19:00:00+00:00'), chat('c', 0, '2026-12-26T18:00:00+00:00')];
const later = [chat('b', 2, '2026-12-26T20:00:00.6+00:00'), list[0], list[2]];

test('never looked: every unread chat counts', () => assert.equal(freshChats(list, null), 2));
test('looked: the number goes, the chats stay unread', () => {
  const seen = newestIn(list);
  assert.equal(seen, '2026-12-26T20:00:00.5+00:00');
  assert.equal(freshChats(list, seen), 0);
  assert.equal(list.filter((c) => c.unread > 0).length, 2);
});
test('something new brings it back, only for that chat', () => {
  assert.equal(freshChats(later, newestIn(list)), 1);
  assert.equal(freshChats(later.map((c) => ({ ...c, unread: 0 })), newestIn(list)), 0);
});
test('an empty list', () => { assert.equal(newestIn([]), null); assert.equal(freshChats([], null), 0); });
test('messages less than a thousandth of a second apart', () => {
  assert.equal(freshChats([chat('a', 1, '2026-12-26T20:00:00.123457+00:00')], '2026-12-26T20:00:00.123456+00:00'), 1);
  assert.equal(freshChats([chat('a', 1, '2026-12-26T20:00:00.123456+00:00')], '2026-12-26T20:00:00.123456+00:00'), 0);
});
test('remembered per profile, and only while looking', () => {
  const kept = new Map(); const store = { getItem: (k) => kept.get(k) ?? null, setItem: (k, v) => kept.set(k, v) };
  assert.equal(countChats('me', list, false, store), 2);
  assert.equal(countChats('me', list, true, store), 0);
  assert.equal(countChats('me', list, false, store), 0);
  assert.equal(countChats('me', later, false, store), 1);
  assert.equal(countChats('other', list, false, store), 2);
  assert.equal(countChats('me', list, false, { getItem() { throw new Error('blocked'); } }), 2);
});
