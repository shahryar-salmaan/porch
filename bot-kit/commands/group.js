// Members of the group. Shows how to read who is in a chat.
export default {
  name: 'group',
  aliases: ['members'],
  about: 'Who is in this group',
  where: 'group',
  async run(ctx) {
    const all = await ctx.members();
    await ctx.reply(`${ctx.chat.name}: ${all.length} people\nAdmins: ${all.filter((m) => m.admin).map((m) => m.name).join(', ')}`);
  },
};
