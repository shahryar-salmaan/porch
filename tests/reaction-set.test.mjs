import test from 'node:test';
import assert from 'node:assert/strict';
import { moveReaction, putReaction } from '../src/lib/reactionSet.js';

test('picking an emoji for a place (the same examples are in ReactionsEditorTest.kt)', () => {
  const s = ['❤️', '😆', '😮'];
  assert.deepEqual(putReaction(s, 1, '🔥'), [['❤️', '🔥', '😮'], 1]);
  assert.deepEqual(putReaction(s, 0, '😮'), [['😮', '😆', '❤️'], 0]);
  assert.deepEqual(putReaction(s, null, '🔥'), [[...s, '🔥'], null]);
  assert.deepEqual(putReaction(s, 3, '🔥'), [[...s, '🔥'], 4]);
  assert.equal(putReaction(s, null, '🔥', 3), null);
  assert.deepEqual(moveReaction(s, 2, 0), ['😮', '❤️', '😆']);
});
