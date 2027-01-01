import test from 'node:test';
import assert from 'node:assert/strict';
import { botDid, isPaused } from '../src/lib/botNumbers.js';

const t = (k, v) => `${k.replace('bots_', '')}:${v.n}`;
test('what a bot did, in words', () => {
  assert.equal(botDid({ messages: 1200, comments: 1, updates: 50, 'group changes': 2 }, t), 'n_messages:1,200, one_comments:1, n_group_changes:2');
  assert.equal(botDid({ updates: 9 }, t), '');
});
test('paused: for a while, for good, not any more', () => {
  const now = Date.parse('2026-12-26T12:00:00Z');
  assert.equal(isPaused({ paused_at: null }, now), false);
  assert.equal(isPaused({ paused_at: 'x', paused_until: null }, now), true);
  assert.equal(isPaused({ paused_at: 'x', paused_until: '2026-12-26T13:00:00+00:00' }, now), true);
  assert.equal(isPaused({ paused_at: 'x', paused_until: '2026-12-26T11:00:00+00:00' }, now), false);
});
