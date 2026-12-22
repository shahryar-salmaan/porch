// Every <Component> a website file uses must be imported or defined in that file.
// (The build does not catch this: a missing one only crashes when that part of the page opens.)
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';

function files(dir) {
  return readdirSync(dir).flatMap((n) => {
    const p = join(dir, n);
    return statSync(p).isDirectory() ? files(p) : p.endsWith('.jsx') ? [p] : [];
  });
}

test('no JSX component is used without being imported or defined', () => {
  const missing = [];
  for (const f of files('src')) {
    const s = readFileSync(f, 'utf8');
    const used = new Set([...s.matchAll(/<([A-Z][A-Za-z0-9]*)[\s/>.]/g)].map((m) => m[1]));
    const known = new Set(['Fragment']);
    for (const m of s.matchAll(/import\s+([^;]+?)\s+from/g)) for (const w of m[1].match(/[A-Za-z_][A-Za-z0-9_]*/g)) known.add(w);
    for (const m of s.matchAll(/(?:function|const|let|class)\s+([A-Z][A-Za-z0-9]*)/g)) known.add(m[1]);
    // const [Svg, filled] = ...
    for (const m of s.matchAll(/(?:const|let)\s*\[\s*([A-Z][A-Za-z0-9]*)/g)) known.add(m[1]);
    // components passed in as props: ({ Icon, ... })
    for (const m of s.matchAll(/[{,]\s*([A-Z][A-Za-z0-9]*)\s*(?=[,}])/g)) known.add(m[1]);
    for (const u of used) if (!known.has(u)) missing.push(`${f}: <${u}>`);
  }
  assert.deepEqual(missing, []);
});
