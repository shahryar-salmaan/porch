import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { inflateRawSync } from 'node:zlib';
import { Bot } from '../bot-kit/core/bot.js';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import { Api, kindOf } from '../bot-kit/core/api.js';
import { Store } from '../bot-kit/core/store.js';
import { line } from '../bot-kit/core/log.js';
import { pieces } from '../bot-kit/core/context.js';
import { crc, page, zip } from '../tools/bot-pages.mjs';

const BOB = { id: 'b', username: 'bob', name: 'Bob' }; const SAM = { id: 's', username: 'sam', name: 'Sam' };
function kit(config = {}) {
  const said = []; const memory = {}; let n = 0;
  const api = {
    send: async (chat, text, more) => { said.push([text, more.replyTo, more.poll]); n += 1; return n; },
    call: async (name, args) => { if (name === 'chat') return { members: [{ ...BOB, admin: true }, { ...SAM, admin: false }] }; said.push([name, args]); return 1; },
    upload: async () => 'chat-media/x',
  };
  const store = { get: (k, u) => memory[k] ?? u, set: (k, v) => { memory[k] = v; return v; } };
  const bot = new Bot(api, { prefix: '/', owners: ['bob'], ...config }, store); bot.me = { username: 'kitbot' };
  const add = (c) => { bot.all.push(c); bot.commands.set(c.name, c); };
  const hear = (text, { from = SAM, kind = 'group', forMe = false } = {}) => bot.handle({ type: 'message', for_me: forMe, from, chat: { id: 'c', kind, name: 'Adda' }, message: { id: 7, text, photos: [] } });
  return { bot, said, add, hear };
}

test('every command and event that comes with the kit loads', async () => {
  const { bot } = kit(); const wrong = []; const { log, error } = console; console.log = () => {}; console.error = (m) => wrong.push(m);
  await bot.load(new URL('../bot-kit/', import.meta.url)); console.log = log; console.error = error;
  assert.deepEqual(wrong, []); assert.equal(bot.all.length, 16); assert.ok(bot.events.has('talk') && bot.events.has('join'));
});

test('a command by its sign, or by name when the bot is spoken to', async () => {
  const { said, add, hear } = kit(); add({ name: 'echo', cooldown: 0, run: (c) => c.reply(`[${c.text}] ${c.args.length}`) });
  await hear('/echo two  words'); await hear('echo not for it'); await hear('hey @kitbot'); await hear('@KitBot echo hi', { forMe: true }); await hear('@kitbot2 echo hi', { forMe: true });
  assert.deepEqual(said.map((x) => x[0]), ['[two words] 2', '[hi] 1']);
  assert.equal(said[0][1], 7, 'it quotes the message');
});

test('who may use it, and how often', async () => {
  const { said, add, hear } = kit(); let ran = 0;
  add({ name: 'kick', who: 'group admin', cooldown: 60, run: () => { ran += 1; } }); add({ name: 'off', who: 'bot owner', cooldown: 0, run: () => { ran += 1; } });
  await hear('/kick'); await hear('/off'); assert.equal(ran, 0);
  await hear('/kick', { from: BOB }); await hear('/off', { from: BOB }); assert.equal(ran, 2);
  await hear('/kick', { from: BOB }); assert.equal(ran, 2); assert.equal(said.at(-1)[1].emoji, '⏳');
});

test('several owners, and roles of your own', async () => {
  const { bot, add, hear } = kit(); let ran = 0;
  bot.config.roles = { helper: ['sam'] };
  add({ name: 'tidy', who: 'helper', cooldown: 0, run: () => { ran += 1; } }); add({ name: 'vip', who: 'vip', cooldown: 0, run: () => { ran += 10; } });
  await hear('/tidy'); assert.equal(ran, 1); await hear('/tidy', { from: BOB }); assert.equal(ran, 2);
  await hear('/vip'); assert.equal(ran, 2);
});

test('a question waits for that person, and a mistake stays on the screen', async () => {
  const { said, add, hear } = kit(); const { error } = console; console.error = () => {};
  add({ name: 'city', cooldown: 0, run: async (c) => { const a = await c.ask('Which?'); await c.send(`So ${a.text}`); } });
  add({ name: 'bad', cooldown: 0, run: () => { throw new Error('secret path /home/me'); } });
  const run = hear('/city'); await new Promise((r) => { setTimeout(r, 5); });
  await hear('Rome', { from: BOB }); await hear('Dhaka'); await run;
  assert.deepEqual(said.map((x) => x[0]), ['Which?', 'So Dhaka']);
  await hear('/bad'); console.error = error; assert.equal(said.at(-1)[0], 'Something went wrong with that.');
});

