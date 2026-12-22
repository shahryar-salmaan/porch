import test from 'node:test';
import assert from 'node:assert/strict';
import { chatInboxRows, shareInboxReads } from '../src/lib/chatInbox.js';

const chats = [
  { id: 1, kind: 'direct', request_state: 'open', unread: 0 },
  { id: 2, kind: 'group', request_state: 'open', unread: '3' },
  { id: 3, kind: 'direct', request_state: 'pending', unread: 2 },
  { id: 4, kind: 'group', request_state: 'open', unread: 0 },
  { id: 5, kind: 'direct', request_state: 'open', unread: 1 },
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

test('badge and inbox share only the same in-flight viewer and revision', async () => {
  let calls = 0;
  const load = shareInboxReads(async () => ++calls);
  const badge = load('account-a', 'profile-a', 1);
  assert.equal(load('account-a', 'profile-a', 1), badge);
  const differentProfile = load('account-a', 'profile-b', 1);
  const differentAccount = load('account-b', 'profile-a', 1);
  const newer = load('account-a', 'profile-a', 2);
  assert.deepEqual(await Promise.all([badge, differentProfile, differentAccount, newer]), [1, 2, 3, 4]);
  assert.equal(await load('account-a', 'profile-a', 1), 5);
});

test('manual refresh after a mutation does not reuse an older request', async () => {
  const resolvers = [];
  const load = shareInboxReads(() => new Promise(resolve => resolvers.push(resolve)));
  const old = load('account', 'profile', 1);
  const fresh = load('account', 'profile', 1, true);
  assert.notEqual(old, fresh);
  await Promise.resolve();
  resolvers[0]('old');
  await old;
  assert.equal(load('account', 'profile', 1), fresh);
  resolvers[1]('fresh');
  assert.equal(await fresh, 'fresh');
});

test('a failed inbox request does not stop a later retry', async () => {
  let calls = 0;
  const load = shareInboxReads(async () => {
    if (++calls === 1) throw new Error('offline');
    return 'restored';
  });
  await assert.rejects(load('account', 'profile', 1), /offline/);
  assert.equal(await load('account', 'profile', 1), 'restored');
});
