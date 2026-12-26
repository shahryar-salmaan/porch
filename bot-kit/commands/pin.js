export default {
  name: 'pin',
  about: 'Pin the message you answer to',
  who: 'group admin',
  where: 'group',
  async run(ctx) {
    if (!ctx.quoted) return ctx.reply('Answer to the message you want to pin.');
    await ctx.group('pin', { message: ctx.quoted.id });
    return ctx.react('📌');
  },
};
