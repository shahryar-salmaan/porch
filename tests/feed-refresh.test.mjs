import test from 'node:test';
import assert from 'node:assert/strict';
import { changesFeed, hasNewerPost, inFilter, LIVE_CHAT_LIMIT } from '../src/lib/feedRefresh.js';

const id = (n) => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`;

test('friendship changes refresh the home feed', () => {
  assert.equal(changesFeed('friendships'), true);
});

test('other live events do not request the home feed', () => {
  for (const table of ['notifications', 'messages', 'chats', 'chat_members', 'message_reactions', 'presence']) {
    assert.equal(changesFeed(table), false, table);
  }
});

test('chat filters list each chat once and stay within the Supabase limit', () => {
  assert.equal(inFilter('chat_id', [id(1), id(2), id(1)]), `chat_id=in.(${id(1)},${id(2)})`);
  const many = Array.from({ length: 150 }, (_, i) => id(i));
  assert.equal(inFilter('id', many).split(',').length, LIVE_CHAT_LIMIT);
});

test('chat filters ignore anything that is not a chat id', () => {
  assert.equal(inFilter('chat_id', []), null);
  assert.equal(inFilter('chat_id', null), null);
  assert.equal(inFilter('chat_id', ['x),y', 5]), null);
});

test('a newer post is noticed only after the first check', () => {
  assert.equal(hasNewerPost(NaN, 10), false);
  assert.equal(hasNewerPost(10, 10), false);
  assert.equal(hasNewerPost(10, 9), false);
  assert.equal(hasNewerPost(10, 11), true);
});
