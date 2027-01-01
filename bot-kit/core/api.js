// Talks to Porch. You rarely need this file: commands use the simple things in context.js.
import { randomUUID } from 'node:crypto';
import { createReadStream } from 'node:fs';
import http from 'node:http';
import https from 'node:https';
import { soundOf } from './sound.js';

export const sleep = (ms) => new Promise((r) => { setTimeout(r, ms); });
export class PorchError extends Error {}
const TYPES = { jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png', webp: 'image/webp', gif: 'image/gif' };

/** Finds out where Porch's server is (the website tells it, so your bot still works after Porch moves). */
export async function connect(config) {
  let at;
  for (let wait = 2; !at; wait = Math.min(wait * 2, 60)) {
    try {
      const r = await fetch(`${config.site.replace(/\/$/, '')}/bot.json`, { signal: AbortSignal.timeout(20000) });
      if (!r.ok) throw new Error(`answer ${r.status}`);
      at = await r.json();
    } catch (e) { console.log(`Can't reach Porch yet (${e.message}), trying again in ${wait} s…`); await sleep(wait * 1000); }
  }
  return new Api({ ...at, key: config.key });
}

const MAX_PHOTO = 2 * 1024 * 1024;
const MAX_VOICE = 1024 * 1024;
const VOICE_MS = 61000;   // a minute, and a little for how files are counted
const TOO_BIG = { [MAX_PHOTO]: 'a photo can be 2 MB at most', [MAX_VOICE]: 'a voice message can be 1 MB at most' };
async function bytesOf(stream, most) {
  const chunks = [];
  let size = 0;
  for await (const chunk of stream) {
    size += chunk.length;
    if (size > most) throw new PorchError(TOO_BIG[most]);
    chunks.push(chunk);
  }
  return Buffer.concat(chunks, size);
}

/** The bytes of a file's path, a web address or a Buffer. */
async function load(from, most, what) {
  let bytes = from;
  if (typeof from === 'string' && /^https?:/.test(from)) {
    const r = await fetch(from, { signal: AbortSignal.timeout(30000) });
    if (!r.ok) throw new PorchError(`the ${what}'s address answered ${r.status}`);
    if (Number(r.headers.get('content-length')) > most) {
      await r.body?.cancel();
      throw new PorchError(TOO_BIG[most]);
    }
    bytes = await bytesOf(r.body, most);
  } else if (typeof from === 'string') bytes = await bytesOf(createReadStream(from), most);
  if (bytes.length > most) throw new PorchError(TOO_BIG[most]);
  return bytes;
}

export class Api {
  #asked = [];

  // Count actual requests, including retries and the first cursor.
  async #budget() {
    for (;;) {
      const now = Date.now();
      while (this.#asked.length && now - this.#asked[0] >= 60000) this.#asked.shift();
      if (this.#asked.length < 40) { this.#asked.push(now); return; }
      await sleep(this.#asked[0] + 60000 - now);
    }
  }

  constructor({ api, publicKey, files, key }) { Object.assign(this, { api, publicKey, files, key, line: null }); }

  /**
   * One question over a connection that stays open. Making a new one takes several trips to the server and back,
   * which made every answer slow. A phone that slept or changed its internet can leave a dead one: then it hears
   * nothing for 7 seconds, and the next try starts with a new one.
   */
  #ask(path, body) {
    const by = this.api.startsWith('https') ? https : http;
    this.line ||= new by.Agent({ keepAlive: true });
    const line = this.line;
    return new Promise((ok, no) => {
      const q = by.request(`${this.api}${path}`, {
        method: 'POST', agent: line, headers: { apikey: this.publicKey, 'content-type': 'application/json', 'content-length': Buffer.byteLength(body) },
      }, (r) => {
        const got = []; r.on('data', (d) => got.push(d)); r.on('error', fail);
        r.on('end', () => { clearTimeout(late); ok({ status: r.statusCode, words: Buffer.concat(got).toString() }); });
      });
      const fail = (e) => { clearTimeout(late); no(e); };
      let late = setTimeout(() => q.destroy(new Error('no answer')), 20000);
      q.on('socket', () => { if (q.reusedSocket) { clearTimeout(late); late = setTimeout(() => q.destroy(new Error('no answer')), 7000); } });
      q.on('error', fail);
      q.end(body);
    });
  }

  /** A comment under a post; gives back its number. */
  comment(post, text, { replyTo, once = randomUUID() } = {}) { return this.call('comment', { post, text, reply_to: replyTo, once }); }

  /** A post on the bot's own profile (Porch has to allow it). [photo]: what upload() gave back. */
  post(text, { photo, once = randomUUID() } = {}) { return this.call('post', { text: text ?? '', photo, once }); }

  /** Calls one function, e.g. call('send', { chat, text }). Tries again when the internet or the server hiccups. */
  async call(name, args = {}) {
    const body = { p_key: this.key };
    for (const [k, v] of Object.entries(args)) if (v !== undefined) body[`p_${k}`] = v;
    for (let turn = 0; ; turn += 1) {
      if (name === 'updates') await this.#budget();
      let r = null; let answer;
      try {
        r = await this.#ask(`/rest/v1/rpc/bot_${name}`, JSON.stringify(body));
        try { answer = r.words ? JSON.parse(r.words) : null; }
        catch {
          if (r.status < 300) throw new PorchError('invalid response from Porch');
          answer = null;
        }
        if (r.status < 300 && ['send', 'voice', 'comment', 'post'].includes(name) && !Number.isSafeInteger(answer)) {
          throw new PorchError('missing confirmation from Porch');
        }
      } catch (e) {
        if (e instanceof PorchError) throw e;
        answer = { message: `no connection to Porch (${e.message})` };
      }
      if (r && r.status < 300) return answer;
      const why = answer?.message || `answer ${r?.status}`;
      const tooFast = why.startsWith('slow down') && !/hour/.test(why);
      if (turn >= 3 || (r && r.status < 500 && r.status !== 429 && !tooFast)) throw new PorchError(why);
      // what may have arrived is sent again only with a mark of its own (once): then it still arrives one time
      if (!tooFast && ['comment', 'post'].includes(name) && !body.p_once) throw new PorchError(why);
      await sleep(tooFast ? 15000 : 1000 * 2 ** turn);
    }
  }

  /** Sends a message and gives back its number. */
  send(chat, text, { replyTo, photo, poll, once = randomUUID() } = {}) {
    return this.call('send', { chat, text: text ?? '', reply_to: replyTo, photo, poll, once });
  }

  /** Uploads a photo: a file's path, a web address or bytes (Buffer). For a chat, or for a post when chat is null. */
  async upload(photo, chat = null) {
    const bytes = await load(photo, MAX_PHOTO, 'photo');
    const type = kindOf(bytes) || (typeof photo === 'string' && TYPES[photo.split('.').pop().toLowerCase()]);
    if (!type) throw new PorchError('only jpg, png, webp and gif photos');
    return (await this.file(`photo${chat ? `?chat=${chat}` : ''}`, bytes, type)).photo;
  }

  /** Sends a voice message and gives back its number. [voice]: a file's path, a web address or bytes of an m4a, mp3 or wav. */
  async sendVoice(chat, voice, { replyTo, once = randomUUID() } = {}) {
    const bytes = Buffer.from(await load(voice, MAX_VOICE, 'voice message'));
    const sound = soundOf(bytes);
    if (!sound) throw new PorchError('only m4a, mp3 and wav voice messages');
    if (sound.ms > VOICE_MS) throw new PorchError('a voice message can be a minute at most');
    const { voice: saved } = await this.file(`voice?chat=${chat}`, bytes, sound.type);
    return this.call('voice', { chat, voice: saved, ms: Math.max(1, sound.ms), wave: sound.wave, reply_to: replyTo, once });
  }

  /** A link to a photo from a chat; it works for ten minutes. */
  async photoLink(photo) {
    if (/^https:/.test(photo)) {
      const base = this.api?.replace(/\/+$/, '') + '/storage/v1/object/public/';
      const path = photo.slice(base.length);
      if (this.files && photo.startsWith(base) && /^(photos|bot-avatars)\//.test(path)) {
        return this.files.replace(/\/+$/, '') + '/' + path.split('?')[0];
      }
      return photo;
    }
    return (await this.file('open', JSON.stringify({ photo }), 'application/json')).url;
  }

  async file(path, body, type) {
    const r = await fetch(`${this.files}/bot/${path}`, { method: 'POST', body, signal: AbortSignal.timeout(60000), headers: { apikey: this.publicKey, 'x-porch-bot': this.key, 'content-type': type } });
    const answer = await r.json().catch(() => ({}));
    if (!r.ok) throw new PorchError(answer?.error || `answer ${r.status}`);
    const voice = path.startsWith('voice');
    const value = path === 'open' ? answer?.url : voice ? answer?.voice : answer?.photo;
    if (typeof value !== 'string' || !value.trim()) throw new PorchError(`missing ${voice ? 'voice' : 'photo'} response`);
    return answer;
  }
}

/** What kind of picture these bytes are, from how they begin. */
export function kindOf(b) {
  if (!b || b.length < 12) return null;
  if (b[0] === 0xff && b[1] === 0xd8) return 'image/jpeg';
  if (b[0] === 0x89 && b[1] === 0x50) return 'image/png';
  if (b[0] === 0x47 && b[1] === 0x49 && b[2] === 0x46) return 'image/gif';
  if (b[0] === 0x52 && b[1] === 0x49 && b[8] === 0x57 && b[9] === 0x45) return 'image/webp';
  return null;
}
