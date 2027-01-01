import test from 'node:test';
import assert from 'node:assert/strict';
import { tapOrTwice } from '../src/lib/doubleTap.js';

function setup() {
  const log = [];
  let job = null;
  const photo = { isConnected: true, click: () => log.push('open'), closest: () => photo };
  const wait = {};
  const tap = (more) => {
    const e = { detail: 1, target: photo, preventDefault() {}, stopPropagation() { log.push('held'); }, ...more };
    tapOrTwice(e, wait, () => log.push('react'), (f) => { job = f; return 1; }, () => { job = null; });
  };
  return { log, tap, photo, pass: () => { const f = job; job = null; f?.(); } };
}

test('one tap opens it a moment later', () => {
  const s = setup(); s.tap(); s.pass();
  assert.deepEqual(s.log, ['held', 'open']);
});
test('two taps react and open nothing', () => {
  const s = setup(); s.tap(); s.tap(); s.pass(); s.tap(); s.pass();
  assert.deepEqual(s.log, ['held', 'held', 'react', 'held']);
});
test('the keyboard, a new tab and words are left alone', () => {
  const s = setup(); s.tap({ detail: 0 }); s.tap({ ctrlKey: true }); s.tap({ target: { closest: () => null } });
  assert.deepEqual(s.log, []);
});
