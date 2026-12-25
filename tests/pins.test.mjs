import test from 'node:test';
import assert from 'node:assert/strict';
import { nextPin, pinWords } from '../src/lib/pinWords.js';

const t = (k, v) => (v ? `${k}:${v.n}` : k);

test('a pin says what it is', () => {
  assert.equal(pinWords({ body: 'Bus at 7:30.\n Be there' }, t), 'Bus at 7:30. Be there');
  assert.equal(pinWords({ body: '📊 Where?', poll: {} }, t), 'poll: Where?');
  assert.equal(pinWords({ body: 'https://x.app/#/p/12' }, t), 'sharedAPost');
  assert.equal(pinWords({ body: '', audio_url: 'chat-media/a' }, t), 'voiceMessage');
  assert.equal(pinWords({ body: '', image_url: 'a.gif' }, t), 'gif');
  assert.equal(pinWords({ body: '', image_url: 'a.jpg', additional_image_urls: ['b.jpg'] }, t), 'photosN:2');
});

test('tapping goes from the newest to the oldest and round again', () => {
  const pins = [{ id: 9 }, { id: 6 }, { id: 2 }];
  assert.deepEqual([null, 9, 6, 2].map((x) => nextPin(pins, x)), [6, 6, 2, 9]);
  assert.equal(nextPin([], 3), null);
});
