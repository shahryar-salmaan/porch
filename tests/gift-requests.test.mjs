import test from 'node:test';
import assert from 'node:assert/strict';
import { giftFriends, matchFriends, resultOf } from '../src/lib/giftRequests.js';

test('empty friend list makes no profile request', async () => {
  assert.deepEqual(await giftFriends([], assert.fail, new AbortController().signal), []);
});

test('large lists use short requests and sort across batches without bots', async () => {
  const calls = [];
  const ids = Array.from({ length: 1000 }, (_, i) => i);
  const rows = await giftFriends(ids, async part => {
    calls.push(part);
    return { data: part.map(id => ({ id, is_bot: id === 0, display_name: String(1000 - id).padStart(4, '0') })) };
  }, new AbortController().signal);
  assert.deepEqual(calls.flat(), ids);
  assert.ok(calls.every(part => part.length <= 80));
  assert.equal(rows.length, 999);
  assert.equal(rows[0].id, 999);
  assert.equal(rows.at(-1).id, 1);
});

test('later batch error is an error, not an empty or partial list', async () => {
  const ids = Array.from({ length: 81 }, (_, i) => i);
  const read = async part => part[0] === 0 ? { data: [{ id: 'a' }] } : { error: Error('offline') };
  await assert.rejects(giftFriends(ids, read, new AbortController().signal), /offline/);
});

test('leaving the picker stops further batches and discards late results', async () => {
  const controller = new AbortController();
  let calls = 0;
  const result = await giftFriends(Array(160).fill('a'), async () => {
    calls++;
    controller.abort();
    return { data: [{ id: 'a' }] };
  }, controller.signal);
  assert.equal(result, null);
  assert.equal(calls, 1);
});

test('search checks names and optional usernames before capping results', () => {
  const people = Array.from({ length: 120 }, () => ({ display_name: 'Ari' }));
  people.push({ display_name: 'Sam', username: 'Moon' });
  assert.equal(matchFriends(people, 'moon')[0].display_name, 'Sam');
  assert.equal(matchFriends(people, 'ari').length, 100);
  assert.deepEqual(matchFriends(people, 'no-such-person'), []);
});

test('failed actions return an error without retrying or losing server errors', async () => {
  let calls = 0;
  const offline = Error('offline');
  assert.deepEqual(await resultOf(async () => { calls++; throw offline; }), { data: null, error: offline });
  assert.equal(calls, 1);
  const failure = { error: { message: 'shop_price_changed' } };
  assert.equal(await resultOf(() => failure), failure);
  assert.deepEqual(await resultOf(async () => ({ data: null, error: null })), { data: null, error: null });
});
