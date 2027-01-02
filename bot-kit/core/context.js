// What a command gets: ctx. The same things work in a chat, under a post and under a comment.
import { PorchError } from './api.js';

const ANSWER_MS = 2 * 60000;

const segments = new Intl.Segmenter(undefined, { granularity: 'grapheme' });
function boundary(text, limit) {
  const part = segments.segment(text).containing(limit);
  if (part?.index) return part.index;
  // An unusually long single cluster still has to fit.
  return /[\uD800-\uDBFF]/.test(text[limit - 1]) ? limit - 1 : limit;
}

export function pollText(question, choices) {
  const title = question.replace(/^📊 /, '').trim();
  const names = choices.map(s => s.trim().toLowerCase());
  if (!title || [...title].length > 300 || names.length < 2 || names.length > 10 ||
      names.some(s => !s || [...s].length > 80) || new Set(names).size !== names.length) {
    throw new PorchError('Use a question up to 300 characters and 2 to 10 different choices up to 80 characters each.');
  }
  return '📊 ' + title;
}

/** Long words in pieces that fit, cut at a line or a space. */
export function pieces(text, most) {
  const out = []; let rest = String(text ?? '');
  while (rest.length > most) {
    let at = Math.max(rest.lastIndexOf('\n', most), rest.lastIndexOf(' ', most));
    if (at < most / 2) at = boundary(rest, most);
    out.push(rest.slice(0, at).trimEnd()); rest = rest.slice(at).trimStart();
  }
  return out.length && !rest.trim() ? out : [...out, rest];
}

export class Context {
  /** [text]: the words without "@yourbot"; [args]: the words after the command. */
  constructor(bot, update, { text = '', args = [], command = null } = {}) {
    this.bot = bot; this.api = bot.api; this.store = bot.store; this.config = bot.config;
    this.update = update; this.type = update.type; this.from = update.from; this.chat = update.chat;
    this.message = update.message; this.post = update.post; this.comment = update.comment; this.emoji = update.emoji;
    this.poll = update.message?.poll; this.choices = update.choices;   // a poll, and what this person picked in it ('vote')
    this.quoted = update.message?.reply_to || update.reply_to || null;   // what they answered to
    this.text = text; this.args = args; this.command = command;
  }

  get isGroup() { return this.chat?.kind === 'group'; }

  /** Answers where you were spoken to. In a chat: { photo, voice, poll: ['Tea', 'Coffee'] }. Gives back the message's number. */
  async reply(text, extra = {}) {
    if (this.chat) return this.#toChat(text, { ...extra, replyTo: this.message?.id });
    if (!this.post) throw new PorchError('there is nothing to answer here');
    const words = String(text ?? '');
    return this.api.comment(this.post.id, words.length > 500 ? `${words.slice(0, boundary(words, 497))}…` : words, { replyTo: this.comment?.id });
  }

