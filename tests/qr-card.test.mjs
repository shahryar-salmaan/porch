import test from 'node:test';
import assert from 'node:assert/strict';
import { eyeColor, isDot, profileLink } from '../src/lib/qrCard.js';
import { sharedWords } from '../src/lib/shared.js';

// the same examples in QrAndShareTest.kt
test('corners and the middle of the code stay free', () => {
  assert.equal(profileLink('nadia'), 'https://porch.bd/@nadia');
  assert.equal(eyeColor('#7b4dff'), '#3d267f');
  for (const [r, c, yes] of [[0, 0, false], [7, 7, false], [8, 8, true], [0, 25, false], [25, 0, false], [25, 25, true], [16, 16, false], [12, 20, false], [11, 16, true]]) assert.equal(isDot(33, r, c), yes, `${r},${c}`);
});

test('what another app shares', () => {
  assert.equal(sharedWords('?shared_text=hello&shared_title=T'), 'hello');
  assert.equal(sharedWords('?shared_title=T&shared_url=https%3A%2F%2Fa.b'), 'https://a.b');
  assert.equal(sharedWords('?shared_text=Look%20https%3A%2F%2Fa.b&shared_url=https%3A%2F%2Fa.b'), 'Look https://a.b');
  assert.equal(sharedWords('?shared_title=T'), 'T');
  assert.equal(sharedWords('?x=1'), '');
});
