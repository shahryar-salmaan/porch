import test from 'node:test';
import assert from 'node:assert/strict';
import { changesFeed } from '../src/lib/feedRefresh.js';

test('post, engagement and visibility events refresh the home feed', () => {
  for (const table of ['posts', 'likes', 'reposts', 'comments', 'profiles', 'friendships', 'follows']) {
    assert.equal(changesFeed(table), true, table);
  }
});

test('unrelated live events do not request the home feed', () => {
  for (const table of ['notifications', 'notes', 'stories', 'messages', 'chats', 'chat_members', 'presence']) {
    assert.equal(changesFeed(table), false, table);
  }
});
