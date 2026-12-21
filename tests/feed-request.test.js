import test from 'node:test';
import assert from 'node:assert/strict';
import { requestFeedRows } from '../src/lib/feed-request.js';

test('does not retry the feed during a database connection error', async () => {
  const error = { code: 'PGRST002', message: 'Cannot query the database for the schema cache' };
  let calls = 0;
  const client = { rpc() {
    calls++;
    return { abortSignal: async () => ({ error }) };
  } };

  await assert.rejects(requestFeedRows(client, { p_limit: 20 }, 0), (failure) => failure === error);
  assert.equal(calls, 1);
});

test('uses the original deadline when retrying a legacy feed signature', async () => {
  const requests = [];
  const signals = [];
  const client = { rpc(name, args) {
    requests.push([name, args]);
    return { abortSignal: async (signal) => {
      signals.push(signal);
      return signals.length < 3 ? { error: { code: 'PGRST202' } } : { data: [{ id: 1 }] };
    } };
  } };

  assert.deepEqual(await requestFeedRows(client, { p_limit: 20 }, 20), [{ id: 1 }]);
  assert.deepEqual(requests, [
    ['feed_posts_with_photos', { p_limit: 20, p_offset: 20 }],
    ['feed_posts', { p_limit: 20, p_offset: 20 }],
    ['feed_posts', { p_limit: 20 }],
  ]);
  assert.equal(signals[0], signals[1]);
  assert.equal(signals[0], signals[2]);
});

test('cancels a stalled feed read and returns the timeout error', async () => {
  const client = { rpc() {
    return { abortSignal: (signal) => new Promise((_, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true });
    }) };
  } };

  await assert.rejects(requestFeedRows(client, { p_limit: 20 }, 0, 10), /porch_feed_timeout/);
});
