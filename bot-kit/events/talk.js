// Somebody speaks to the bot without a command: writes to it, says @yourbot in a group, a post or a comment,
// or answers to it. With an AI set up it answers itself; otherwise it says how to use it.
const told = new Map();   // the hint only once an hour for each person

export default {
  on: 'talk',
  async run(ctx) {
    if (ctx.bot.ai.ready) return void await ctx.bot.ai.answer(ctx);
    if (Date.now() - (told.get(ctx.from.id) || 0) < 3600000) return;
    told.set(ctx.from.id, Date.now());
    await ctx.reply(`Hi ${ctx.from.name}! Write ${ctx.config.prefix}help to see what I can do.`);
  },
};
