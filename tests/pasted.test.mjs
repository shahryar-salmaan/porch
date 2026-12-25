import test from 'node:test';
import assert from 'node:assert/strict';
import { gifAddress, pastedPictures } from '../src/lib/pasted.js';

const paste = (files, html = '') => ({ clipboardData: { items: files.map((f) => ({ kind: 'file', type: f.type, getAsFile: () => f })), getData: () => html } });
const still = new File(['png'], 'a.png', { type: 'image/png' });
const page = '<meta charset="utf-8"><img src="https://media.example.com/a/cat.gif?x=1&amp;y=2" alt="cat">';

test('finds the GIF in copied page code', () => {
  assert.equal(gifAddress(page), 'https://media.example.com/a/cat.gif?x=1&y=2');
  assert.equal(gifAddress("<img alt='x' src='https://a.example/b.GIF'>"), 'https://a.example/b.GIF');
  for (const no of ['', null, '<b>hi</b>', '<img src="https://a.example/b.png">', '<img src="http://a.example/b.gif">', '<img src="data:image/gif;base64,R0">',
    '<img src="https://a.example/show?f=b.gif">', `${page}${page}`, '<img data-src="https://a.example/b.gif">']) assert.equal(gifAddress(no), null);
});

test('no picture: the words are pasted as usual', () => {
  assert.equal(pastedPictures(paste([])), null);
  assert.equal(pastedPictures({}), null);
});

test('a copied GIF keeps moving; otherwise the still picture', async () => {
  const get = (body, ok = true) => async () => new Response(body, { status: ok ? 200 : 404 });
  assert.equal((await pastedPictures(paste([still], page), get('GIF89a...')))[0].type, 'image/gif');
  assert.equal((await pastedPictures(paste([still], page), get('<html>')))[0], still);
  assert.equal((await pastedPictures(paste([still], page), get('GIF89a', false)))[0], still);
  assert.equal((await pastedPictures(paste([still], page), async () => { throw new Error('blocked'); }))[0], still);
  const gif = new File(['GIF89a'], 'b.gif', { type: 'image/gif' });
  assert.deepEqual(await pastedPictures(paste([gif], page), async () => assert.fail('not needed')), [gif]);
  assert.equal((await pastedPictures(paste([still, still], page), async () => assert.fail('not needed'))).length, 2);
});
