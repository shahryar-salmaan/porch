import test from 'node:test';
import assert from 'node:assert/strict';
import { build } from 'esbuild';

// The words of the site with emoji in them (src/lib/words/wrap.js), built the way the site is and drawn as HTML.
const { outputFiles } = await build({
  stdin: {
    contents: `export { withPictures } from './src/lib/words/wrap.js'; export { emojify } from './src/lib/emoji.jsx';
      import { createElement } from 'react'; import { renderToStaticMarkup } from 'react-dom/server.edge'; import { withPictures as w } from './src/lib/words/wrap.js';
      export const draw = (type, props) => renderToStaticMarkup(createElement(type, w(type, props)));`,
    resolveDir: process.cwd(),
  },
  bundle: true, write: false, format: 'esm', jsx: 'automatic', logLevel: 'error',
  define: { 'import.meta.env': '{}', 'process.env.NODE_ENV': '"production"' },
});
const { draw, emojify } = await import(`data:text/javascript;base64,${Buffer.from(outputFiles[0].text).toString('base64')}`);

// 🙂‍↕️ (a nodding head) is newer than our pictures. Someone answered a message with only that in it, and the whole chat
// became "Something went wrong" for both of them (25 Dec 2026).
const NODDING = '🙂‍↕️';

test('an emoji with no picture stays as it is and never breaks the page', () => {
  assert.equal(emojify(NODDING), NODDING);
  assert.equal(draw('span', { children: NODDING }), `<span>${NODDING}</span>`);
  assert.equal(draw('span', { children: `ok ${NODDING}` }), `<span>ok ${NODDING}</span>`);
  assert.equal(draw('span', { children: ['Sam: ', NODDING] }), `<span>Sam: ${NODDING}</span>`);
});

test('emoji with a picture, alone, in words, and beside one without', () => {
  assert.match(draw('span', { children: '😆' }), /^<span><img [^>]*src="\/emoji\/1f606\.webp"[^>]*\/><\/span>$/);
  assert.match(draw('span', { children: ['Hi ', 'yes 😆'] }), /^<span>Hi <emoji-words>yes <img [^>]*\/><\/emoji-words><\/span>$/);
  assert.match(draw('span', { children: ['Hi ', `${NODDING}😆`] }), new RegExp(`^<span>Hi <emoji-words>${NODDING}<img [^>]*/></emoji-words></span>$`));
});

test('words without emoji are left alone', () => {
  assert.equal(emojify('Hello'), 'Hello');
  assert.equal(emojify('5 ✔ 3 ™'), '5 ✔ 3 ™');
});