test('the examples in the guide load', async () => {
  const guide = fs.readFileSync(new URL('../bot-kit/README.md', import.meta.url), 'utf8');
  const all = [...(guide + fs.readFileSync(new URL('../bot-kit/AI.md', import.meta.url), 'utf8')).matchAll(/```js\n([\s\S]*?)```/g)].map((m) => m[1]);
  assert.ok(all.length >= 9);
  for (const code of all) {
    const { default: it } = await import(`data:text/javascript,${encodeURIComponent(code)}`);
    assert.ok(typeof it.run === 'function' && (it.name || it.on) && (!it.takes || it.about), code.slice(0, 80));
  }
});

test('an event that says true is the last one', async () => {
  const { bot, hear } = kit(); const ran = [];
  bot.events.set('message', [{ run: () => { ran.push(1); return true; } }, { run: () => ran.push(2) }]); bot.events.set('talk', [{ run: () => ran.push(3) }]);
  await hear('@kitbot good morning', { forMe: true }); assert.deepEqual(ran, [1]);
});

test('long words are cut at a space, pictures are known by how they begin', () => {
  assert.deepEqual(pieces('aaaa bbbb cccc', 10), ['aaaa bbbb', 'cccc']); assert.deepEqual(pieces('', 10), ['']);
  assert.equal(kindOf(Buffer.from('GIF89a......')), 'image/gif'); assert.equal(kindOf(Buffer.from('<html>.......')), null);
});

test('the guide and the kit for the website', () => {
  const file = Buffer.from('hello hello hello'); const z = zip([{ name: 'a.txt', bytes: file }]);
  assert.equal(crc(Buffer.from('123456789')), 0xcbf43926);
  assert.equal(inflateRawSync(z.subarray(30 + 5, 30 + 5 + z.readUInt32LE(18))).toString(), 'hello hello hello');
  const guide = fs.readFileSync(new URL('../bot-kit/README.md', import.meta.url), 'utf8'); const html = page(guide);
  assert.ok(page(fs.readFileSync(new URL('../bot-kit/API.md', import.meta.url), 'utf8')).includes('>Porch Bot API</h1>') && html.includes('>Make a bot for Porch</h1>') && html.includes('class="copy">Copy</button><pre><code>cd ~/porch-bot &amp;&amp; npm start</code></pre>') && !html.includes('**'));
  // people who make bots only use Porch: nothing here points to where its code is
  for (const f of fs.readdirSync(new URL('../bot-kit/', import.meta.url), { recursive: true }).filter((x) => /\.(js|md|json)$/.test(x))) {
    assert.ok(!/github|porchbot_[0-9a-f]{20}/i.test(fs.readFileSync(new URL(`../bot-kit/${f}`, import.meta.url), 'utf8')), f);
  }
});

test('the connection stays open between answers, and a dead one is replaced', async () => {
  let lines = 0; let cut = false; const socks = new Set();
  const s = http.createServer((q, r) => {
    q.resume(); if (cut) { cut = false; q.socket.destroy(); return; }
    q.on('end', () => { r.statusCode = q.url.endsWith('bot_bad') ? 400 : 200; r.end(q.url.endsWith('bot_bad') ? '{"message":"not_allowed"}' : '{"ok":true}'); });
  });
  s.keepAliveTimeout = 60000; s.on('connection', (k) => { lines += 1; socks.add(k); });
  await new Promise((r) => { s.listen(0, r); });
  const api = new Api({ api: `http://127.0.0.1:${s.address().port}`, publicKey: 'p', key: 'k' });
  await api.call('get_me'); await new Promise((r) => { setTimeout(r, 5000); }); assert.deepEqual(await api.call('updates'), { ok: true });
  assert.equal(lines, 1, 'the same one after five quiet seconds');
  await assert.rejects(api.call('bad'), /not_allowed/);
  cut = true; assert.deepEqual(await api.call('updates'), { ok: true }); assert.equal(lines, 2);
  for (const k of socks) k.destroy(); s.close();
});

test('it remembers in a folder with a space in its name, and logs no words', () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'my bot ')); const file = pathToFileURL(path.join(dir, 'data.json'));
  const a = new Store(file); a.set('x', 5); a.saveNow(); assert.equal(new Store(file).get('x'), 5); fs.rmSync(dir, { recursive: true });
  assert.equal(line({ from: SAM, chat: { kind: 'group', name: 'Tea' }, message: { text: 'secret' } }, '/ping'), '@sam in Tea: /ping');
});
