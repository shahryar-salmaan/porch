import test from 'node:test';
import assert from 'node:assert/strict';
import { pickAsk } from '../src/lib/feedAsk.js';

const list = (n, ask = () => true) => Array.from({ length: n }, (_, i) => ({ id: i + 1, ask: ask(i) }));

test('never at the top, never close together, at most two', () => {
  assert.deepEqual([...pickAsk(list(60), [])], [4, 16]);
  assert.deepEqual([...pickAsk(list(3), [])], []);
  assert.deepEqual([...pickAsk(list(60, (i) => i === 1 || i === 20), [])], [21]);
});

test('what was asked stays when more posts load', () => {
  const first = pickAsk(list(10), []);
  assert.deepEqual([...first], [4]);
  assert.deepEqual([...pickAsk(list(40), first)], [4, 16]);
  // asked posts that left the list still count
  assert.deepEqual([...pickAsk(list(40), [99, 98])], [99, 98]);
});
