import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chatSearchPattern, searchSnippet } from '../src/lib/chatSearch.js';

test('needs at least two letters', () => {
  assert.equal(chatSearchPattern(' a '), null);
  assert.equal(chatSearchPattern('hi  there'), '%hi there%');
});

test('wildcards are not wildcards', () => {
  assert.equal(chatSearchPattern('50%*_\\'), '%50____%');
});

test('snippet shows the words around the match', () => {
  const long = `${'x'.repeat(100)} meet at the café ${'y'.repeat(100)}`;
  const s = searchSnippet(long, 'café', 10);
  assert.ok(s.startsWith('…') && s.endsWith('…') && s.includes('café'));
  assert.equal(searchSnippet('short one', 'one'), 'short one');
});
