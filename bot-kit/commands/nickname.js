export default {
  name: 'nickname',
  aliases: ['nick'],
  about: 'Give someone a nickname here',
  usage: 'nickname @username New name',
  who: 'group admin',
  where: 'group',
  async run(ctx) {
    const person = await ctx.person(ctx.args[0]);
    if (!person) return ctx.reply(`Like this: ${ctx.config.prefix}${this.usage}`);
    return ctx.group('nickname', { person: person.id, text: ctx.args.slice(1).join(' ') });
  },
};
