import test from 'node:test';
import assert from 'node:assert/strict';
import { hasInfo, reached } from '../src/lib/messageInfo.js';

// The same examples as the app's MessageInfoTest.kt.
const who = (id, read, got, more = {}) => ({ profile: { id, is_bot: id === 'lumi' }, last_read_id: read, last_delivered_id: got, request_state: 'open', ...more });
const ids = (r) => [r.seen, r.delivered, r.notYet].map((l) => l.map((x) => x.profile.id));
const group = [who('me', 10, 10), who('nadia', 10, 10), who('dip', 4, 10), who('tanvir', 4, 4), who('lumi', 0, 0), who('mim', 10, 10, { request_state: 'pending' })];

test('who has seen it', () => {
  assert.deepEqual(ids(reached({ id: 10, sender_id: 'me' }, group, 'me')), [['nadia'], ['dip'], ['tanvir', 'mim']]);
  assert.deepEqual(ids(reached({ id: 3, sender_id: 'nadia' }, group, 'me')), [['dip', 'tanvir'], [], ['mim']]);
});

test('for which messages', () => {
  assert.ok(hasInfo({ id: 1, sender_id: 'me' }, 'me', false));
  assert.ok(!hasInfo({ id: 1, sender_id: 'nadia' }, 'me', false));
  assert.ok(hasInfo({ id: 1, sender_id: 'nadia' }, 'me', true));
  assert.ok(!hasInfo({ id: -1, sender_id: 'me' }, 'me', true));
  assert.ok(!hasInfo({ id: 1, sender_id: 'me', kind: 'system' }, 'me', true));
});
