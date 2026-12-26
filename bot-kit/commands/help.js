export default {
  name: 'help',
  aliases: ['commands', 'menu', 'start'],
  about: 'What I can do',
  usage: 'help [command]',
  async run(ctx) {
    const p = ctx.config.prefix;
    const one = ctx.args[0] && ctx.bot.commands.get(ctx.args[0].toLowerCase());
    if (one) {
      return ctx.reply([`${p}${one.usage || one.name}`, one.about, one.aliases?.length && `Also: ${one.aliases.map((a) => p + a).join(', ')}`,
        one.who && one.who !== 'everyone' && `For: ${one.who}`].filter(Boolean).join('\n'));
    }
    const list = ctx.bot.all.filter((c) => !c.hidden).map((c) => `${p}${c.name}: ${c.about || ''}`);
    return ctx.reply(`Here is what I can do:\n${list.join('\n')}`);
  },
};
