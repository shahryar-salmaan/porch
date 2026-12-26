// Talks to Porch. You rarely need this file: commands use the simple things in context.js.
import { randomUUID } from 'node:crypto';
import { readFile } from 'node:fs/promises';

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

export class Api {
  constructor({ api, publicKey, files, key }) { Object.assign(this, { api, publicKey, files, key }); }

  /** Calls one function, e.g. call('send', { chat, text }). Tries again when the internet or the server hiccups. */
  async call(name, args = {}) {
    const body = { p_key: this.key };
    for (const [k, v] of Object.entries(args)) if (v !== undefined) body[`p_${k}`] = v;
    for (let turn = 0; ; turn += 1) {
      let r; let answer;
      try {
        r = await fetch(`${this.api}/rest/v1/rpc/bot_${name}`, {
          method: 'POST', body: JSON.stringify(body), signal: AbortSignal.timeout(20000),
          headers: { apikey: this.publicKey, 'content-type': 'application/json' },
        });
        const words = await r.text(); answer = words ? JSON.parse(words) : null;
      } catch (e) { r = null; answer = { message: e.message }; }
      if (r?.ok) return answer;
      const why = answer?.message || `answer ${r?.status}`;
      const tooFast = why.startsWith('slow down') && !/hour/.test(why);
      if (turn >= 3 || (r && r.status < 500 && r.status !== 429 && !tooFast)) throw new PorchError(why);
      // a comment or a post that may have arrived is never sent a second time; a message has a mark (once), so it can be
      if (!tooFast && ['comment', 'post'].includes(name)) throw new PorchError(why);
      await sleep(tooFast ? 15000 : 1000 * 2 ** turn);
    }
  }

  /** Sends a message and gives back its number. */
  send(chat, text, { replyTo, photo, poll } = {}) {
    return this.call('send', { chat, text: text ?? '', reply_to: replyTo, photo, poll, once: randomUUID() });
  }

  /** Uploads a photo: a file's path, a web address or bytes (Buffer). For a chat, or for a post when chat is null. */
  async upload(photo, chat = null) {
    let bytes = photo; let type;
    if (typeof photo === 'string' && /^https?:/.test(photo)) {
      const r = await fetch(photo, { signal: AbortSignal.timeout(30000) });
      if (!r.ok) throw new PorchError(`the photo's address answered ${r.status}`);
      bytes = Buffer.from(await r.arrayBuffer());
    } else if (typeof photo === 'string') bytes = await readFile(photo);
    type = kindOf(bytes) || (typeof photo === 'string' && TYPES[photo.split('.').pop().toLowerCase()]);
    if (!type) throw new PorchError('only jpg, png, webp and gif photos');
    return (await this.file(`photo${chat ? `?chat=${chat}` : ''}`, bytes, type)).photo;
  }

  /** A link to a photo from a chat; it works for ten minutes. */
  async photoLink(photo) {
    if (/^https:/.test(photo)) return photo;
    return (await this.file('open', JSON.stringify({ photo }), 'application/json')).url;
  }

  async file(path, body, type) {
    const r = await fetch(`${this.files}/bot/${path}`, { method: 'POST', body, signal: AbortSignal.timeout(60000), headers: { apikey: this.publicKey, 'x-porch-bot': this.key, 'content-type': type } });
    const answer = await r.json().catch(() => ({}));
    if (!r.ok) throw new PorchError(answer.error || `answer ${r.status}`);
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
