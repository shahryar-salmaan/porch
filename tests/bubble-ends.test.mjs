import test from 'node:test';
import assert from 'node:assert/strict';
import { wearsBubble } from '../src/lib/bubbleEnds.js';

// The same examples as in the Android app's DotsBelowTest.
const looks = { card: (w) => w.includes('porch.bd/@'), alone: (w) => w === '🔥' || w.startsWith('https://example.com') };
const m = (o) => wearsBubble({ body: 'Hi', ...o }, looks);
test('only words and voice messages wear a bubble', () => {
  assert.deepEqual([m({}), m({ body: '', audio_url: 'a' }), m({ body: '🔥', reply_to: 5 })], [true, true, true]);
  assert.deepEqual([wearsBubble(undefined, looks), m({ kind: 'system' }), m({ deleted_at: 'x' }), m({ poll: {} }), m({ coins: {} }), m({ call: {} }),
    m({ body: '', image_url: 'p' }), m({ body: '🔥' }), m({ body: 'https://example.com/a' }), m({ body: 'https://porch.bd/@nadia' })], Array(10).fill(false));
});
