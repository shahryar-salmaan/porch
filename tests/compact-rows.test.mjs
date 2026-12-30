import test from 'node:test';
import assert from 'node:assert/strict';
import { PostgrestClient } from '@supabase/postgrest-js';
import { compactRows } from '../src/lib/compactRows.js';

function fakeServer(firstError) {
  const calls = [];
  const client = new PostgrestClient('https://example.invalid', {
    fetch: async (url, init) => {
      calls.push({ url: String(url), accept: new Headers(init.headers).get('accept') });
      if (firstError && calls.length === 1) return Response.json({ code: firstError }, { status: 400 });
      return Response.json([{ id: 17, body: 'Hello', forwarded: false }]);
    },
  });
  return { calls, query: () => client.from('messages').select('*').eq('chat_id', 'a').gt('id', 16).limit(60) };
}

test('request sparse rows on the first read and keep false values', async () => {
  const { calls, query } = fakeServer();
  const { data } = await compactRows(query);
  assert.equal(calls.length, 1);
  assert.match(calls[0].accept, /nulls=stripped/);
  assert.equal(data[0].forwarded, false);
});

test('only an unsupported media type retries, keeping every chat filter', async () => {
  const { calls, query } = fakeServer('PGRST107');
  assert.equal((await compactRows(query)).data[0].id, 17);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].url, calls[0].url);
  assert.equal(calls[1].accept?.includes('stripped') ?? false, false);
  const denied = fakeServer('42501');
  assert.equal((await compactRows(denied.query)).error.code, '42501');
  assert.equal(denied.calls.length, 1);
});
