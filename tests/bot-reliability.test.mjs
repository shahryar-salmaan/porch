import { soundOf } from '../bot-kit/core/sound.js';
import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { EventEmitter } from 'node:events';
import { Bot } from '../bot-kit/core/bot.js';
import { Api } from '../bot-kit/core/api.js';
import { Context, pieces } from '../bot-kit/core/context.js';
import { Live } from '../bot-kit/core/live.js';
import { startClock } from '../bot-kit/commands/remind.js';
import weather from '../bot-kit/commands/weather.js';
import poll from '../bot-kit/commands/poll.js';
import post from '../bot-kit/commands/post.js';

const turn = () => new Promise(resolve => setImmediate(resolve));
const u = { type: 'message', chat: { id: 'c', kind: 'group' }, from: { id: 'p', username: 'demo' }, message: { id: 1, text: 'answer' } };
function kit(api = {}) {
  const b = new Bot(api, { prefix: '/', owners: ['demo'] }, { get: () => null, set: () => {} });
  b.me = { username: 'examplebot' };
  return b;
}
function replace(t, obj, name, value) {
  const old = obj[name];
  obj[name] = value;
  t.after(() => { obj[name] = old; });
}

test('B01 legacy reminder survives a failed send with a durable retry ID', async t => {
  let tick, saved, rows = [{ at: 0, chat: 'c', message: 1, what: 'sample' }];
  replace(t, global, 'setInterval', fn => { tick = fn; return 1; });
  const ids = [];
  const bot = kit({ send: async (chat, text, opts) => {
    ids.push(opts.once);
    if (ids.length === 1) throw Error('offline');
    return 7;
  } });
  bot.store = { get: () => rows, set: (_, v) => { rows = v; }, saveNow: () => { saved = structuredClone(rows); } };
  startClock(bot);
  await tick();
  assert.equal(rows.length, 1);
  assert.ok(ids[0] && saved[0].once === ids[0]);
  rows = saved;
  replace(t, Date, 'now', () => 4e12);
  await Promise.all([tick(), tick()]);
  assert.deepEqual(ids, [ids[0], ids[0]]);
  assert.deepEqual(saved, []);
  const sent = [];
  const api = transport(t, ({ body, finish }) => { sent.push(body.p_once); finish('7'); });
  await api.send('c', 'sample', { once: ids[0] });
  assert.deepEqual(sent, [ids[0]]);
});

test('B02 answer during send and cleanup on failure', async () => {
  const b = kit({ send: () => b.handle(u) });
  const ctx = new Context(b, u);
  const answer = ctx.ask('question');
  await turn();
  for (const finish of b.waiting.values()) finish(null);
  assert.equal((await answer)?.text, 'answer');
  b.api.send = async () => { throw Error('offline'); };
  await assert.rejects(ctx.ask('again'));
  assert.equal(b.waiting.size, 0);
});

function transport(t, respond) {
  replace(t, http, 'request', (url, options, done) => {
    const req = new EventEmitter();
    req.end = body => {
      const res = new EventEmitter();
      res.statusCode = 200;
      done(res);
      respond({ req, url, body: JSON.parse(body), agent: options.agent, finish(words) {
        res.emit('data', Buffer.from(words)); res.emit('end');
      } });
    };
    return req;
  });
  return new Api({ api: 'http://example.invalid' });
}
test('B03 reject malformed success without repeating posts', async t => {
  let attempts = 0;
  const api = transport(t, ({ finish }) => { attempts++; finish('{'); });
  await assert.rejects(api.call('post'));
  assert.equal(attempts, 1);
});
test('B18 one failed request leaves the shared pool intact', async t => {
  let destroyed = false;
  const api = transport(t, ({ req, agent }) => {
    agent.destroy = () => { destroyed = true; };
    req.emit('error', Error('reset'));
  });
  await assert.rejects(api.call('comment'));
  assert.equal(destroyed, false);
});
test('B05 rolling budget includes bootstrap and transport retries', async t => {
  let ms = 0;
  replace(t, Date, 'now', () => ms);
  replace(t, global, 'setTimeout', (fn, delay) => {
    if (delay !== 20000) { ms += delay; queueMicrotask(fn); }
  });
  const starts = [];
  const api = transport(t, ({ req, finish }) => {
    starts.push(ms);
    if (starts.length === 2) req.emit('error', Error('reset'));
    else finish('{"next":"0.0","updates":[]}');
  });
  for (let i = 0; i < 40; i++) await api.call('updates', i ? { after: '0.0' } : {});
  assert.equal(starts.length, 41);
  assert.ok(starts[40] >= 60000);
});

