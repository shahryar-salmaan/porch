import { test } from 'node:test';
import assert from 'node:assert/strict';
import { storyKeyAction, storyProgress } from '../src/lib/storyPlayback.js';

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
