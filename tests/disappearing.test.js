import test from 'node:test';
import assert from 'node:assert/strict';
import { timeLeft, timerNews } from '../src/lib/disappearing.js';

// the same examples as DisappearingTest.kt
test('the timer line and how long is left', () => {
  assert.deepEqual(timerNews('Nadia R set new text messages to disappear after 1 hour'), { who: 'Nadia R', after: '1 hour' });
  assert.deepEqual(timerNews('Nadia R turned off disappearing messages'), { who: 'Nadia R', after: null });
  assert.equal(timerNews('Nadia added Sam'), null);
  for (const [ms, words] of [[0, '1 sec'], [45_900, '45 sec'], [60_000, '1 min'], [3_590_000, '60 min'], [3_600_000, '1 h'], [3_604_000, '1 h'], [303_000, '5 min'], [7_900_000, '3 h'], [86_430_000, '24 h'], [604_830_000, '7 days'], [86_400_000, '24 h'], [172_800_000, '2 days'], [600_000_000, '7 days']]) assert.equal(timeLeft(ms), words);
});
