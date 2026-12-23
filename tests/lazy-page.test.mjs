import test from 'node:test';
import assert from 'node:assert/strict';
import { shouldReload } from '../src/lib/lazyPage.js';

test('an old tab reloads once after an update, never in a loop', () => {
  assert.equal(shouldReload(null, 1_000_000), true);
  assert.equal(shouldReload('990000', 1_000_000), false);
  assert.equal(shouldReload('900000', 1_000_000), true);
});

test('offline never reloads the page away', () => {
  assert.equal(shouldReload(null, 1_000_000, false), false);
});
