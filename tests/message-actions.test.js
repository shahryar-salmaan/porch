import { test } from 'node:test';
import assert from 'node:assert/strict';
import { messageActionTop } from '../src/lib/chatStyle.js';

test('keeps the menu above a message when there is room', () => {
  assert.equal(messageActionTop({ top: 380, bottom: 420 }, 128, 800), 244);
});

test('uses the measured height of a wrapped menu when choosing below', () => {
  assert.equal(messageActionTop({ top: 130, bottom: 180 }, 168, 500), 188);
});

test('keeps the sheet in a short viewport even when neither side fits', () => {
  assert.equal(messageActionTop({ top: 80, bottom: 250 }, 168, 280), 104);
  assert.equal(messageActionTop({ top: 12, bottom: 30 }, 264, 280), 8);
});
