import test from 'node:test';
import assert from 'node:assert/strict';
import { inboxMemberChanges } from '../src/lib/inboxMemberChanges.js';

const row = { id: 1, chat_id: 'a', profile_id: 'm', last_delivered_id: 5,
  last_read_id: 2, hidden: false, request_state: 'open', muted_until: null,
  cleared_id: 0, nickname: null, role: 'member', joined_at: '2026-01-01' };
const update = (changes = {}) => ({ eventType: 'UPDATE', new: { ...row, ...changes } });

test('delivery alone skips the inbox, while a read receipt still refreshes it', () => {
  const changed = inboxMemberChanges();
  assert.equal(changed(update()), true);
  assert.equal(changed(update({ last_delivered_id: 6 })), false);
  assert.equal(changed(update({ last_read_id: 6, last_delivered_id: 7 })), true);
  assert.equal(changed(update({ last_read_id: 6, last_delivered_id: 8 })), false);
});

test('every other change remains visible alongside a delivery', () => {
  for (const diff of [{ hidden: true }, { nickname: 'N' }, { role: 'admin' }, { request_state: 'pending' },
    { cleared_id: 3 }, { muted_until: 'later' }, { future: 1 }, { profile_id: 'n' }, { chat_id: 'b' }]) {
    const changed = inboxMemberChanges();
    changed(update());
    assert.equal(changed(update({ ...diff, last_delivered_id: 6 })), true);
  }
});

test('new subscriptions, incomplete events and membership changes refresh conservatively', () => {
  const changed = inboxMemberChanges();
  changed(update());
  assert.equal(inboxMemberChanges()(update({ last_delivered_id: 6 })), true);
  for (const event of [{ eventType: 'DELETE' }, { eventType: 'INSERT', new: row },
    { eventType: 'UPDATE', new: { id: 1 } }, update({ id: Number.MAX_SAFE_INTEGER + 1 })]) {
    assert.equal(changed(event), true);
    assert.equal(changed(update({ last_delivered_id: 6 })), true);
  }
});

test('bounded history evicts old rows and handles a burst without suppressing the next read', () => {
  const changed = inboxMemberChanges(2);
  for (const id of [1, 2, 3]) changed(update({ id }));
  assert.equal(changed(update({ id: 1, last_delivered_id: 6 })), true);
  for (let n = 7; n <= 106; n++) assert.equal(changed(update({ last_delivered_id: n })), false);
  assert.equal(changed(update({ last_delivered_id: 106, last_read_id: 106 })), true);
});
