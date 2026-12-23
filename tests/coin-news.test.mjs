import test from 'node:test';
import assert from 'node:assert/strict';
import { coinNews } from '../src/lib/coinNews.js';

test('a coin notice is read, any other message is left alone', () => {
  const a = coinNews({ kind: 'coins', title: 'You got 100 Porch coins', body: 'Riya sent you coins.\n\n"For tea"' });
  assert.deepEqual([a.amount, a.taken, a.fromPorch, a.post, a.quote], [100, false, false, false, 'For tea']);
  const b = coinNews({ kind: 'coins', title: '20 Porch coins were taken back', body: 'The Porch team took these coins back.' });
  assert.deepEqual([b.amount, b.taken, b.fromPorch, b.quote], [20, true, true, '']);
  assert.equal(coinNews({ kind: 'coins', title: 'Your post got 5 coins', body: 'Riya gave coins to your post.' }).post, true);
  assert.equal(coinNews({ kind: 'message', title: 'You got 100 Porch coins', body: 'x' }), null);
  assert.equal(coinNews(undefined), null);
});
