// Loads the commands and events, listens to Porch, and gives each thing to the right one.
import fs from 'node:fs/promises';
import { Ai } from './ai.js';
import { PorchError, sleep } from './api.js';
import { Context } from './context.js';
import { Live } from './live.js';
import { line, log } from './log.js';
import { Store } from './store.js';

const SAID = { reaction: 'reacted', join: 'came in', leave: 'left', added: 'added the bot', follow: 'follows the bot now', vote: 'voted' };
const AWAY_MS = 10 * 60000;   // after a stop shorter than this the bot still answers what came meanwhile
const WHO = ['everyone', 'group admin', 'bot owner'];

export class Bot {
  constructor(api, config, store = new Store()) {
    Object.assign(this, { api, config, store, me: null, all: [], tools: [], commands: new Map(), events: new Map(), chats: new Map(), waiting: new Map(), cooling: new Map() });
    this.started = Date.now();
    this.ai = new Ai(this);
  }

  // ---------------------------------------------------------------- commands and events are files
  async load(root = new URL('../', import.meta.url)) {
    for (const file of await this.#files(new URL('commands/', root))) {
      const c = await this.#read(file); if (!c) continue;
      if (!c.name || typeof c.run !== 'function') { console.error(`⚠️  ${file.pathname}: a command needs a name and run()`); continue; }
      const known = [...WHO, ...Object.keys(this.config.roles || {})];
      if (c.who && !known.includes(c.who)) { console.error(`⚠️  ${c.name}: "who" is one of: ${known.join(', ')}. Roles of your own go in config.json`); continue; }
      this.all.push(c);
      for (const n of [c.name, ...(c.aliases || [])]) {
        if (this.commands.has(n.toLowerCase())) console.error(`⚠️  two commands are called "${n}"`);
        this.commands.set(n.toLowerCase(), c);
      }
    }
    for (const file of await this.#files(new URL('events/', root))) {
      const e = await this.#read(file); if (!e) continue;
      for (const on of [e.on].flat()) this.events.set(on, [...(this.events.get(on) || []), e]);
    }
    for (const file of await this.#files(new URL('tools/', root))) {   // what the AI can do
      const t = await this.#read(file); if (!t) continue;
      if (!/^[a-zA-Z0-9_]{1,60}$/.test(t.name || '') || !t.about || typeof t.run !== 'function') { console.error(`⚠️  ${file.pathname}: a tool needs a name (letters only), about and run()`); continue; }
      if (t.who && !['everyone', 'bot owner', ...Object.keys(this.config.roles || {})].includes(t.who)) { console.error(`⚠️  ${t.name}: "who" is 'everyone', 'bot owner' or a role from config.json`); continue; }
      this.tools.push(t);
    }
    console.log(`${this.all.length} commands ready.${this.ai.ready ? ` The AI is on, with ${this.tools.length} tools.` : ''}`);
  }

  async #files(folder) {
    const out = [];
    for (const f of await fs.readdir(folder, { withFileTypes: true }).catch(() => [])) {
      if (f.isDirectory()) out.push(...await this.#files(new URL(`${f.name}/`, folder)));
      else if (/\.m?js$/.test(f.name)) out.push(new URL(encodeURIComponent(f.name), folder));
    }
    return out.sort((a, b) => (a.pathname < b.pathname ? -1 : 1));
  }

