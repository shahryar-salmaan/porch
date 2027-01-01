import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { LEAVES, leavesSoftly } from '../src/lib/leaving.js';

const el = (names, more = {}) => ({ nodeType: 1, isConnected: false, classList: { contains: (c) => names.split(' ').includes(c) }, ...more });
const page = { isConnected: true };

test('what leaves softly', () => {
  assert.ok(leavesSoftly(el('sheet-backdrop person-card-back'), page));
  assert.ok(leavesSoftly(el('menu menu-left'), page));
  assert.ok(!leavesSoftly(el('post card'), page));
  assert.ok(!leavesSoftly(el('menu', { isConnected: true }), page));          // only moved
  assert.ok(!leavesSoftly(el('menu'), { isConnected: false }));               // its whole page went
  assert.ok(!leavesSoftly(el('toast is-leaving'), page));                     // never twice
  assert.ok(!leavesSoftly({ nodeType: 3, isConnected: false }, page));        // words
});

test('each one has a movement for leaving', () => {
  const css = readFileSync(new URL('../src/motion.css', import.meta.url), 'utf8');
  for (const c of LEAVES) assert.ok(css.includes(`.${c}.is-leaving`), c);
});
