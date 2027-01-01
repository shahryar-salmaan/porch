// The personality test: our own questions and names, sixteen types in the well-known four letters. The questions and types
// are one file, the same in both apps (android/app/src/main/assets/personality.json; a test compares them), and
// Personality.kt counts the same way. The answers never leave the device: only the result is saved, like "INFP-62-75-81-56",
// where each number says how far the person leans to that letter (50 to 100).
import data from './personality.json' with { type: 'json' };

export const { questions, answers, sides, types } = data;

/** [given]: one number per question, 0 (not at all) to 4 (exactly). Null while one is missing. */
export function resultOf(given) {
  if (given.length !== questions.length || given.some((a) => !(a >= 0 && a <= 4))) return null;
  const out = sides.map(([a, , b]) => {
    const mine = questions.map((q, i) => [q.to, given[i] - 2]).filter(([to]) => to === a || to === b);
    const sum = mine.reduce((n, [to, v]) => n + (to === a ? v : -v), 0);
    // exactly in the middle: the second letter
    return [sum > 0 ? a : b, 50 + Math.round((Math.abs(sum) * 50) / (mine.length * 2))];
  });
  return `${out.map(([l]) => l).join('')}-${out.map(([, n]) => n).join('-')}`;
}

/** "INFP-62-75-81-56" → its type and how far it leans to each side. Null when it isn't one. */
export function readResult(code) {
  const m = /^([EI][SN][TF][JP])-(\d{2,3})-(\d{2,3})-(\d{2,3})-(\d{2,3})$/.exec(code || '');
  if (!m || !types[m[1]] || m.slice(2).some((n) => Number(n) < 50 || Number(n) > 100)) return null;
  return {
    letters: m[1], ...types[m[1]],
    leans: sides.map(([a, aName, b, bName], i) => ({ a: aName, b: bName, first: m[1][i] === a, percent: Number(m[i + 2]), says: m[1][i] === a ? aName : bName, letter: m[1][i], other: b })),
  };
}
