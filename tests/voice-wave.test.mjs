import test from 'node:test';
import assert from 'node:assert/strict';
import { isVoice, voiceAfter, voiceTime, waveBars, waveOf } from '../src/lib/voiceWave.js';

// The same examples as VoiceTest.kt in the Android app: both must draw the same shape.
test('the shape of a voice', () => {
  assert.equal(waveOf([]), null);
  assert.equal(waveOf([0.5]), 'f'.repeat(48));
  assert.equal(waveOf(Array.from({ length: 96 }, (_, i) => (i < 48 ? 0.1 : 0.4))), '7'.repeat(24) + 'f'.repeat(24));
  assert.equal(waveOf(Array(100).fill(0.004)), '4'.repeat(48)); // a quiet room stays low
  assert.equal(waveOf(Array(100).fill(0)), '0'.repeat(48));
  assert.match(waveOf(Array.from({ length: 777 }, (_, i) => (i % 13) / 13)), /^[0-9a-f]{48}$/);
});

test('bars', () => {
  assert.deepEqual(waveBars('0f0f0f0f', 4), [1, 1, 1, 1]); // the loudest of each part
  assert.deepEqual(waveBars('00000000ffffffff', 2), [0, 1]);
  assert.equal(waveBars(null, 30).length, 30); // from before the update
  assert.equal(waveBars('0f0f0f0f', 20).length, 20);
});

test('time', () => { assert.equal(voiceTime(65_900), '1:05'); assert.equal(voiceTime(0), '0:00'); });

test('what plays next', () => {
  const m = (id, sender_id, audio_url) => ({ id, sender_id, audio_url, body: audio_url ? '' : 'hi' });
  const list = [m(1, 'a', 'x/1'), m(2, 'a', 'x/2'), m(3, 'me', 'x/3'), m(4, 'me', 'x/4'), m(5, 'a', 'x/5'), m(6, 'a'), m(7, 'a', 'x/7')];
  const next = (ref, isNew = () => true) => voiceAfter(list, ref, 'me', isNew)?.id ?? null;
  assert.equal(next('x/1'), 2);
  assert.equal(next('x/1', () => false), null); // heard already
  assert.equal(next('x/2'), null); // someone else's
  assert.equal(next('x/3'), null); // your own
  assert.equal(next('x/5'), null); // words come in between
  assert.equal(next('gone'), null);
});

test('which can be forwarded as a voice message', () => {
  assert.equal(isVoice({ body: '', audio_url: 'chat-media/a/b.m4a' }), true);
  assert.equal(isVoice({ body: '', audio_url: 'blob:x' }), false);
  assert.equal(isVoice({ body: 'hi' }), false);
});