  /** The same without quoting them. */
  send(text, extra = {}) { return this.chat ? this.#toChat(text, extra) : this.reply(text); }

  async #toChat(text, { photo, voice, poll, multi = false, replyTo } = {}) {
    if (voice) {   // it has no words of its own, so words go before it
      if (photo || poll) throw new PorchError('a voice message goes alone: send the photo or poll by itself');
      if (String(text ?? '').trim()) { await this.#toChat(text, { replyTo }); replyTo = undefined; }
      return this.api.sendVoice(this.chat.id, voice, { replyTo });
    }
    const all = poll ? [pollText(text, poll)] : pieces(text, 4000);
    const upload = photo ? await this.api.upload(photo, this.chat.id) : undefined;
    const options = poll ? { options: poll, multi } : undefined;
    let last;
    for (const [i, piece] of all.entries()) {
      const first = i === 0;
      last = await this.api.send(this.chat.id, piece, { replyTo: first ? replyTo : undefined, photo: first ? upload : undefined, poll: first ? options : undefined });
    }
    return last;
  }

  /** One emoji on their message, or on the post you were called at. */
  react(emoji = '❤️') {
    return this.message ? this.api.call('react', { message: this.message.id, emoji }) : this.api.call('like', { post: this.post.id, emoji });
  }

  /** The three dots, while you work on an answer. */
  async typing() { if (this.chat) await this.api.call('typing', { chat: this.chat.id }).catch(() => {}); }

  /** Asks something and waits for this person's answer (null after two minutes). In a chat only. */
  async ask(question) {
    if (!this.chat) throw new PorchError('a question can only be asked in a chat');
    const pending = this.bot.waitFor(this.chat.id, this.from.id, ANSWER_MS);
    try { await this.reply(question); }
    catch (e) { pending.cancel(); throw e; }
    return pending;
  }

  /** How a poll of the bot stands: { text, ended, voters, options: [{ text, votes, people }] }. [id]: what send() gave you. */
  results(id = this.message?.id) { return this.api.call('poll', { message: id }); }
  /** Ends it, and gives the result. */
  endPoll(id = this.message?.id) { return this.api.call('poll', { message: id, end: true }); }

  edit(id, text) { return this.api.call('edit_message', { message: id, text }); }
  unsend(id) { return this.api.call('delete_message', { message: id }); }

  /** Everyone in this chat: [{ id, username, name, nickname, admin, is_bot }]. Remembered for a minute. */
  async members() { return (await this.bot.chatInfo(this.chat.id)).members; }

  /** Finds somebody in this chat by @username, or whoever they answered to. */
  async person(word) {
    const name = String(word || '').replace(/^@/, '').toLowerCase();
    const id = name ? null : this.quoted?.from?.id;
    return (await this.members()).find((m) => (name ? m.username === name : m.id === id)) || null;
  }

  /** Changes in a group: 'rename', 'nickname', 'remove', 'pin', 'unpin', 'leave'. Most need the bot to be an admin. */
  async group(what, { person, text, message } = {}) {
    try { return await this.api.call('group', { chat: this.chat.id, do: what, person, text, message }); }
    finally { if (!['pin', 'unpin'].includes(what)) this.bot.chats.delete(this.chat.id); }
  }

  /** Shows "Seen" under their message, before you answer or instead of an answer. */
  async seen() { if (this.chat && this.message) await this.api.call('seen', { chat: this.chat.id, message: this.message.id }).catch(() => {}); }

  /** Asks somebody into this group: ctx.invite('sam'). The bot has to be an admin. Gives 'invited', or 'member' when they are in it already. */
  invite(username) { return this.api.call('invite', { chat: this.chat.id, username }); }

  /** Follows somebody: them by default, or ctx.follow('sam'). It may follow you, its followers, people it shares a chat with, bots and pages. */
  follow(who) { return this.#follow(who, true); }
  unfollow(who) { return this.#follow(who, false); }
  #follow(who, on) { return this.api.call('follow', who ? { username: String(who), on } : { person: this.from.id, on }); }

  isOwner() { return this.config.owners.includes(this.from?.username); }
  /** A role from "roles" in config.json. Owners have every role. */
  hasRole(role) { return this.isOwner() || Boolean(this.config.roles?.[role]?.includes(this.from?.username)); }
  async isAdmin() { return this.isOwner() || Boolean(this.isGroup && (await this.members()).find((m) => m.id === this.from.id)?.admin); }

  /** A link to the voice message your own maker just sent (ten minutes), and how long it is: { link, ms }. Only when they switched
   *  "Voice messages" on for the bot, and only in the chat with them alone, or as an answer to the bot in a group. */
  async hear() { const { voice, ms } = await this.api.call('hear', { message: this.message?.id }); return { link: await this.api.photoLink(voice), ms }; }

  /** Links to the photos in their message, or in the one they answered to; they work for ten minutes. */
  photos() {
    const all = [...(this.message?.photos || []), this.comment?.photo, ...(this.quoted?.photos || []), this.quoted?.photo, ...(this.message ? [] : this.post?.photos || [])].filter(Boolean);
    const links = new Map();
    return Promise.all(all.map(p => {
      if (!links.has(p)) links.set(p, this.api.photoLink(p));
      return links.get(p);
    }));
  }
}
