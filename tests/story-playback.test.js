import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cubeTurn, firstUnseen, heartBuzz, heartGrown, storyKeyAction, storyProgress } from '../src/lib/storyPlayback.js';
import { StoryHearts } from '../src/lib/storyHearts.js';

test('arrow keys navigate the viewer and Escape closes it', () => {
  assert.equal(storyKeyAction({ key: 'ArrowLeft' }, false), 'prev');
  assert.equal(storyKeyAction({ key: 'ArrowRight' }, false), 'next');
  assert.equal(storyKeyAction({ key: 'Escape' }, false), 'close');
});

test('replies and browser shortcuts keep their arrow keys', () => {
  assert.equal(storyKeyAction({ key: 'ArrowRight' }, true), null);
  assert.equal(storyKeyAction({ key: 'ArrowLeft', altKey: true }, false), null);
  assert.equal(storyKeyAction({ key: 'ArrowRight', repeat: true }, false), null);
  assert.equal(storyKeyAction({ key: 'Escape', isComposing: true }, true), null);
});

test('progress reflects saved elapsed time and caps at completion', () => {
  assert.equal(storyProgress(0, 5000), 0);
  assert.equal(storyProgress(2000, 5000), 0.4);
  assert.equal(storyProgress(5500, 5000), 1);
});

test('the cube, the growing heart and where a person starts: the same as in the Android app', () => {
  assert.equal(cubeTurn(1), 90); assert.equal(cubeTurn(-0.5), -45); assert.equal(cubeTurn(0), 0);
  const buzz = heartBuzz(); const pauses = buzz.filter((_, i) => i % 2);
  assert.deepEqual(pauses, [...pauses].sort((a, b) => b - a)); assert.ok(pauses[0] > 5 * pauses.at(-1));
  assert.equal(heartGrown(0), 0); assert.equal(heartGrown(5000), 1); assert.ok(heartGrown(300) < heartGrown(700));
  assert.equal(firstUnseen([{ seen: true }, {}, {}]), 1); assert.equal(firstUnseen([{ seen: true }, { seen: true }]), 0);
});

test('hearts come to an end', () => {
  const h = new StoryHearts();
  h.burst(1000); assert.equal(h.frame(1000), true); assert.equal(h.frame(9000), false);
  h.hold(10000); assert.equal(h.frame(12000), true); h.release(12000, true); assert.equal(h.frame(12016), true); assert.equal(h.frame(20000), false);
});
