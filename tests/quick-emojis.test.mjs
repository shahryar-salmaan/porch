import test from 'node:test';
import assert from 'node:assert/strict';
import { addQuick, showQuick } from '../src/lib/quickEmojis.js';

// The same examples as QuickEmojisTest.kt
test('shown until words are written', () => {
  assert.deepEqual(['', '❤️🔥', ' ! ', 'a', 'চা', '5'].map(showQuick), [true, true, true, false, false, false]);
});
test('goes where the cursor is', () => {
  assert.deepEqual(addQuick('', 0, 0, '🔥'), ['🔥', 2]);
  assert.deepEqual(addQuick('!!', 1, 1, '🔥'), ['!🔥!', 3]);
  assert.deepEqual(addQuick('🔥!', 0, 2, '❤️'), ['❤️!', 2]);
  assert.deepEqual(addQuick('!'.repeat(499), 499, 499, '🔥'), ['!'.repeat(499), 499]);
});
