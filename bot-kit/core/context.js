// What a command gets: ctx. The same things work in a chat, under a post and under a comment.
import { PorchError } from './api.js';

const ANSWER_MS = 2 * 60000;

/** Long words in pieces that fit, cut at a line or a space. */
export function pieces(text, most) {
  const out = []; let rest = String(text ?? '');
  while (rest.length > most) {
    let at = Math.max(rest.lastIndexOf('\n', most), rest.lastIndexOf(' ', most));
    if (at < most / 2) at = most;
    out.push(rest.slice(0, at).trimEnd()); rest = rest.slice(at).trimStart();
  }
  return [...out, rest];
}

export class Context {
  /** [text]: the words without "@yourbot"; [args]: the words after the command. */
  constructor(bot, update, { text = '', args = [], command = null } = {}) {
    this.bot = bot; this.api = bot.api; this.store = bot.store; this.config = bot.config;
    this.update = update; this.type = update.type; this.from = update.from; this.chat = update.chat;
    this.message = update.message; this.post = update.post; this.comment = update.comment; this.emoji = update.emoji;
    this.quoted = update.message?.reply_to || update.reply_to || null;   // what they answered to
    this.text = text; this.args = args; this.command = command;
  }

  get isGroup() { return this.chat?.kind === 'group'; }

  /** Answers where you were spoken to. In a chat: { photo, poll: ['Tea', 'Coffee'] }. Gives back the message's number. */
  async reply(text, extra = {}) {
    if (this.chat) return this.#toChat(text, { ...extra, replyTo: this.message?.id });
    if (!this.post) throw new PorchError('there is nothing to answer here');
    const words = String(text ?? '');
    const id = await this.api.call('comment', { post: this.post.id, text: words.length > 500 ? `${words.slice(0, 497)}…` : words, reply_to: this.comment?.id });
    return id;
  }

  /** The same without quoting them. */
  send(text, extra = {}) { return this.chat ? this.#toChat(text, extra) : this.reply(text); }

  async #toChat(text, { photo, poll, multi = false, replyTo } = {}) {
    const upload = photo ? await this.api.upload(photo, this.chat.id) : undefined;
    const options = poll ? { options: poll, multi } : undefined;
    let last; const all = pieces(text, poll ? 300 : 4000);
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
    await this.reply(question);
    return this.bot.waitFor(this.chat.id, this.from.id, ANSWER_MS);
  }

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
  group(what, { person, text, message } = {}) { this.bot.chats.delete(this.chat.id); return this.api.call('group', { chat: this.chat.id, do: what, person, text, message }); }

  /** Follows somebody: them by default, or ctx.follow('sam'). It may follow you, its followers, people it shares a chat with, bots and pages. */
  follow(who) { return this.#follow(who, true); }
  unfollow(who) { return this.#follow(who, false); }
  #follow(who, on) { return this.api.call('follow', who ? { username: String(who), on } : { person: this.from.id, on }); }

  isOwner() { return this.config.owners.includes(this.from?.username); }
  /** A role from "roles" in config.json. Owners have every role. */
  hasRole(role) { return this.isOwner() || Boolean(this.config.roles?.[role]?.includes(this.from?.username)); }
  async isAdmin() { return this.isOwner() || Boolean(this.isGroup && (await this.members()).find((m) => m.id === this.from.id)?.admin); }

  /** Links to the photos in their message, or in the one they answered to; they work for ten minutes. */
  photos() {
    const all = [...(this.message?.photos || []), ...(this.quoted?.photos || []), ...(this.message ? [] : this.post?.photos || [])];
    return Promise.all(all.map((p) => this.api.photoLink(p)));
  }
}
