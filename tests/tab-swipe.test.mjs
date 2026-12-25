import assert from 'node:assert/strict';
import test from 'node:test';
import { slideTo, tabBeside } from '../src/lib/tabSwipe.js';

test('what counts as a slide to another tab', () => {
  const s = { dx: -120, dy: 10, ms: 200, x: 200, width: 390 };
  assert.equal(slideTo(s), 1);
  assert.equal(slideTo({ ...s, dx: 120 }), -1);
  assert.equal(slideTo({ ...s, dx: -40 }), 0);            // too short
  assert.equal(slideTo({ ...s, dy: 90 }), 0);             // scrolling, a little crooked
  assert.equal(slideTo({ ...s, ms: 1500 }), 0);           // held
  assert.equal(slideTo({ ...s, dx: 120, x: 8 }), 0);      // the browser's own back
});

test('which tab is beside', () => {
  const bar = ['#/', '#/search', '#/chats'];
  assert.equal(tabBeside(bar, '', 1), '#/search');
  assert.equal(tabBeside(bar, '#/chats', -1), '#/search');
  assert.equal(tabBeside(bar, '#/chats', 1), null);
  assert.equal(tabBeside(bar, '#/', -1), null);
  assert.equal(tabBeside(bar, '#/p/12', 1), null);        // a post is not a tab
});
