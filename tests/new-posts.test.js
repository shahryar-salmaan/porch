import test from 'node:test';
import assert from 'node:assert/strict';
import { newOnFirstPage } from '../src/lib/newPosts.js';

const post = id => ({ id, created_at: '2026-12-0' + id });
const shown = [2, 3].map(id => ({ post: post(id) }));

test('reordering and ranking older posts do not announce new posts', () => {
  assert.deepEqual(newOnFirstPage(shown, [post(3), post(1), post(2)], 3), []);
});

test('only new posts within the first page are offered', () => {
  assert.deepEqual(newOnFirstPage(shown, [post(2), post(4), post(5)], 2), [post(4)]);
});
