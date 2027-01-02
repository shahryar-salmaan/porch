import test from 'node:test';
import assert from 'node:assert/strict';
import { botDid, goodBotName, isPaused } from '../src/lib/botNumbers.js';
import { findBots } from '../src/lib/findBots.js';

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

test('what a bot may be called', () => {
  // the same examples as in InsightsTest.kt
  assert.deepEqual(['weather_bot', 'bot', 'weather', 'a__bot', '_bot'].map(goodBotName), [true, true, false, false, false]);
});

test('finding a bot by its name, username or maker', () => {
  // the same examples as in InsightsTest.kt
  const bots = [{ name: 'Weather Bot', username: 'sky_bot', maker: 'rafi' }, { name: 'Quiz', username: 'quizbot', maker: 'nadia' }, { name: 'Lost', username: 'lostbot' }];
  assert.deepEqual(['', 'WEATHER', '@sky', 'rafi', 'bot nadia', 'zzz', ' @ '].map((w) => findBots(bots, w).length), [3, 1, 1, 1, 1, 0, 3]);
});
