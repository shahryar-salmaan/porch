import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { questions, readResult, resultOf, sides, types } from '../src/lib/personality.js';

test('the questions are the same file in both apps', () => {
  assert.equal(readFileSync('src/lib/personality.json', 'utf8'), readFileSync('android/app/src/main/assets/personality.json', 'utf8'));
});
test('every letter is asked for equally, and every type is described', () => {
  for (const l of 'EISNTFJP') assert.equal(questions.filter((q) => q.to === l).length, 4);
  for (const a of 'EI') for (const b of 'SN') for (const c of 'TF') for (const d of 'JP') assert.equal(types[a + b + c + d].good.length, 3);
  assert.equal(sides.length, 4);
});
// the same examples as PersonalityTest.kt
test('counting', () => {
  const towards = (letters, yes, no) => questions.map((q) => (letters.includes(q.to) ? yes : no));
  assert.equal(resultOf(towards('ENTP', 4, 0)), 'ENTP-100-100-100-100');
  assert.equal(resultOf(towards('ISFJ', 3, 2)), 'ISFJ-63-63-63-63');
  assert.equal(resultOf(questions.map(() => 4)), 'INFP-50-50-50-50');
  assert.equal(resultOf(questions.map(() => 4).slice(1)), null);
});
test('reading', () => {
  const r = readResult('INFP-62-75-81-56');
  assert.deepEqual([r.name, r.leans[0].says, r.leans[1].percent], ['The Dreamer', 'Quiet', 75]);
  for (const bad of ['', null, 'XNFP-62-75-81-56', 'INFP-40-75-81-56', 'INFP-62-75-81']) assert.equal(readResult(bad), null);
});
