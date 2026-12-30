import { test } from 'node:test';
import assert from 'node:assert/strict';
import { chatSearchPattern, liveMatches, searchSnippet } from '../src/lib/chatSearch.js';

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

test('search removes disappearing messages on time, even after returning to a sleeping tab', () => {
  const rows = [
    { id: 1 }, { id: 2, expires_at: new Date(9000).toISOString() },
    { id: 3, expires_at: new Date(2000).toISOString() }, { id: 4, expires_at: 'invalid' },
  ];
  assert.equal(liveMatches(rows, 1000).next, 2000);
  const after = liveMatches(rows, 2000);
  assert.deepEqual(after.visible.map(m => m.id), [1, 2]);
  assert.equal(after.next, 9000);
  assert.deepEqual(liveMatches(rows, 10000), { visible: [{ id: 1 }], next: Infinity });
});
