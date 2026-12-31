import test from 'node:test';
import assert from 'node:assert/strict';
import { newHere } from '../src/lib/newMessages.js';

// The same examples as in the Android app's NewMessagesTest.
const msg = (id, sender_id = 'nadia', kind = 'text') => ({ id, sender_id, kind });
const list = [msg(8), msg(9, 'me'), msg(10, 'nadia', 'system'), msg(11), msg(12), msg(13), msg(14), msg(15)];

test('a line above the first of several new messages', () => {
  assert.deepEqual(newHere(list, 9, 14, 'me', false), { count: 4, first: 11, more: false });
  assert.equal(newHere(list, 11, 14, 'me', false), null);   // only three: all in sight
  assert.equal(newHere(list, 0, 15, 'me', true), null);     // never read: everything is new
});
test('when they start further back than what is loaded', () => {
  assert.deepEqual(newHere(list.slice(3), 9, 15, 'me', false), { count: 5, first: null, more: true });
  assert.deepEqual(newHere(list.slice(3), 9, 15, 'me', true), { count: 5, first: 11, more: false });
});
