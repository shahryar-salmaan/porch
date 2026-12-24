import test from 'node:test';
import assert from 'node:assert/strict';
import { withReadMark } from '../src/lib/readMarks.js';

const members = [
  { profile: { id: 'me' }, role: 'admin', nickname: null, muted_until: null, cleared_id: 0, request_state: 'open', last_read_id: 9, last_delivered_id: 9 },
  { profile: { id: 'sam' }, role: 'member', nickname: 'S', muted_until: null, cleared_id: 0, request_state: 'open', last_read_id: 4, last_delivered_id: 5 },
];
const row = { profile_id: 'sam', role: 'member', nickname: 'S', muted_until: null, cleared_id: 0, request_state: 'open', last_read_id: 8, last_delivered_id: 8 };

test('reading only moves that person\'s mark', () => {
  const next = withReadMark(members, row);
  assert.equal(next[1].last_read_id, 8);
  assert.equal(next[1].last_delivered_id, 8);
  assert.equal(next[0], members[0]);
  assert.equal(members[1].last_read_id, 4, 'the old list is not changed');
});

test('an older update never moves a mark back', () => {
  assert.equal(withReadMark(members, { ...row, last_read_id: 2 })[1].last_read_id, 4);
});

test('anything else means loading the members again', () => {
  assert.equal(withReadMark(members, { ...row, nickname: 'Sammy' }), null);
  assert.equal(withReadMark(members, { ...row, role: 'admin' }), null);
  assert.equal(withReadMark(members, { ...row, profile_id: 'new' }), null);
  assert.equal(withReadMark(members, undefined), null);
});
