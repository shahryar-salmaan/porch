import test from 'node:test';
import assert from 'node:assert/strict';
import { shapeOf, rememberShape } from '../src/lib/photoShapes.js';

test('private chat photo renders before signing and remembers its shape after signing', () => {
  assert.equal(shapeOf(null), undefined);
  assert.equal(shapeOf(undefined), undefined);
  assert.doesNotThrow(() => rememberShape(null, 1));
  const photo = 'https://example.test/photo';
  rememberShape(photo + '?token=first', 1.5);
  assert.equal(shapeOf(photo + '?token=renewed'), 1.5);
});
