import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { stripTypeScriptTypes } from 'node:module';
import vm from 'node:vm';

// Exercise the handler without booting the edge runtime or contacting Firebase.
const source = readFileSync(new URL('../functions/push/index.ts', import.meta.url), 'utf8');
const script = new vm.Script(stripTypeScriptTypes(source.slice(source.indexOf('type Row'), source.indexOf('/** Rings'))) + '\nonMessage');
function fixture({ fail, expireDuringRefresh, many = false } = {}) {
  let now = 0, active = 0;
  const stats = { reads: 0, refreshes: 0, peak: 0, sent: [], errors: [] };
  const people = Array.from({ length: 9 }, (_, i) => ({ id: String(i), phones: [String(i)] }));
  if (many) people.splice(0, 9, { id: 'one', phones: people.flatMap(p => p.phones) });
  people.push({ id: 'off', phones: ['off'], prefs: { push_enabled: false } },
    { id: 'mention', phones: ['mention'], mentioned: true, prefs: { group_messages: false, mentions: true } });
  const handle = script.runInNewContext({
    TextEncoder, btoa, atob, URLSearchParams, AbortSignal, Date: { now: () => now, parse: Date.parse },
    console: { log() {}, error: (...args) => stats.errors.push(args.join(' ')) },
    Deno: { env: { get: () => JSON.stringify({ private_key: '' }) } },
    crypto: { subtle: { importKey: async () => null, sign: async () => new ArrayBuffer(0) } },
    db: { rpc: async name => {
      assert.equal(name, 'push_message_facts');
      stats.reads++;
      return { data: { chat: { kind: 'group', id: 'room' }, sender: { id: 'demo' }, people } };
    } },
    fetch: async (url, options) => {
      if (url.includes('oauth2')) {
        stats.refreshes++;
        if (expireDuringRefresh) now = 3000;
        return Response.json({ expires_in: 3600, access_token: 'fixture' });
      }
      const { message } = JSON.parse(options.body);
      stats.sent.push(message);
      stats.peak = Math.max(stats.peak, ++active);
      await new Promise(resolve => setImmediate(resolve));
      active--;
      if (fail && message.token === '1') throw Error('private detail');
      if (fail && message.token === '2') return new Response('private detail', { status: 500 });
      return new Response();
    },
  });
  return { stats, send: extra => handle({ sender_id: 'demo', id: 1, body: 'sample', ...extra }) };
}

test('B13 one broken device does not interrupt others or expose details', async () => {
  const { stats, send } = fixture({ fail: true });
  await send();
  assert.equal(stats.reads, 1);
  assert.deepEqual(stats.sent.map(m => m.token).sort(), [...'012345678', 'mention']);
  assert.doesNotMatch(stats.errors.join(' '), /private detail/);
});
test('B14 bounded concurrency across recipients and devices, one cold refresh', async () => {
  for (const many of [true, false]) {
    const { stats, send } = fixture({ many });
    await send();
    assert.equal(stats.refreshes, 1);
    assert.ok(stats.peak > 1 && stats.peak <= 4);
  }
});
test('B14 recheck expiry after authentication and keep disappearing text hidden', async () => {
  for (const expireDuringRefresh of [true, false]) {
    const { stats, send } = fixture({ expireDuringRefresh });
    await send({ expires_at: new Date(2500).toISOString() });
    assert.equal(stats.sent.length, expireDuringRefresh ? 0 : 10);
    for (const m of stats.sent) assert.equal(m.data.body, 'Sent a disappearing message');
  }
});
test('B15 preview never splits emoji', async () => {
  const { stats, send } = fixture();
  await send({ body: 'a'.repeat(138) + '🙂x' });
  assert.equal(stats.sent[0].data.body, 'a'.repeat(138) + '…');
});
