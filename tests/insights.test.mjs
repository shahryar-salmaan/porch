import { test } from 'node:test';
import assert from 'node:assert/strict';
import { canUndo, hourName, percent, placeName } from '../src/lib/insights.js';

test('places, hours and parts are written the same as in the Android app', () => {
  assert.equal(placeName('BD'), 'Bangladesh');
  assert.equal(placeName('Dhaka, BD'), 'Dhaka, Bangladesh');
  assert.equal(placeName('unknown'), 'unknown');
  assert.deepEqual([0, 9, 12, 21].map(hourName), ['12 am', '9 am', '12 pm', '9 pm']);
  assert.deepEqual([percent(1, 3), percent(1, 500), percent(0, 0)], ['33%', '<1%', '0%']);
});
test('only what can be turned back gets the button', () => {
  assert.ok(canUndo({ action: 'user.suspended', result: 'ok' }));
  assert.ok(!canUndo({ action: 'user.suspended', result: 'ok', undone_at: 'x' }));
  assert.ok(!canUndo({ action: 'notice.sent', result: 'ok' }));
  assert.ok(canUndo({ action: 'report.remove', result: 'ok', details: { post_id: 4 } }));
  assert.ok(!canUndo({ action: 'report.remove', result: 'ok', details: { message_id: 4 } }));
});
