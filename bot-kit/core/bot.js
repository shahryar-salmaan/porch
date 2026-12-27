// Loads the commands and events, listens to Porch, and gives each thing to the right one.
import fs from 'node:fs/promises';
import { PorchError, sleep } from './api.js';
import { Context } from './context.js';
import { Live } from './live.js';
import { line, log } from './log.js';
import { Store } from './store.js';

const SAID = { reaction: 'reacted', join: 'came in', leave: 'left', added: 'added the bot', follow: 'follows the bot now' };
const WHO = ['everyone', 'group admin', 'bot owner'];

export class Bot {
  constructor(api, config, store = new Store()) {
    Object.assign(this, { api, config, store, me: null, all: [], commands: new Map(), events: new Map(), chats: new Map(), waiting: new Map(), cooling: new Map() });
    this.started = Date.now();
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
    console.log(`${this.all.length} commands ready.`);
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
  async run() {
    this.me = await this.api.call('get_me').catch((e) => { console.error(`Porch says: ${e.message}. Is the key right? (npm run setup)`); process.exit(1); });
    let { next, live: channel } = await this.api.call('updates');
    let wake = () => {}; let news = false; const asked = [];
    const live = new Live(this.api, () => { news = true; wake(); });
    live.open(channel);
    await this.emit('ready', { bot: this, api: this.api, store: this.store, config: this.config, type: 'ready' });
    console.log(`@${this.me.username} is running. Write to it in Porch! (Ctrl+C stops it)`);
    if (typeof WebSocket === 'undefined') console.log(`⚠️  Your Node.js is old (${process.version}), so answers can take up to 15 seconds. Get version 22 or newer.`);
    for (let quiet = 0; ;) {
      try {
        news = false;
        // Porch lets a bot ask 60 times a minute: at once when it is calm, a little slower when much is going on
        while (asked.length && Date.now() - asked[0] > 60000) asked.shift();
        if (asked.length > 35) await sleep(1500);
        asked.push(Date.now());
        const got = await this.api.call('updates', { after: next });
        next = got.next; live.open(got.live);
        for (const u of got.updates) this.handle(u).catch((e) => console.error('⚠️ ', e.message));
        quiet = got.updates.length ? 0 : quiet + 1;
        if (got.more) { await sleep(400); continue; }
      } catch (e) {
        console.error(`⚠️  ${e.message}`);
        if (/invalid bot key|banned/.test(e.message)) process.exit(1);
        await sleep(/^(paused|enough)/.test(e.message) ? 600000 : 10000);   // paused by Porch: look again every ten minutes
      }
      if (news) { await sleep(200); continue; }
      // with the live connection once a minute is only to be safe; without it: often while people talk, then slower
      const wait = live.on ? 60000 : Math.min(3000 + quiet * 500, 15000);
      await new Promise((r) => { const t = setTimeout(r, wait); wake = () => { clearTimeout(t); setTimeout(r, 20); }; });
      wake = () => {};
    }
  }

  // ---------------------------------------------------------------- one thing that happened
  async handle(u) {
    const words = (u.message?.text ?? u.comment?.text ?? u.post?.text ?? '').trim();
    if (!['message', 'mention', 'reply', 'comment'].includes(u.type)) { log(line(u, SAID[u.type] || u.type)); return this.emit(u.type, new Context(this, u)); }

    const mine = new RegExp(`(^|\\s)@${this.me.username.replace(/[.\-]/g, '\\$&')}(?![\\w.-]*\\w)[,:]?`, 'gi');
    const text = words.replace(mine, '$1').replace(/\s+/g, (s) => (s.includes('\n') ? s : ' ')).trim();
    const key = u.chat && `${u.chat.id}:${u.from.id}`;
    const { prefix } = this.config;
    const starts = text.startsWith(prefix);

    if (key && this.waiting.has(key) && !starts) {   // the answer to a question a command asked
      const done = this.waiting.get(key); this.waiting.delete(key);
      return done(new Context(this, u, { text }));
    }
    // "/weather Dhaka" anywhere it can hear, or "@yourbot weather Dhaka" when it is spoken to
    const [first = '', ...args] = (starts ? text.slice(prefix.length) : text).trim().split(/\s+/);
    const spoken = u.for_me && u.type !== 'comment';   // a comment under its own post isn't always meant for it
    const command = (starts || spoken) && this.commands.get(first.toLowerCase());
    if (command) return this.use(command, new Context(this, u, { text: args.length ? text.slice(text.indexOf(first) + first.length).trim() : '', args, command: first.toLowerCase() }));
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
    if (this.cooling.size > 5000) this.cooling.clear();
    this.cooling.set(cool, Date.now() + (c.cooldown ?? 3) * 1000);
    const began = Date.now(); const did = `${this.config.prefix}${c.name}`;
    try {
      await c.run(ctx);
      log(line(ctx.update, `${did} (done in ${((Date.now() - began) / 1000).toFixed(1)} s)`));
    } catch (e) {
      this.cooling.delete(cool);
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
    return new Promise((done) => {
      const t = setTimeout(() => { if (this.waiting.get(key) === end) this.waiting.delete(key); done(null); }, ms);
      const end = (ctx) => { clearTimeout(t); done(ctx); };
      this.waiting.set(key, end);
    });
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
    if (kept && Date.now() - kept.at < 60000) return kept.info;
    const info = await this.api.call('chat', { chat: id });
    this.chats.set(id, { at: Date.now(), info });
    return info;
  }
}
