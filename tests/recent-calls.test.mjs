import test from 'node:test';
import assert from 'node:assert/strict';
import { groupCalls } from '../src/lib/recentCalls.js';

const c = (id, chat, mine, seconds) => ({ id, chat_id: chat, mine, answered: seconds != null, seconds });

test('calls right after each other with one person are one row (the same examples on Android)', () => {
  const rows = groupCalls([c(9, 'a', false, null), c(8, 'a', false, null), c(7, 'a', true, 60), c(6, 'a', true, 30), c(5, 'b', true, null), c(4, 'a', false, null)]);
  assert.deepEqual(rows.map((r) => [r.id, r.times, r.seconds]), [[9, 2, 0], [7, 2, 90], [5, 1, null], [4, 1, null]]);
  assert.deepEqual(groupCalls([]), []);
});
