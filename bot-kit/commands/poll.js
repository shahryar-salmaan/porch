import { pollText } from '../core/context.js';

export default {
  name: 'poll',
  about: 'Make a poll',
  usage: 'poll Tea or coffee? | Tea | Coffee',
  where: 'chat',
  async run(ctx) {
    const [question, ...options] = ctx.text.split('|').map((x) => x.trim());
    try { pollText(question, options); }
    catch (e) { return ctx.reply(`${e.message} Like this: ${ctx.config.prefix}${this.usage}`); }
    return ctx.send(question, { poll: options });
  },
};
