import test from 'node:test';
import assert from 'node:assert/strict';
import { menuPlace } from '../src/lib/menuPlace.js';

const screen = { top: 60, bottom: 700 };
test('opens below when it fits', () => {
  assert.deepEqual(menuPlace({ ...screen, menuTop: 200, buttonTop: 176, height: 200 }), { up: false, maxHeight: null });
});
test('opens upwards near the bottom bar', () => {
  assert.deepEqual(menuPlace({ ...screen, menuTop: 600, buttonTop: 576, height: 200 }), { up: true, maxHeight: null });
});
test('a menu taller than both sides scrolls on the roomier side', () => {
  assert.deepEqual(menuPlace({ ...screen, menuTop: 300, buttonTop: 276, height: 600 }), { up: false, maxHeight: 392 });
  assert.deepEqual(menuPlace({ ...screen, menuTop: 500, buttonTop: 476, height: 600 }), { up: true, maxHeight: 404 });
});
