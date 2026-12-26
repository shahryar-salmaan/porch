// The bot was added to a group ("added"), or a new person came in ("join").
export default {
  on: ['added', 'join'],
  async run(ctx) {
    await ctx.send(ctx.type === 'added' ? `Hello everyone! I'm a bot. ${ctx.config.prefix}help shows what I can do.` : `Welcome, @${ctx.from.username}! 👋`);
  },
};
