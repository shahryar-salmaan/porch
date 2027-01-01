import test from 'node:test';
import assert from 'node:assert/strict';
import { MOST_PICKED, canPick, pickedCan, pickedWords, tapPick } from '../src/lib/pickMessages.js';

// The same examples as the app's PickMessagesTest.kt.
const m = (id, who, body = '', more = {}) => ({ id, sender_id: who, body, kind: 'text', ...more });
const name = (id) => (id === 'a' ? 'Nadia' : 'Dip');

test('which messages can be picked', () => {
  assert.ok(canPick(m(1, 'a', 'Hi')));
  assert.ok(!canPick(m(-5, 'a', 'On its way')));
  assert.ok(!canPick(m(2, 'a', 'Nadia added Dip', { kind: 'system' })));
  assert.ok(!canPick(m(3, 'a', '', { deleted_at: '2027-01-01T10:00:00Z' })));
  assert.ok(!canPick(m(4, 'a', 'Gone', { expires_at: '2020-01-01T10:00:00Z' })));
});

test('the words to copy', () => {
  assert.equal(pickedWords([m(1, 'a', 'Hi'), m(2, 'a', 'Are you there?')], name), 'Hi\nAre you there?');
  assert.equal(pickedWords([m(1, 'a', 'Hi'), m(2, 'b'), m(3, 'b', 'Hello')], name), 'Nadia: Hi\nDip: Hello');
  assert.equal(pickedWords([m(2, 'b')], name), '');
});

test('picking', () => {
  assert.deepEqual(tapPick([1], 2), [1, 2]);
  assert.deepEqual(tapPick([1, 2], 1), [2]);
  assert.equal(tapPick([2], 2), null); // the last one taken off ends it
  const full = Array.from({ length: MOST_PICKED }, (_, i) => i + 1);
  assert.equal(tapPick(full, 99), full);
});

test('only your own can be unsent, and all must be able to travel', () => {
  assert.deepEqual(pickedCan([m(1, 'me', 'Hi'), m(2, 'me', 'Yes')], 'me'), { copy: true, forward: true, unsend: true });
  assert.deepEqual(pickedCan([m(1, 'me', 'Hi'), m(2, 'a', 'Q', { poll: {} })], 'me'), { copy: true, forward: false, unsend: false });
});
