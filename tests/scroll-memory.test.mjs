import test from 'node:test';
import assert from 'node:assert/strict';
import { enterEntry, restoreTo } from '../src/lib/scrollMemory.js';

function fakeHistory(state = null) {
  return { state, replaceState(s) { this.state = s; } };
}

test('a new page gets a key; coming back to it finds the same key', () => {
  const h = fakeHistory();
  const first = enterEntry(h);
  assert.equal(first.returning, false);
  const again = enterEntry(h);
  assert.deepEqual(again, { key: first.key, returning: true });
});

test('scrolls back once the page is tall enough', () => {
  let height = 500;
  const frames = [];
  const scrolled = [];
  const win = {
    innerHeight: 400,
    scrollTo: (_x, y) => scrolled.push(y),
    requestAnimationFrame: (f) => frames.push(f),
    addEventListener() {}, removeEventListener() {},
  };
  const doc = { documentElement: { get scrollHeight() { return height; } } };
  restoreTo(1200, win, doc);
  assert.deepEqual(scrolled, []); // page still loading
  height = 2000;
  frames.shift()();
  assert.deepEqual(scrolled, [1200]);
});

test('no saved place means the top of the page', () => {
  const scrolled = [];
  restoreTo(undefined, { scrollTo: (_x, y) => scrolled.push(y) }, {});
  assert.deepEqual(scrolled, [0]);
});
