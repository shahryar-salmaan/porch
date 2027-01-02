// The same examples as PhotoEditTest.kt.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ALL, BOTTOM, LEFT, RIGHT, TOP, WHOLE, boxPixels, canEdit, editOf, keepEdit, movedBox, partAt, turnedBox } from '../../src/lib/photoEdit.js';

const box = (l, t, r, b) => ({ l, t, r, b });
test('sides and corners', () => {
  assert.deepEqual(movedBox(ALL, LEFT, 0.25, 0.5), box(0.25, 0, 1, 1));
  assert.deepEqual(movedBox(ALL, RIGHT | BOTTOM, -0.25, -0.5), box(0, 0, 0.75, 0.5));
  assert.deepEqual(movedBox(ALL, TOP, 0, -3), ALL);
  assert.deepEqual(movedBox(ALL, LEFT, 3, 0), box(0.9, 0, 1, 1));
  assert.deepEqual(movedBox(box(0.25, 0.25, 0.75, 0.75), WHOLE, 0.5, -0.125), box(0.5, 0.125, 1, 0.625));
});
test('turning', () => {
  const b = box(0.125, 0.25, 0.5, 1);
  assert.deepEqual(turnedBox(b), box(0, 0.125, 0.75, 0.5));
  assert.deepEqual(turnedBox(turnedBox(turnedBox(turnedBox(b)))), b);
});
test('pixels and fingers', () => {
  assert.deepEqual(boxPixels(box(0.25, 0.25, 1, 1), 400, 200), [100, 50, 300, 150]);
  assert.equal(partAt(ALL, 5, 5, 400, 200, 28), LEFT | TOP);
  assert.equal(partAt(ALL, 390, 100, 400, 200, 28), RIGHT);
  assert.equal(partAt(ALL, 200, 100, 400, 200, 28), WHOLE);
});
test('a photo is changed again from the whole one', () => {
  const a = new File(['a'], 'a.jpg', { type: 'image/jpeg' }); const b = new File(['b'], 'b.jpg', { type: 'image/jpeg' });
  keepEdit(b, { from: a, box: ALL, turns: 1 });
  assert.equal(editOf(b).from, a); assert.equal(editOf(a).from, a);
  assert.equal(canEdit(a), true); assert.equal(canEdit(new File([''], 'x.gif', { type: 'image/gif' })), false);
});
