import test from 'node:test';
import assert from 'node:assert/strict';
import { withChanges } from '../src/lib/changedChats.js';
import { reactionsAsked } from '../src/lib/reactionsAsked.js';

// The same examples as ChangedChatsTest.kt
const chat = (id, at, request_state = 'open', unread = 0) => ({ id, last_message_at: `2026-12-25T10:0${at}:00+00:00`, request_state, unread });
const first = withChanges({ chats: [], marks: {} }, { rows: [chat('a', 3), chat('b', 2), chat('r', 9, 'pending')], marks: { a: '1', b: '1', r: '1' }, gone: [] });
const ids = (x) => x.chats.map((c) => c.id).join('');

test('requests wait at the bottom', () => assert.equal(ids(first), 'abr'));
test('a new message moves only its chat', () => {
  const next = withChanges(first, { rows: [chat('b', 5, 'open', 1)], marks: { b: '2' }, gone: [] });
  assert.equal(ids(next), 'bar');
  assert.equal(next.chats[0].unread, 1);
  assert.deepEqual(next.marks, { a: '1', b: '2', r: '1' });
});
test('a chat that left is forgotten', () => {
  const next = withChanges(first, { rows: [], marks: {}, gone: ['a'] });
  assert.equal(ids(next), 'br');
  assert.deepEqual(Object.keys(next.marks), ['b', 'r']);
});
test('nothing new changes nothing', () => assert.equal(withChanges(first, { rows: [], marks: {}, gone: [] }), first));

test('a message that just arrived does not load everyone\'s reactions again', () => {
  const now = Date.parse('2026-12-25T10:00:00Z');
  const asked = reactionsAsked(() => now);
  const old = { id: 1, created_at: '2026-12-20T10:00:00Z' }, fresh = { id: 2, created_at: '2026-12-25T09:59:30Z' };
  assert.equal(asked.covers(0, [old]), false);
  asked.done(0, [1]);
  assert.equal(asked.covers(0, [old, fresh, { id: -5 }]), true);
  assert.equal(asked.covers(1, [old]), false, 'a reaction changed: ask');
  assert.equal(asked.covers(0, [{ id: 0.5, created_at: '2026-12-01T10:00:00Z' }, old]), false, 'older messages scrolled into view: ask');
});
