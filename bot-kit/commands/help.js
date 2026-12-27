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
    // everyone sees only what they can use here
    const [admin, owner] = [ctx.isGroup && await ctx.isAdmin(), ctx.isOwner()];
    const here = ctx.bot.all.filter((c) => !c.hidden && (!c.where || c.where === 'any' || (c.where === 'group' ? ctx.isGroup : ctx.chat)));
    const part = (title, who) => {
      const list = here.filter((c) => (c.who || 'everyone') === who).map((c) => `${p}${c.name}: ${c.about || ''}`);
      return list.length ? `${title}\n${list.join('\n')}` : '';
    };
    return ctx.reply([part('Here is what I can do:', 'everyone'), admin && part('For admins of this group:', 'group admin'),
      ...Object.keys(ctx.config.roles || {}).map((r) => ctx.hasRole(r) && part(`For a ${r}:`, r)),
      owner && part('Only for you, my owner:', 'bot owner')].filter(Boolean).join('\n\n'));
  },
};