test('B04 concurrent group reads share one call and retry failures', async () => {
  let calls = 0;
  const b = kit({ call: async () => { if (++calls === 1) throw Error('offline'); return { members: [] }; } });
  await assert.rejects(b.chatInfo('c'));
  await Promise.all(Array.from({ length: 20 }, () => b.chatInfo('c')));
  assert.equal(calls, 2);
});
test('B30 join and leave invalidate even in-flight reads', async () => {
  let calls = 0, release;
  const b = kit({ call: async () => ++calls === 1 ? new Promise(r => { release = r; }) : calls });
  const first = b.chatInfo('c');
  await b.handle({ ...u, type: 'join' });
  const second = b.chatInfo('c');
  release(1); await first;
  assert.equal(await second, 2);
  assert.equal(await b.chatInfo('c'), 2);
  await b.handle({ ...u, type: 'leave' });
  assert.equal(await b.chatInfo('c'), 3);
});
test('B31 pins preserve the roster', async () => {
  let reads = 0;
  const ctx = new Context(kit({ call: async name => name === 'chat' && { members: ++reads } }), u);
  await ctx.members(); await ctx.group('pin'); await ctx.members(); await ctx.group('unpin');
  assert.equal(await ctx.members(), 1);
});
test('B08 complete characters and no whitespace tail', () => {
  const parts = pieces('a'.repeat(3999) + '🙂', 4000);
  assert.ok(parts.every(p => p.isWellFormed() && p.length <= 4000));
  assert.equal(pieces('a'.repeat(4000) + ' ', 4000).length, 1);
});
test('B09 reject oversized buffers and streamed photos before upload', async t => {
  const api = new Api({});
  let sent = 0;
  api.file = async () => { sent++; return { photo: 'fixture' }; };
  const bytes = Buffer.alloc(2097153); bytes.write('GIF');
  replace(t, global, 'fetch', async () => new Response(bytes));
  await assert.rejects(api.upload(bytes));
  await assert.rejects(api.upload('https://example.invalid/sample.gif'));
  assert.equal(sent, 0);
  await api.upload(bytes.subarray(1).fill(0).fill('GIF', 0, 3));
  assert.equal(sent, 1);
});
test('B11 weather service failure differs from missing city', async t => {
  replace(t, global, 'fetch', async () => Response.json({}, { status: 503 }));
  await assert.rejects(weather.run({ text: 'Example', typing() {}, reply() {} }));
});
test('B12 replace sockets and ignore late closes', t => {
  const sockets = [];
  replace(t, global, 'WebSocket', class { constructor() { sockets.push(this); } close() { this.closed = true; } });
  const live = new Live({ api: 'https://example.invalid' }, () => {});
  live.open('first'); live.open('second'); live.open('second');
  assert.equal(sockets.length, 2);
  assert.ok(sockets[0].closed);
  live.on = true; sockets[0].onclose?.();
  assert.equal(live.on, true);
});
test('B16 no partial poll and no dropped choices', async () => {
  let sends = 0, hints = 0;
  for (const text of ['x'.repeat(301) + '|a|b', 'q|a|A', 'q|' + 'x'.repeat(81) + '|b', 'q|0|1|2|3|4|5|6|7|8|9|10']) {
    await poll.run({ text, config: { prefix: '/' }, send() { sends++; }, reply() { hints++; } });
  }
  assert.deepEqual([sends, hints], [0, 4]);
});
test('B17 poll marker once even at 300 characters', async () => {
  const sent = [];
  const ctx = new Context(kit({ send: async (_, text) => sent.push(text) }), u);
  for (const prefix of ['', '📊 ']) await ctx.send(prefix + 'x'.repeat(300), { poll: ['a', 'b'] });
  assert.deepEqual(sent, Array(2).fill('📊 ' + 'x'.repeat(300)));
});
test('B20 public Porch media uses helper without changing other URLs', async () => {
  const api = new Api({ api: 'https://db.invalid', files: 'https://files.invalid' });
  assert.equal(await api.photoLink('https://db.invalid/storage/v1/object/public/photos/demo/a.png'), 'https://files.invalid/photos/demo/a.png');
  assert.equal(await api.photoLink('https://other.invalid/a.png'), 'https://other.invalid/a.png');
});
test('B22 malformed helper response never sends just the caption', async t => {
  const api = new Api({});
  let sent = 0;
  api.send = async () => sent++;
  replace(t, global, 'fetch', async () => new Response('{'));
  await assert.rejects(new Context(kit(api), u).send('sample', { photo: Buffer.from('GIF89a......') }));
  await assert.rejects(api.photoLink('chat-media/sample'));
  assert.equal(sent, 0);
});
test('B23 reuse photo links within one lookup only', async () => {
  let count = 0;
  const ctx = new Context(kit({ photoLink: async () => ++count }), { ...u, message: { photos: ['a','b','a'] } });
  assert.deepEqual(await ctx.photos(), [1,2,1]);
  assert.deepEqual(await ctx.photos(), [3,4,3]);
});

