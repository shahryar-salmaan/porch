import test from 'node:test';
import assert from 'node:assert/strict';
import { isOver, morning, untilText } from '../src/lib/myStatus.js';

test('do not disturb: when it ends and how that reads (the Android app has the same examples)', () => {
  const now = new Date(2026, 11, 31, 22, 15), t = (k) => ({ ms_until: 'until', ms_tomorrow: 'tomorrow' })[k], two = (n) => String(n).padStart(2, '0');
  const words = (end) => untilText(end, t, now, (d) => `${two(d.getHours())}:${two(d.getMinutes())}`);
  const next = morning(now), after = new Date(next); after.setDate(after.getDate() + 1);
  assert.deepEqual([null, new Date(2026, 11, 31, 23, 15), next, after].map(words), ['', 'until 23:15', 'until tomorrow 08:00', 'until Sat 08:00']);
  assert.equal(morning(new Date(2026, 11, 31, 3, 0)).getDate(), 31);
  const at = Date.parse('2026-12-31T10:00:00Z'), end = '2026-12-31T10:00:00Z';
  assert.deepEqual([isOver('dnd', end, at), isOver('dnd', end, at - 1000), isOver('dnd', null, at), isOver('auto', end, at)], [true, false, false, false]);
});
