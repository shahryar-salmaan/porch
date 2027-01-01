import test from 'node:test';
import assert from 'node:assert/strict';
import { noteTalk, talkDone, talkOf } from '../src/lib/feedTalk.js';

// The same examples as FeedTalkTest.kt
test('one line, and which', () => {
  const peek = { text: 'Hi' };
  assert.equal(talkOf({}, { feed: true, said: null }), 'nothing');
  assert.equal(talkOf({ peek }, { feed: true, said: null }), 'peek');
  assert.equal(talkOf({ peek }, { feed: true, said: 'Me too' }), 'yours');
  assert.equal(talkOf({}, { feed: false, said: 'Me too' }), 'nothing');
});

test('each profile has its own', () => {
  noteTalk('me', 1, { said: 'Me too' });
  assert.deepEqual(talkDone('me', 1), { said: 'Me too' });
  assert.deepEqual(talkDone('other', 1), {});
});
