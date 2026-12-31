import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { brain, brainResult, eq, eqResult, pickPuzzles, readBrain, readEq } from '../src/lib/tests.js';

test('the same files in both apps', () => {
  for (const f of ['brain', 'feelings']) assert.equal(readFileSync(`src/lib/${f}.json`, 'utf8'), readFileSync(`android/app/src/main/assets/${f}.json`, 'utf8'));
});
test('every puzzle has one right answer among different ones', () => {
  assert.equal(brain.bank.length, 160);
  for (const q of brain.bank) {
    assert.equal(new Set(q.options.map((o) => JSON.stringify(o))).size, q.options.length);
    assert.ok(q.right >= 0 && q.right < q.options.length);
  }
});
// the same examples as TestsTest.kt
test('the brain test', () => {
  const p = pickPuzzles(() => 0);
  assert.deepEqual([p.length, p[0].kind, p[1].kind, p[4].level, p[19].kind], [20, 'pattern', 'number', 2, 'logic']);
  assert.equal(brainResult(p, p.map((q) => q.right)), '5-5-5-5');
  assert.equal(brainResult(p, p.map((q, i) => (i < 6 ? q.right : null))), '2-2-1-1');
  assert.deepEqual([readBrain('4-5-3-4').name, readBrain('4-5-3-4').right, readBrain('0-0-0-0').name, readBrain('5-5-5-3').name], ['Puzzle master', 16, 'Warming up', 'Brilliant mind']);
  for (const bad of ['', null, '4-5-3', '4-5-3-6']) assert.equal(readBrain(bad), null);
});
test('the EQ test', () => {
  for (const p of eq.parts) assert.equal(eq.questions.filter((q) => q.part === p.key).length, 4);
  const best = eq.questions.map((q) => (q.options ? q.options.findIndex((o) => o.points === 4) : q.against ? 0 : 4));
  assert.equal(eqResult(best), '100-100-100-100-100');
  assert.equal(eqResult(best.map((a, i) => (eq.questions[i].part === 'care' || eq.questions[i].options ? a : 2))), '75-75-75-100-75');
  assert.equal(eqResult(best.slice(1)), null);
  assert.deepEqual([readEq('72-88-60-90-75').name, readEq('50-50-50-50-50').name], ['Warm heart', 'Clear mirror']);
  for (const bad of ['', null, '72-88-60-90', '72-88-60-90-101']) assert.equal(readEq(bad), null);
});
