import test from 'node:test';
import assert from 'node:assert/strict';
import { chatInboxRows } from '../src/lib/chatInbox.js';

const chats = [
  { id: 1, kind: 'direct', request_state: 'open', unread: 0 },
  { id: 2, kind: 'group', request_state: 'open', unread: '3' },
  { id: 3, kind: 'direct', request_state: 'pending', unread: 2 },
  { id: 4, kind: 'group', request_state: 'open', unread: 0 },
  { id: 5, kind: 'direct', request_state: 'open', unread: 1 },
  { id: 6, kind: 'direct', request_state: 'declined', unread: 1 },
];
const ids = (inbox, filter) => chatInboxRows(chats, inbox, filter).map(({ id }) => id);

test('main filters keep server order and never include pending requests', () => {
  assert.deepEqual(ids('main', 'all'), [1, 2, 4, 5]);
  assert.deepEqual(ids('main', 'unread'), [2, 5]);
  assert.deepEqual(ids('main', 'groups'), [2, 4]);
});

test('requests and ignored are independent of the main filter', () => {
  assert.deepEqual(ids('requests', 'groups'), [3]);
  assert.deepEqual(chatInboxRows([chats[0]], 'ignored', 'unread'), [chats[0]]);
});

test('loading is different from an empty inbox or filtered result', () => {
  assert.equal(chatInboxRows(null, 'main'), null);
  assert.deepEqual(chatInboxRows([chats[2]], 'main'), []);
  assert.deepEqual(chatInboxRows([], 'ignored'), []);
});