test('B10 cache turnover preserves active cooldowns', async () => {
  const b = kit({});
  for (let i = 0; i < 5001; i++) b.cooling.set(String(i), Date.now() + 10000);
  await b.use({ name: 'sample', run() {} }, new Context(b, u));
  assert.ok(b.cooling.has('0'));
});
test('B32 late failure leaves newer cooldown intact', async t => {
  let runs = 0, fail, now = 10000;
  replace(t, Date, 'now', () => now);
  const b = kit({ send: async () => 1, call: async () => {} });
  const run = () => b.use({ name: 'sample', run() {
    if (++runs === 1) return new Promise((_, reject) => { fail = reject; });
  } }, new Context(b, u));
  const first = run(); now += 4000;
  await run(); fail(Error('fixture')); await first; await run();
  assert.equal(runs, 2);
});
test('B33 confirmation failure does not repeat a successful post', async () => {
  let writes = 0;
  const b = kit({ post: async () => { writes++; }, call: async () => {}, send: async () => { throw Error('fixture'); } });
  const ctx = new Context(b, u, { text: 'sample' });
  await b.use(post, ctx); await b.use(post, ctx);
  assert.equal(writes, 1);
});
test('B34 word prefix overlapping a command', async () => {
  let text;
  const b = kit({});
  b.config.prefix = 'echo';
  b.commands.set('echo', { name: 'echo', run(ctx) { text = ctx.text; } });
  await b.handle({ ...u, message: { text: 'echo echo sample' } });
  assert.equal(text, 'sample');
});
test('B19 startup pause and transient error recover before ready', async t => {
  const waits = [], calls = [];
  replace(t, process, 'exit', () => { throw Error('early exit'); });
  replace(t, global, 'setTimeout', (fn, ms) => { waits.push(ms); queueMicrotask(fn); });
  const b = kit({ call: async name => {
    calls.push(name);
    if (calls.length === 1) throw Error('paused: fixture');
    if (calls.length === 3) throw Error('offline');
    return { username: 'demo', next: '0.0' };
  } });
  b.emit = async () => { throw Error('ready reached'); };
  await assert.rejects(b.run(), /ready reached/);
  assert.deepEqual(calls, ['get_me','get_me','updates','updates']);
  assert.deepEqual(waits, [600000,10000]);
});
test('B06 cap stalled handlers but let an answer through', async t => {
  let calls = 0, active = 0, peak = 0;
  const b = kit({ call: async name => {
    if (name === 'get_me') return { username: 'demo' };
    return { next: '1.1', more: true, updates: ++calls === 1 ? [] :
      [...Array.from({ length: 30 }, () => ({ ...u, message: { text: '/slow' } })), u] };
  } });
  let finish;
  const gate = new Promise(resolve => { finish = resolve; });
  b.commands.set('slow', { name: 'slow', cooldown: 0, async run() {
    peak = Math.max(peak, ++active); await gate; active--;
  } });
  const answer = b.waitFor('c', 'p', 2000);
  replace(t, global, 'setTimeout', () => { throw Error('end pass'); });
  await assert.rejects(b.run(), /end pass/);
  finish();
  assert.equal((await answer)?.text, 'answer');
  assert.ok(peak > 0 && peak <= 8);
});

test('a comment and a post have one mark for every try, so they arrive once', async t => {
  const marks = []; let n = 0;
  const s = http.createServer((q, r) => {
    let b = ''; q.on('data', d => { b += d; }); q.on('end', () => {
      marks.push(JSON.parse(b).p_once); n += 1;
      if (n % 2) return q.socket.destroy();   // it arrived, the answer didn't
      r.end('5');
    });
  });
  await new Promise(r => s.listen(0, r)); t.after(() => { s.closeAllConnections(); s.close(); });
  const api = new Api({ api: `http://127.0.0.1:${s.address().port}`, publicKey: 'p', key: 'k' });
  assert.equal(await api.comment(1, 'hi'), 5); assert.equal(await api.post('hi'), 5);
  assert.equal(marks.length, 4); assert.ok(marks[0] && marks[0] === marks[1] && marks[2] === marks[3] && marks[0] !== marks[2]);
});

