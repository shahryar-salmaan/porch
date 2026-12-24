import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';

// only fillArt is tested; the file's supabase import needs a browser
const code = fs.readFileSync(new URL('../src/lib/shop.js', import.meta.url), 'utf8').replace(/^import .*$/m, 'const supabase = null;');
const { fillArt } = await import(`data:text/javascript,${encodeURIComponent(code)}`);

test('known drawings are put back, new ones kept, old ones forgotten', () => {
  const { items, keep } = fillArt(
    [{ id: 'a', art: null, art_key: 'k1' }, { id: 'b', art: [{ d: 'new' }], art_key: 'k2' }, { id: 'c', art: null, art_key: null }],
    { k1: [{ d: 'had' }], gone: [{ d: 'old' }] },
  );
  assert.deepEqual(items.map((i) => i.art), [[{ d: 'had' }], [{ d: 'new' }], null]);
  assert.deepEqual(Object.keys(keep), ['k1', 'k2']);
});
