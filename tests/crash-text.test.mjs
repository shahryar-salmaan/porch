import test from 'node:test';
import assert from 'node:assert/strict';
import { crashInShort, problemText, tidyCrash } from '../src/lib/crashText.js';

// The same examples as the app's CrashTextTest.kt.
const id = '01a3bd1fe4f38d7096d302b447b4ba48';
const crash = `Porch closed unexpectedly\nPorch 1.0.249, Android 16\nThread: main\n\njava.lang.IllegalArgumentException: Max items\niy1.q(r8-map-id-${id}:3)\nd7.<init>(r8-map-id-${id}:12)`;
const short = 'Porch closed unexpectedly\nPorch 1.0.249, Android 16\nThread: main\n\njava.lang.IllegalArgumentException: Max items\niy1.q(:3)\nd7.<init>(:12)\nBuild 01a3bd1fe4f3';

test('a crash without the long numbers', () => {
  assert.equal(tidyCrash(crash), short);
  assert.equal(tidyCrash(short), short);
  assert.equal(tidyCrash('Add a darker theme'), 'Add a darker theme');
});
test('what went wrong, in one line', () => {
  assert.equal(crashInShort(crash), 'java.lang.IllegalArgumentException: Max items');
  assert.equal(crashInShort('Porch closed unexpectedly\nPorch 1\n\nCaused by: a.B: no\nx(:1)'), 'a.B: no');
  assert.equal(crashInShort('Porch closed unexpectedly'), null);
  assert.equal(crashInShort('Add a darker theme'), null);
});
test('what is copied', () => {
  assert.equal(problemText({ body: crash, device: 'Porch 1.0.249' }), short);
  assert.equal(problemText({ body: 'Add a darker theme', device: 'Porch 1.0.244', name: 'Nadia' }), 'Add a darker theme\n\nPorch 1.0.244');
});