  async #read(file) {
    try { return (await import(file.href)).default; } catch (e) { console.error(`⚠️  ${file.pathname} has a mistake, so it is left out: ${e.message}`); return null; }
  }

  // ---------------------------------------------------------------- listening
  async #recover(e) {
    if (/invalid bot key|banned/.test(e.message)) {
      console.error(`⚠️  Porch says: ${e.message}. Is the key right? (npm run setup)`);
      process.exit(1);
    }
    const paused = /^(paused|enough)/.test(e.message);
    console.error(`⚠️  ${e.message}. ${paused ? 'Looking again in ten minutes.' : 'Trying again.'}`);
    await sleep(paused ? 600000 : 10000);
  }

  async #start(name) {
    for (;;) {
      try {
        const result = await this.api.call(name);
        if (!(name === 'get_me' ? result?.username : result?.next)) throw new Error('Incomplete startup response');
        return result;
      }
      catch (e) { await this.#recover(e); }
    }
  }

  async run() {
    this.me = await this.#start('get_me');
    let { next, live: channel } = await this.#begin();
    let wake = () => {}; let news = false;
    const live = new Live(this.api, () => { news = true; wake(); });
    live.open(channel);
    await this.emit('ready', { bot: this, api: this.api, store: this.store, config: this.config, type: 'ready' });
    console.log(`@${this.me.username} is running. Write to it in Porch! (Ctrl+C stops it)`);
    if (typeof WebSocket === 'undefined') console.log(`⚠️  Your Node.js is old (${process.version}), so answers can take up to 15 seconds. Get version 22 or newer.`);
    this.#drain();
    for (let quiet = 0; ;) {
      try {
        news = false;
        if (this.#queue.length >= 100) await new Promise(resolve => { this.#resume = resolve; });
        const got = await this.api.call('updates', { after: next });
        if (!got?.next || !Array.isArray(got.updates)) throw new Error('Incomplete update response');
        next = got.next; live.open(got.live);
        if (got.updates.length) this.#note(next);
        this.#queue.push(...got.updates);
        this.#drain();
        quiet = got.updates.length ? 0 : quiet + 1;
        if (got.more) { await sleep(400); continue; }
      } catch (e) { await this.#recover(e); }
      if (news) { await sleep(200); continue; }
      // with the live connection once a minute is only to be safe; without it: often while people talk, then slower
      const wait = live.on ? 60000 : Math.min(3000 + quiet * 500, 15000);
      await new Promise((r) => { const t = setTimeout(r, wait); wake = () => { clearTimeout(t); setTimeout(r, 20); }; });
      wake = () => {};
    }
  }

  /**
   * Where to go on. After a short stop (a restart, a phone without internet) nothing is lost: it goes on where it was,
   * with what came in the last ten minutes. Was it off for longer, it starts from now and doesn't answer old messages.
   */
  async #begin() {
    const last = this.store.get('_heard');
    let after = last && last.bot === this.me.id ? last.next : null;
    for (let page = 0; after && page < 20; page += 1) {   // the oldest come first: pages of old ones are passed over
      try {
        const got = await this.api.call('updates', { after, limit: 100 });
        if (!got?.next || !Array.isArray(got.updates)) break;
        const fresh = got.updates.filter((u) => Date.now() - Date.parse(u.at) < AWAY_MS);
        this.#note(got.next);
        if (fresh.length || !got.more) { this.#queue.push(...fresh); return got; }
        after = got.next;
        await sleep(400);
      } catch (e) {
        if (/p_after/.test(e.message)) break;   // not a place Porch knows any more
        await this.#recover(e);
      }
    }
    const got = await this.#start('updates');
    this.#note(got.next);
    return got;
  }

  // written down before the work begins: something that stops the whole bot isn't done again and again
  #note(next) {
    try { this.store.set('_heard', { bot: this.me.id, next }); this.store.saveNow?.(); } catch (e) { console.error(`⚠️  data.json: ${e.message}`); }
  }

  #queue = [];
  #active = 0;
  #resume;

  // Waiting for a reply must not tie up the last slot needed to deliver it.
  #drain() {
    while (this.#queue.length) {
      if (this.#active >= 8) {
        const i = this.#queue.findIndex(u => u.type === 'message' && this.waiting.has(`${u.chat.id}:${u.from.id}`)
          && !this.#text(u).startsWith(this.config.prefix));
        if (i < 0) return;
        this.handle(this.#queue.splice(i, 1)[0]).catch((e) => console.error(`⚠️  ${e.message}`));
      } else {
        this.#active++;
        this.handle(this.#queue.shift()).catch((e) => console.error(`⚠️  ${e.message}`)).finally(() => {
          this.#active--;
          this.#drain();
        });
      }
      if (this.#resume && this.#queue.length < 100) { this.#resume(); this.#resume = null; }
    }
  }

  // ---------------------------------------------------------------- one thing that happened
  #text(u) {
    const words = (u.message?.text ?? u.comment?.text ?? u.post?.text ?? '').trim();

    const mine = new RegExp(`(^|\\s)@${this.me.username.replace(/[.\-]/g, '\\$&')}(?![\\w.-]*\\w)[,:]?`, 'gi');
    return words.replace(mine, '$1').replace(/\s+/g, (s) => (s.includes('\n') ? s : ' ')).trim();
  }

  async handle(u) {
    if (u.chat && ['added', 'join', 'leave'].includes(u.type)) this.chats.delete(u.chat.id);
    if (!['message', 'mention', 'reply', 'comment'].includes(u.type)) { log(line(u, SAID[u.type] || u.type)); return this.emit(u.type, new Context(this, u)); }
    const text = this.#text(u);
    const key = u.chat && `${u.chat.id}:${u.from.id}`;
    const { prefix } = this.config;
    const starts = text.startsWith(prefix);

    if (key && this.waiting.has(key) && !starts) {   // the answer to a question a command asked
      const done = this.waiting.get(key); this.waiting.delete(key);
      return done(new Context(this, u, { text }));
    }
    // "/weather Dhaka" anywhere it can hear, or "@yourbot weather Dhaka" when it is spoken to
    const input = (starts ? text.slice(prefix.length) : text).trim();
    const [first = '', ...args] = input.split(/\s+/);
    const spoken = u.for_me && u.type !== 'comment';   // a comment under its own post isn't always meant for it
    const command = (starts || spoken) && this.commands.get(first.toLowerCase());
    if (command) return this.use(command, new Context(this, u, { text: args.length ? input.slice(first.length).trim() : '', args, command: first.toLowerCase() }));
    const ctx = new Context(this, u, { text });
    if (spoken) log(line(u, 'spoke to the bot'));
    if (starts && spoken) return this.reply(ctx, `I don't know "${first}". ${prefix}help shows what I can do.`);
    if (await this.emit(u.type, ctx)) return;
    if (spoken) await this.emit('talk', ctx);
  }

  /** Gives it to each event file; one that answers true ends it. */
  async emit(name, ctx) {
    for (const e of this.events.get(name) || []) {
      try { if (await e.run(ctx) === true) return true; } catch (err) { console.error(`⚠️  event ${name}: ${err.message}`); }
    }
    return false;
  }

  async use(c, ctx) {
    if (c.where === 'group' && !ctx.isGroup) return this.reply(ctx, 'This one works in groups only.');
    if (c.where && c.where !== 'any' && !ctx.chat) return this.reply(ctx, 'This one works in chats only.');
    if (c.who === 'bot owner' && !ctx.isOwner()) return this.reply(ctx, 'Only my owner can use this one.');
    if (c.who === 'group admin' && !(await ctx.isAdmin())) return this.reply(ctx, 'Only an admin of the group can use this one.');
    if (c.who && !WHO.includes(c.who) && !ctx.hasRole(c.who)) return this.reply(ctx, `Only a ${c.who} can use this one.`);
    const cool = `${c.name}:${ctx.from.id}`; const left = Math.ceil(((this.cooling.get(cool) || 0) - Date.now()) / 1000);
    if (left > 0) { if (ctx.chat) await ctx.react('⏳').catch(() => {}); return; }
    const until = Date.now() + (c.cooldown ?? 3) * 1000;
    if (this.cooling.size > 5000 && Date.now() >= (this.nextSweep || 0)) {
      const now = Date.now();
      for (const [key, end] of this.cooling) if (end <= now) this.cooling.delete(key);
      this.nextSweep = now + 10000;
    }
    this.cooling.set(cool, until);
    const began = Date.now(); const did = `${this.config.prefix}${c.name}`;
    try {
      await c.run(ctx);
      log(line(ctx.update, `${did} (done in ${((Date.now() - began) / 1000).toFixed(1)} s)`));
    } catch (e) {
      if (this.cooling.get(cool) === until) this.cooling.delete(cool);
      log(line(ctx.update, `${did} went wrong`));
      console.error(`⚠️  ${c.name}: ${e instanceof PorchError ? e.message : e.stack}`);
      // what Porch itself says is safe to pass on; anything else stays on your screen
      await this.reply(ctx, e instanceof PorchError ? `I couldn't: ${e.message}.` : 'Something went wrong with that.');
    }
  }

  async reply(ctx, text) { await ctx.reply(text).catch((e) => console.error(`⚠️  ${e.message}`)); }

  waitFor(chat, person, ms) {
    const key = `${chat}:${person}`;
    this.waiting.get(key)?.(null);
    let cancel;
    const pending = new Promise(resolve => {
      const end = ctx => {
        clearTimeout(timer);
        if (this.waiting.get(key) === end) this.waiting.delete(key);
        resolve(ctx);
      };
      cancel = () => end(null);
      const timer = setTimeout(cancel, ms);
      this.waiting.set(key, end);
    });
    queueMicrotask(() => this.#drain());
    return Object.assign(pending, { cancel });
  }

  /** Does something every so many minutes. */
  every(minutes, what) { return setInterval(() => this.#quietly(what), Math.max(minutes, 0.1) * 60000); }

  /** Does something once a day at this time on this device's clock: bot.daily('08:00', () => …). */
  daily(time, what) {
    const [h, m] = time.split(':').map(Number); const at = new Date(); at.setHours(h, m || 0, 0, 0);
    if (at <= new Date()) at.setDate(at.getDate() + 1);
    return setTimeout(() => { this.#quietly(what); this.daily(time, what); }, at - Date.now());
  }

  async #quietly(what) { try { await what(); } catch (e) { console.error(`⚠️  ${e.message}`); } }

  async chatInfo(id) {
    const kept = this.chats.get(id);
    if (kept && (kept.pending || Date.now() - kept.at < 60000)) return kept.info;
    const entry = { pending: true, info: this.api.call('chat', { chat: id }) };
    this.chats.delete(id);
    if (this.chats.size >= 500) this.chats.delete(this.chats.keys().next().value);
    this.chats.set(id, entry);
    try {
      const info = await entry.info;
      entry.pending = false;
      entry.at = Date.now();
      return info;
    } catch (e) {
      if (this.chats.get(id) === entry) this.chats.delete(id);
      throw e;
    }
  }
}
