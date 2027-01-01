import test from 'node:test';
import assert from 'node:assert/strict';
import { fitting, latelyFirst, typingName, wholeBefore, withoutName } from '../src/lib/mentioning.js';

// The same examples as MentioningTest.kt.
const p = (id, username, display_name) => ({ id, username, display_name });
const people = [p('a', 'crisp', 'Potato'), p('b', 'ritz', 'Ritz'), p('c', 'notyours', 'Ruby Roo'), p('d', 'marit', 'রুবি আক্তার')];
const ids = (list) => list.map((x) => x.id).join('');

test('what is being typed', () => {
  for (const [text, typed] of [['@', ''], ['Hi @ru', 'ru'], ['(@ru', 'ru'], ['@রু', 'রু'], ['@crisp ', null], ['me@mail', null], ['https://x.com/@ru', null], ['no', null]]) {
    assert.equal(typingName(text, text.length), typed, text);
  }
  assert.equal(typingName('Hi @ri there', 6), 'ri');
});

test('who fits', () => {
  for (const [q, out] of [['', 'abcd'], ['RI', 'bad'], ['roo', 'c'], ['রু', 'd'], ['zzz', '']]) assert.equal(ids(fitting(q, people)), out, q);
});

test('who wrote last comes first', () => assert.equal(ids(latelyFirst(people, ['x', 'd', 'b'])), 'dbac'));

test('a whole name', () => {
  const known = (u) => ['ritz', 'a.b_c'].includes(u);
  assert.equal(wholeBefore('Hi @Ritz', 8, known), 3);
  assert.equal(wholeBefore('@a.b_c there', 6, known), 0);
  assert.equal(wholeBefore('Hi @rit', 7, known), null);
  assert.equal(wholeBefore('@ritzy', 5, known), null);
  assert.equal(wholeBefore('@ritz ', 6, known), null);
});

test('Backspace takes the whole name, and nothing else', () => {
  const known = (u) => u === 'ritz';
  assert.deepEqual(withoutName('Hi @ritz there', 'Hi @rit there', 7, known), { text: 'Hi  there', cursor: 3 });
  assert.equal(withoutName('Hi @ritz ', 'Hi @ritz', 8, known), null);
  assert.equal(withoutName('Hi @ritz', '', 0, known), null);
});
