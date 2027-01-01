import test from 'node:test';
import assert from 'node:assert/strict';
import { bubbleOf } from '../src/lib/bubbles.js';

// The same examples as in the Android app's BubbleArtTest.
const panda = { id: 'p', kind: 'bubble', colors: ['#fff', '#eee', '#111', '#111'], style: '20 10 20 20 100|tl 40 -8 -20|br 40 10 0|bl 20 20 8|<tr 20 0 0', art: [{ d: 'M0 0' }, { d: 'M0 0', g: 1 }, { d: 'M0 0', g: 2 }, { d: 'M0 0', g: 3 }] };
const css = (b) => ['t', 'b', 'l', 'r', 'min', 'ol', 'or'].map((k) => Math.round(parseFloat(b.css[`--wb-${k}`]) * 10) / 10);

test('drawings on top belong to the first message in a row, those below to the last', () => {
  assert.deepEqual([[true, true], [true, false], [false, false], [false, true]].map(([f, l]) => bubbleOf(panda, f, l).places.length), [4, 2, 0, 2]);
  assert.deepEqual(css(bubbleOf(panda)), [17, 8.5, 17, 16.5, 85, 6.8, 8.5]);
  assert.deepEqual(css(bubbleOf(panda, true, false)), [17, 0, 17, 4, 85, 6.8, 8.5]);
  assert.deepEqual(css(bubbleOf(panda, false, false)), [0, 0, 4, 4, 0, 6.8, 8.5]);
  assert.deepEqual(css(bubbleOf(panda, false, true)), [0, 8.5, 4, 16.5, 85, 6.8, 8.5]);
  // a little room is kept by the whole row, so the words start at the same place
  const game = { ...panda, id: 'g', style: '20 10 10 20 100|tl 40 -8 -20|br 40 10 0' };
  assert.deepEqual([[true, false], [false, false], [false, true]].map(([f, l]) => css(bubbleOf(game, f, l)).slice(2, 4)), [[8.5, 4], [8.5, 4], [8.5, 16.5]]);
});
test('what this version cannot draw is no bubble', () => {
  assert.equal(bubbleOf({ ...panda, id: 'x', style: 'tail 1' }), null);
  assert.equal(bubbleOf({ ...panda, id: 'y', kind: 'theme' }), null);
});
