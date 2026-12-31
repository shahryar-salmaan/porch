import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { brain, brainResult, eq, eqResult, pickPuzzles, readBrain, readEq, testBadges, testChange, testParts } from '../src/lib/tests.js';
import { types } from '../src/lib/personality.js';
import { BADGE_ART } from '../src/lib/badgeArt.js';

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

test('how someone changed (the same examples as TestsTest.kt)', () => {
  assert.deepEqual(testParts('personality', 'INFP-62-75-81-56').map((p) => p.percent), [38, 25, 19, 44]);
  assert.deepEqual(testParts('brain', '4-5-3-4').map((p) => p.percent), [80, 100, 60, 80]);
  assert.equal(testParts('brain', '4-5-3-4')[0].says, '4/5');
  assert.deepEqual(testParts('feelings', '72-88-60-90-75').map((p) => p.percent), [72, 88, 60, 90, 75]);
  assert.deepEqual(testChange('personality', 'INFP-62-75-81-56', 'ENFP-55-75-81-56'), { words: 'ot_lean', side: 'Outgoing', n: 17 });
  assert.deepEqual(testChange('personality', 'INFP-62-75-81-56', 'INFP-75-75-81-56'), { words: 'ot_lean', side: 'Quiet', n: 13 });
  assert.deepEqual(testChange('personality', 'INFP-62-75-81-56', 'INFP-64-75-81-56'), { words: 'ot_almost' });
  assert.deepEqual(['5-5-4-4', '3-5-3-4', '5-4-3-4'].map((r) => testChange('brain', '4-5-3-4', r)), [{ words: 'ot_more', n: 2 }, { words: 'ot_fewer', n: 1 }, { words: 'ot_asMany', n: 0 }]);
  assert.deepEqual(testChange('feelings', '72-88-60-90-75', '72-88-72-90-70'), { words: 'ot_part', side: eq.parts[2].name, n: '+12' });
  assert.equal(testChange('feelings', '72-88-60-90-75', 'nonsense'), null);
});

test('every result is a badge with a drawing of its own', () => {
  assert.deepEqual(testBadges({ personality: 'INFP-62-75-81-56', brain: '4-5-3-4', feelings: '72-88-60-90-75' }).map((b) => b.icon), ['test_infp', 'test_brain_15', 'test_feelings_care']);
  assert.deepEqual(testBadges({ brain: '1-0-2-0' }).map((b) => b.icon), ['test_brain_0']);
  assert.deepEqual(testBadges(null), []);
  for (const k of [...Object.keys(types).map((x) => `test_${x.toLowerCase()}`), ...brain.levels.map(([n]) => `test_brain_${n}`), ...eq.parts.map((p) => `test_feelings_${p.key}`)]) assert.ok(BADGE_ART[k], k);
});
