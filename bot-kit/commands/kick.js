// Works when an admin of the group has made the bot an admin too.
export default {
  name: 'kick',
  about: 'Remove someone from the group',
  usage: 'kick name (or answer to their message)',
  who: 'group admin',
  where: 'group',
  async run(ctx) {
    const person = await ctx.person(ctx.args[0]);
    if (!person) return ctx.reply(`Who? Write ${ctx.config.prefix}kick and their username, or answer to their message with ${ctx.config.prefix}kick.`);
    await ctx.group('remove', { person: person.id });
    return ctx.react('👍');
  },
};
