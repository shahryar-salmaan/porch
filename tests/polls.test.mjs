import { test } from 'node:test';
import assert from 'node:assert/strict';
import { pollPercents, votedLocally } from '../src/lib/polls.js';

test('percentages add up to 100', () => {
  assert.deepEqual(pollPercents([1, 1, 1]), [34, 33, 33]);
  assert.deepEqual(pollPercents([2, 1]), [67, 33]);
  assert.deepEqual(pollPercents([0, 0]), [0, 0]);
});

test('a local vote moves, adds and takes back', () => {
  const p = { counts: [1, 0], total: 1, mine: null };
  const a = votedLocally(p, 1);
  assert.deepEqual([a.counts, a.total, a.mine], [[1, 1], 2, 1]);
  const b = votedLocally(a, 0);
  assert.deepEqual([b.counts, b.total, b.mine], [[2, 0], 2, 0]);
  const c = votedLocally(b, null);
  assert.deepEqual([c.counts, c.total, c.mine], [[1, 0], 1, null]);
});
