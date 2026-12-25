import test from 'node:test';
import assert from 'node:assert/strict';
import { dotsFollow, typingWords } from '../src/lib/typing.js';

const t = (k, v) => `${k}:${Object.values(v).join(',')}`;
test('who is typing, in words (the app: typingWords)', () => {
  assert.deepEqual([['A'], ['A', 'B'], ['A', 'B', 'C']].map((n) => typingWords(n, t)), ['typing1:A', 'typing2:A,B', 'typingN:A,2']);
});
test('the dots join the last message of the same person', () => {
  const m = { sender_id: 'x', created_at: '2026-12-23T04:00:00Z' };
  const at = Date.parse('2026-12-23T04:01:00Z');
  assert.deepEqual([dotsFollow(m, ['x'], at), dotsFollow(m, ['y'], at), dotsFollow(m, ['x', 'y'], at), dotsFollow(m, ['x'], at + 600000), dotsFollow({ ...m, kind: 'system' }, ['x'], at)],
    [true, false, false, false, false]);
});
