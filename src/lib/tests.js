// The brain test and the EQ test: Porch's own puzzles (made by android/tools/brain.py) and questions, for fun. The files are
// the same in both apps, and data/Tests.kt counts the same way, with the same examples in both tests. The answers never leave
// the device: only the result is saved, "4-5-3-4" (puzzles right of five, per kind) or "72-88-60-90-75" (each part, 0 to 100).
// Never an IQ number: that would have to be measured against thousands of people.
import brain from './brain.json' with { type: 'json' };
import eq from './feelings.json' with { type: 'json' };
import { readResult } from './personality.js';

export { brain, eq };
export const KINDS = Object.keys(brain.kinds);
const LEVELS = 5;

/** Twenty puzzles, easy ones first: one of each kind for each level. [random]: 0 up to 1. */
export function pickPuzzles(random = Math.random) {
  const out = [];
  for (let level = 1; level <= LEVELS; level += 1) {
    for (const kind of KINDS) {
      const some = brain.bank.filter((q) => q.kind === kind && q.level === level);
      out.push(some[Math.floor(random() * some.length)]);
    }
  }
  return out;
}

/** [given]: what was picked for each puzzle; null when the time ran out. */
export function brainResult(puzzles, given) {
  return KINDS.map((k) => puzzles.filter((q, i) => q.kind === k && given[i] === q.right).length).join('-');
}

export function readBrain(code) {
  if (!/^[0-5](-[0-5]){3}$/.test(code || '')) return null;
  const each = code.split('-').map(Number);
  const right = each.reduce((a, b) => a + b, 0);
  const [from, name, emoji] = brain.levels.find(([from]) => right >= from);
  return { name, emoji, from, right, all: KINDS.length * LEVELS, parts: KINDS.map((k, i) => ({ name: brain.kinds[k], right: each[i], all: LEVELS })) };
}

/** [given]: for each question the place of the answer, as it stands in the file. Null while one is missing. */
export function eqResult(given) {
  if (given.length !== eq.questions.length || given.some((a) => !(a >= 0))) return null;
  return eq.parts.map((p) => {
    let sum = 0; let most = 0;
    eq.questions.forEach((q, i) => {
      if (q.part !== p.key) return;
      sum += q.options ? q.options[given[i]].points : q.against ? 4 - given[i] : given[i];
      most += 4;
    });
    return Math.round((sum * 100) / most);
  }).join('-');
}

/** The strongest part gives the name; the first one when two are the same. */
export function readEq(code) {
  const each = (code || '').split('-').map(Number);
  if (!/^\d{1,3}(-\d{1,3}){4}$/.test(code || '') || each.some((n) => n > 100)) return null;
  const best = eq.parts[each.indexOf(Math.max(...each))];
  return { ...best, name: best.title, strength: best.name, parts: eq.parts.map((p, i) => ({ name: p.name, percent: each[i] })) };
}

/** What a test measures, each 0 to 100, and how it is written. TestHistory.kt counts the same way, with the same examples. */
export function testParts(test, code) {
  // always the first side, so a line goes on when someone crosses the middle
  if (test === 'personality') return (readResult(code)?.leans || []).map((l) => { const percent = l.first ? l.percent : 100 - l.percent; return { name: l.a, percent, says: `${percent}%` }; });
  if (test === 'brain') return (readBrain(code)?.parts || []).map((p) => ({ name: p.name, percent: Math.floor((p.right * 100) / p.all), says: `${p.right}/${p.all}` }));
  return (readEq(code)?.parts || []).map((p) => ({ name: p.name, percent: p.percent, says: `${p.percent}%` }));
}

/** The biggest change since the time before: which words (`ot_...`), and what goes in them. Null when they can't be compared. */
export function testChange(test, before, after) {
  const a = testParts(test, before); const b = testParts(test, after);
  if (!a.length || a.length !== b.length) return null;
  if (test === 'brain') {
    const n = readBrain(after).right - readBrain(before).right;
    return { words: n === 0 ? 'ot_asMany' : n > 0 ? 'ot_more' : 'ot_fewer', n: Math.abs(n) };
  }
  let i = 0;
  b.forEach((p, k) => { if (Math.abs(p.percent - a[k].percent) > Math.abs(b[i].percent - a[i].percent)) i = k; });
  const n = b[i].percent - a[i].percent;
  if (Math.abs(n) < 5) return { words: 'ot_almost' };
  if (test === 'personality') { const l = readResult(after).leans[i]; return { words: 'ot_lean', side: n > 0 ? l.a : l.b, n: Math.abs(n) }; }
  return { words: 'ot_part', side: b[i].name, n: `${n > 0 ? '+' : '−'}${Math.abs(n)}` };
}

/**
 * The badges someone's results give (TestHistory.kt does the same). They aren't kept anywhere: another result is another badge.
 * d: their About, in which the database leaves out what you may not see. Never a number in their words.
 */
export function testBadges(d) {
  const p = readResult(d?.personality); const b = readBrain(d?.brain); const f = readEq(d?.feelings);
  return [
    p && { key: 'test_personality', test: 'personality', icon: `test_${p.letters.toLowerCase()}`, name: p.name, about: `${p.letters} · ${p.line}` },
    b && { key: 'test_brain', test: 'brain', icon: `test_brain_${b.from}`, name: b.name },
    f && { key: 'test_feelings', test: 'feelings', icon: `test_feelings_${f.key}`, name: f.name, about: f.line },
  ].filter(Boolean);
}
