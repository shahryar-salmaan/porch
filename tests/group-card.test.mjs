// A link to a group shown as a card. The app has the same examples (GroupCardTest.kt).
import test from 'node:test';
import assert from 'node:assert/strict';
import { firstGroupLink, groupCardWords, sharedGroup, shortGroupWord, wordsBesideCard } from '../src/lib/groupCard.js';
import fs from 'node:fs';

const words = fs.readFileSync(new URL('../src/lib/i18n.jsx', import.meta.url), 'utf8');
const translate = (k, v = {}) => words.match(new RegExp(`\\b${k}: '([^']*)'`))[1].replace('{n}', v.n);

const secret = 'ab12ab12ab12ab12ab12';
test('only a link, or a link among words', () => {
  assert.deepEqual(sharedGroup(` https://porch.bd/j/${secret} `), { type: 'j', id: secret });
  assert.deepEqual(sharedGroup('https://porch.bd/g/Old-Dhaka-walks'), { type: 'g', id: 'old-dhaka-walks' });
  assert.equal(sharedGroup(`come https://porch.bd/j/${secret}`), null);
  assert.equal(sharedGroup('https://porch.bd/@nadia'), null);
  assert.equal(sharedGroup(`https://example.com/j/${secret}`), null);
  assert.deepEqual(firstGroupLink(`Come and join us: https://porch.bd/j/${secret}.`), { type: 'j', id: secret });
  assert.equal(firstGroupLink('see https://example.com and https://porch.bd/@nadia'), null);
  assert.equal(firstGroupLink(''), null);
});

test('what it says', () => {
  const g = { name: 'Weekend trips', members: 12 };
  assert.deepEqual(groupCardWords(g, translate), ['Group chat · 12 members', 'Join the group']);
  assert.deepEqual(groupCardWords({ ...g, approval: true }, translate), ['Group chat · 12 members', 'Ask to join']);
  assert.deepEqual(groupCardWords({ ...g, approval: true, chat: 'c1' }, translate), ['Group chat · 12 members', 'Open the chat']);
  assert.deepEqual(groupCardWords({ ...g, chat: 'c1' }, translate, 'c1'), ['This group · 12 members', null]);
  assert.deepEqual(groupCardWords({ ...g, members: 1, page: true }, translate), ['Group · 1 member', 'View group']);
});

test('under a photo: one line, and the link leaves the words', () => {
  const link = `https://porch.bd/j/${secret}`; const g = { name: 'Weekend trips', members: 12 };
  assert.equal(wordsBesideCard(`We are open.\n\nCome in.\n\n${link}\n`), 'We are open.\n\nCome in.');
  assert.equal(wordsBesideCard(link), '');
  assert.equal(wordsBesideCard(`Join ${link} today`), `Join ${link} today`);
  assert.equal(wordsBesideCard(`https://porch.bd/g/walks\n${link}`), `https://porch.bd/g/walks\n${link}`);
  assert.deepEqual([null, g, { ...g, approval: true }, { ...g, chat: 'c1' }, { ...g, page: true }].map((x) => shortGroupWord(x, translate)), ['Open', 'Join', 'Ask to join', 'Open', 'Open']);
});
