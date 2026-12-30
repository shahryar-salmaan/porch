import test from 'node:test';
import assert from 'node:assert/strict';
import { purchaseStep, tilt } from '../src/lib/motion.js';

test('paid items require an uninterrupted hold or an explicit second activation', () => {
  for (const elapsed of [undefined, null, 0, 699, -1]) {
    assert.equal(purchaseStep(150, false, elapsed), 'review');
  }
  assert.equal(purchaseStep(150, false, 700), 'buy');
  assert.equal(purchaseStep(150, true, 0), 'buy');
  assert.equal(purchaseStep(0, false, 0), 'buy');
});

test('shop tilt follows scroll speed and stays within three degrees', () => {
  assert.equal(tilt(0, 16), 0);
  assert.equal(tilt(99, 0), -3);
  assert.equal(tilt(-99, 1), 3);
  assert.equal(tilt(8, 16), tilt(16, 32));
  assert.ok(Math.abs(tilt(10, 50)) < Math.abs(tilt(10, 10)));
});
