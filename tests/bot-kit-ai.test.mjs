// The AI of the bot kit, with a pretend AI service.
import test from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import { Bot } from '../bot-kit/core/bot.js';
import { plain } from '../bot-kit/core/ai.js';

const SAM = { id: 's', username: 'sam', name: 'Sam' }; const BOSS = { id: 'b', username: 'boss', name: 'Boss' };
async function start(answers, ai = {}) {
  const asked = []; const did = []; const memory = {};
  const s = http.createServer((q, r) => { let b = ''; q.on('data', (d) => { b += d; }); q.on('end', () => {
    asked.push({ ...JSON.parse(b), auth: q.headers.authorization }); const a = answers.length > 1 ? answers.shift() : answers[0];
    r.statusCode = a.status || 200; r.end(JSON.stringify({ choices: [{ message: typeof a === 'string' ? { content: a } : a }] })); }); });
  await new Promise((ok) => { s.listen(0, ok); });
  const api = { send: async (c, t, m) => { did.push(['send', t, m.replyTo]); return 1; }, comment: async (p, t) => { did.push(['comment', t]); return 1; }, call: async (n, a) => { if (n === 'react') did.push(['react', a.emoji]); return n === 'chat' ? { members: [] } : 1; } };
  const store = { get: (k, u = null) => memory[k] ?? u, set: (k, v) => { if (v == null) delete memory[k]; else memory[k] = v; return v; } };
  const bot = new Bot(api, { prefix: '/', owners: ['boss'], roles: {}, ai: { url: `http://127.0.0.1:${s.address().port}/`, key: 'k', model: 'm', about: 'You are Mimi.', waits: 0.05, remembers: 20, perPerson: 40, perDay: 400, hearsGroup: false, more: { x: 1 }, ...ai } }, store);
  bot.me = { username: 'mimi_bot' };
  const { log } = console; console.log = () => {}; await bot.load(new URL('../bot-kit/', import.meta.url)); console.log = log;
  bot.config.logs = false;
  const say = (text, { from = SAM, kind = 'direct', forMe = true, quoted } = {}) => bot.handle({ type: 'message', for_me: forMe, from, chat: { id: kind === 'direct' ? `d${from.id}` : 'g', kind, name: 'Adda' }, message: { id: 7, text, photos: [], reply_to: quoted } });
  return { bot, asked, did, memory, say, end: () => { s.closeAllConnections(); s.close(); } };
}

test('it answers, and knows what was said before', async () => {
  const t = await start(['Hi **Sam**!', 'You said tea.']);
  await t.say('I like tea'); await t.say('what did I say?'); t.end();
  assert.deepEqual(t.did, [['send', 'Hi Sam!', undefined], ['send', 'You said tea.', undefined]]);
  const [a, b] = t.asked; assert.equal(a.auth, 'Bearer k'); assert.equal(a.x, 1); assert.ok(a.messages[0].content.startsWith('You are Mimi.'));
  assert.deepEqual(b.messages.slice(1).map((m) => [m.role, m.content]), [['user', 'Sam: I like tea'], ['assistant', 'Hi Sam!'], ['user', 'Sam: what did I say?']]);
});

test('several messages in a row get one answer, with all of them', async () => {
  const t = await start(['Ok!']);
  await Promise.all([t.say('so yesterday'), t.say('I went to Sylhet')]); t.end();
  assert.equal(t.asked.length, 1); assert.equal(t.asked[0].messages[1].content, 'Sam: so yesterday\nSam: I went to Sylhet'); assert.equal(t.did.length, 1);
});

test('an emoji alone, or nothing', async () => {
  const t = await start(['REACT 😂', 'SKIP', 'REACT 👍 Nice one']);
  await t.say('haha'); await t.say('ok'); await t.say('look'); t.end();
  assert.deepEqual(t.did, [['react', '😂'], ['react', '👍'], ['send', 'Nice one', undefined]]);
});

test('tools: what the person may use, and what they give back', async () => {
  const call = (name, args) => ({ content: null, tool_calls: [{ id: '1', type: 'function', function: { name, arguments: JSON.stringify(args) } }] });
  const t = await start([call('remember', { fact: 'likes tea' }), 'I will remember!', call('secret', {}), 'No.', 'Hello', 'Hi', 'Hey']);
  t.bot.tools.push({ name: 'secret', about: 'x', who: 'bot owner', run: () => { throw new Error('must not run'); } });
  await t.say('I like tea, remember it');
  assert.deepEqual(t.memory['facts:s'], ['likes tea']); assert.equal(t.asked[1].messages.at(-1).content, 'Remembered.');
  await t.say('use secret'); assert.equal(t.asked[3].messages.at(-1).content, 'There is no such tool.'); assert.ok(t.asked[2].messages[0].content.includes('- likes tea'));
  const names = (n) => t.asked[n].tools.map((x) => x.function.name);
  assert.ok(!names(2).includes('secret'));
  await t.say('hi', { from: BOSS }); assert.ok(names(4).includes('secret'));
  await t.say('hi', { from: BOSS, kind: 'group' }); assert.ok(!names(5).includes('secret') && !names(5).includes('remember'), 'in a group nobody gets the owner\'s tools');
  await t.say('hi', { kind: 'group' }); t.end(); assert.ok(!t.asked[6].messages[0].content.includes('likes tea'), 'what somebody told it alone is not told in a group');
});

test('enough for today is said once; the owner goes on', async () => {
  const t = await start(['Hi'], { perPerson: 1 });
  for (let i = 0; i < 4; i += 1) await t.say('hi');
  await t.say('hi', { from: BOSS }); await t.say('hi', { from: BOSS }); t.end();
  assert.equal(t.asked.length, 3); assert.equal(t.did.filter((d) => /enough/.test(d[1])).length, 1);
});

test('what a group said before, only when it is switched on', async () => {
  for (const hearsGroup of [false, true]) {
    const t = await start(['Yes'], { hearsGroup });
    await t.say('picnic on Friday?', { kind: 'group', forMe: false }); await t.say('what is the plan?', { kind: 'group', from: BOSS }); t.end();
    assert.equal(t.asked[0].messages[1].content.includes('picnic'), hearsGroup); assert.equal(t.did[0][2], 7, 'in a group it quotes');
  }
});

test('a wrong key says what to look at, and nothing in the chat', async () => {
  const t = await start([{ status: 401 }]); const { error } = console; const wrong = []; console.error = (m) => wrong.push(m);
  await t.say('hi'); console.error = error; t.end();
  assert.match(wrong.join(), /is the key right/); assert.deepEqual(t.did, []); assert.equal(t.asked.length, 1);
});

test('plain words', () => { assert.equal(plain('<think>hm</think># Hi\n- **a** [x](https://y.z) `c`'), 'Hi\n• a x: https://y.z c'); });