/** Starts a bot whose updates answers come from [pages]; stops at its second look. */
async function begin(heard, pages) {
  const asked = []; const ran = []; const data = { _heard: heard };
  const api = { call: (name, args) => {
    if (name === 'get_me') return Promise.resolve({ id: 'b1', username: 'examplebot' });
    asked.push(args?.after ?? null); const got = pages.shift();
    return got ? Promise.resolve(got) : new Promise(() => {});
  } };
  const b = new Bot(api, { prefix: '/', owners: [] }, { get: k => data[k] ?? null, set: (k, v) => { data[k] = v; }, saveNow: () => {} });
  b.events.set('vote', [{ run: c => { ran.push([c.message.id, c.choices, c.poll.voters]); } }]);
  const { log } = console; console.log = () => {}; b.run(); await new Promise(r => { setTimeout(r, 900); }); console.log = log;
  return { asked, ran, data };
}
const vote = (id, ago) => ({ type: 'vote', at: new Date(Date.now() - ago).toISOString(), chat: { id: 'c', kind: 'group' }, from: { id: 'p', username: 'demo' }, message: { id, poll: { voters: 1, options: [] } }, choices: [0] });

test('after a short stop it goes on where it was, and leaves old things alone', async () => {
  const x = await begin({ bot: 'b1', next: '5.5' }, [{ next: '6.6', more: true, updates: [vote(1, 3600000)] }, { next: '7.7', more: false, updates: [vote(2, 3600000), vote(3, 1000)] }]);
  assert.deepEqual(x.asked, ['5.5', '6.6', '7.7']); assert.deepEqual(x.ran, [[3, [0], 1]]); assert.equal(x.data._heard.next, '7.7');
  const other = await begin({ bot: 'another', next: '5.5' }, [{ next: '1.1', updates: [] }]);
  assert.deepEqual(other.asked, [null, '1.1']); assert.deepEqual(other.data._heard, { bot: 'b1', next: '1.1' });
});

test('voice messages: kind, length and shape are read from the file, and bad ones are never sent', async () => {
  const wav = (seconds) => {
    const rate = 8000; const n = Math.round(rate * seconds); const b = Buffer.alloc(44 + n * 2);
    b.write('RIFF', 0); b.writeUInt32LE(36 + n * 2, 4); b.write('WAVEfmt ', 8); b.writeUInt32LE(16, 16); b.writeUInt16LE(1, 20); b.writeUInt16LE(1, 22);
    b.writeUInt32LE(rate, 24); b.writeUInt32LE(rate * 2, 28); b.writeUInt16LE(2, 32); b.writeUInt16LE(16, 34); b.write('data', 36); b.writeUInt32LE(n * 2, 40);
    for (let i = 0; i < n; i += 1) b.writeInt16LE(Math.round(Math.sin(i / 3) * (i < n / 2 ? 2000 : 20000)), 44 + i * 2);
    return b;
  };
  const sound = soundOf(wav(2));
  assert.equal(sound.type, 'audio/wav'); assert.equal(sound.ms, 2000); assert.match(sound.wave, /^[0-9a-f]{48}$/);
  assert.ok(parseInt(sound.wave[5], 16) < 6 && sound.wave[40] === 'f');
  const frame = Buffer.alloc(417); frame.set([0xff, 0xfb, 0x90, 0xc0]);   // 128 kbit/s, 44.1 kHz, one channel
  const mp3 = soundOf(Buffer.concat(Array(100).fill(frame)));
  assert.equal(mp3.type, 'audio/mpeg'); assert.equal(mp3.ms, 2612);
  for (const no of ['OggS and more', 'GIF89a......', '', 'RIFF....WAVE']) assert.equal(soundOf(Buffer.from(no)), null);

  const api = new Api({}); const calls = [];
  api.file = async (path, _, type) => { calls.push([path, type]); return { voice: 'chat-media/v.wav' }; };
  api.call = async (name, a) => { calls.push([name, a.voice, a.ms, a.reply_to]); return 5; };
  api.send = async (_, text, more) => { calls.push(['send', text, more.replyTo]); return 4; };
  await new Context(kit(api), u).send('Listen', { voice: wav(1) });
  assert.deepEqual(calls, [['send', 'Listen', undefined], ['voice?chat=' + u.chat.id, 'audio/wav'], ['voice', 'chat-media/v.wav', 1000, undefined]]);
  calls.length = 0;
  await assert.rejects(api.sendVoice('c', wav(62)), /a minute/); await assert.rejects(api.sendVoice('c', Buffer.alloc(1024 * 1024 + 1)), /1 MB/);
  await assert.rejects(api.sendVoice('c', Buffer.from('OggS')), /only m4a/); await assert.rejects(new Context(kit(api), u).send('', { voice: wav(1), photo: 'x' }), /alone/);
  assert.deepEqual(calls, []);
});
