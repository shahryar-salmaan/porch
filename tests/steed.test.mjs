// The horse from the shop (198) runs the same way in both apps.
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';

const css = fs.readFileSync(new URL('../src/components/Steed.css', import.meta.url), 'utf8');
const kotlin = fs.readFileSync(new URL('../android/app/src/main/java/com/porch/app/ui/components/Looks.kt', import.meta.url), 'utf8');

test('the same steps for every part', () => {
  const list = kotlin.split('private val steedTracks')[1].split('\n)')[0];
  const phone = [...list.matchAll(/floatArrayOf\((.*?)\)/g)].map((m) => m[1].split(',').map((x) => parseFloat(x)));
  assert.equal(phone.length, 11);
  phone.forEach((want, i) => {
    const part = css.split(`@keyframes inkRun${i} {`)[1].split('\n}')[0];
    const got = [...part.matchAll(/(?:0%, )?([\d.]+)% \{ opacity: (\d); transform: translate\((-?\d+)%, (-?\d+)%\) rotate\((-?\d+)deg\)/g)].flatMap((m) => m.slice(1).map(Number));
    assert.deepEqual(got, want, `part ${i}`);
  });
});

test('on a profile it runs once in 18 seconds', () => {
  assert.match(css, /\.steed\.tall > span \{ animation: steedRest 18s/); assert.match(css, /33\.3333% \{ visibility: hidden/);
  assert.match(kotlin, /val turn = if \(tall\) 3 else 1\n {4}val at = turning\(6_000 \* turn/);
});
