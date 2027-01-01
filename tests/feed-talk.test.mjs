import test from 'node:test';
import assert from 'node:assert/strict';
import { noteTalk, talkDone, talkOf } from '../src/lib/feedTalk.js';

// The same examples as FeedTalkTest.kt
const post = (more) => ({ id: 1, author_id: 'a', commentCount: 0, ...more });
const on = (more) => ({ feed: true, me: 'me', said: null, hearted: false, likes: 2, ...more });

test('one line, and which', () => {
  const peek = { text: 'Hi' }; const likedBy = { display_name: 'Rafi' };
  assert.equal(talkOf(post(), on()), 'nothing');
  assert.equal(talkOf(post({ likedBy }), on()), 'liked');
  assert.equal(talkOf(post({ likedBy }), on({ hearted: true })), 'first');
  assert.equal(talkOf(post({ commentCount: 3 }), on({ hearted: true })), 'nothing');
  assert.equal(talkOf(post({ peek, commentCount: 3 }), on({ hearted: true })), 'peek');
  assert.equal(talkOf(post({ peek, commentCount: 3 }), on({ said: 'Me too' })), 'yours');
  assert.equal(talkOf(post({ author_id: 'me' }), on({ hearted: true })), 'nothing');
  assert.equal(talkOf(post({ author: { is_bot: true } }), on({ hearted: true })), 'nothing');
  assert.equal(talkOf(post(), on({ feed: false, hearted: true, said: 'Me too' })), 'nothing');
});

test('each profile has its own', () => {
  noteTalk('me', 1, { hearted: true }); noteTalk('me', 1, { said: 'Me too' });
  assert.deepEqual(talkDone('me', 1), { hearted: true, said: 'Me too' });
  assert.deepEqual(talkDone('other', 1), {});
});
