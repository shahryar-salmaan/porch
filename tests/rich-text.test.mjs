import test from 'node:test';
import assert from 'node:assert/strict';
import { tokenize, sameSiteHash } from '../src/lib/richText.js';

const kinds = (text) => tokenize(text).map((t) => `${t.type}:${t.value}`);

test('mentions, tags and links', () => {
  assert.deepEqual(kinds('Hi @rafi see #Dhaka at https://porch.app/x.'), [
    'text:Hi ', 'mention:@rafi', 'text: see ', 'tag:#Dhaka', 'text: at ', 'url:https://porch.app/x', 'text:.',
  ]);
});

test('Bangla hashtags keep their vowel signs', () => {
  const tags = tokenize('খেলা #বাংলাদেশ। #ঢাকা_শহর').filter((t) => t.type === 'tag').map((t) => t.tag);
  assert.deepEqual(tags, ['বাংলাদেশ', 'ঢাকা_শহর']);
});

test('not tags: numbers, words with # inside, link fragments', () => {
  assert.deepEqual(tokenize('#1 x#y').filter((t) => t.type === 'tag'), []);
  assert.deepEqual(kinds('https://x.com/#frag'), ['url:https://x.com/#frag']);
});

test('email addresses are not mentions', () => {
  assert.deepEqual(kinds('mail me@x.com'), ['text:mail me@x.com']);
});

test('Porch links stay in the site', () => {
  assert.equal(sameSiteHash('https://porch.app/#/p/12', 'https://porch.app'), '#/p/12');
  assert.equal(sameSiteHash('https://other.com/#/p/12', 'https://porch.app'), null);
});
