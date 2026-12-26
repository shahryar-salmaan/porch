// Works when an admin of the group has made the bot an admin too.
export default {
  name: 'kick',
  about: 'Remove someone from the group',
  usage: 'kick @username (or answer to their message)',
  who: 'group admin',
  where: 'group',
  async run(ctx) {
    const person = await ctx.person(ctx.args[0]);
    if (!person) return ctx.reply('Who? Write their @username, or answer to their message.');
    await ctx.group('remove', { person: person.id });
    return ctx.react('👍');
  },
};
