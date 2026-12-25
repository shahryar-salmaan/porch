import assert from 'node:assert/strict';
import test from 'node:test';
import { listTime } from '../src/lib/listTime.js';

test('the time in the chats list', () => {
  const now = new Date(2026, 11, 25, 13, 18);
  assert.equal(listTime(new Date(2026, 11, 25, 12, 36), now), '12:36 PM');
  assert.equal(listTime(new Date(2026, 11, 24, 23, 59), now), 'Thu');
  assert.equal(listTime(new Date(2026, 11, 18, 12), now), '18 Dec');
  assert.equal(listTime(new Date(2025, 11, 25, 12), now), '25 Dec 2025');
});
