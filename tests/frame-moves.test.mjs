import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// A frame's beat and shake take the same steps on the website and in the Android app.
test('throb and shake are the same in both apps', () => {
  const css = readFileSync('src/styles.css', 'utf8'); const kt = readFileSync('android/app/src/main/java/com/porch/app/ui/components/Looks.kt', 'utf8');
  for (const [name, what] of [['throb', 'scale'], ['shake', 'rotate']]) {
    const block = new RegExp(`@keyframes shop-${name} \\{(.*)\\}\\n`).exec(css)[1];
    const web = [...block.matchAll(/([\d%, ]+)\{ transform: \w+\((-?[\d.]+)/g)].flatMap(([, at, v]) => at.split(',').map((a) => [parseFloat(a) / 100, Number(v)])).sort((a, b) => a[0] - b[0]);
    const app = [...new RegExp(`fun ${name}\\(t: Float\\).*`).exec(kt)[0].matchAll(/(\.?\d+)f to (-?[\d.]+)f/g)].map(([, a, v]) => [Number(a), Number(v)]);
    assert.ok(block.includes(what)); assert.deepEqual(app, web);
  }
});
