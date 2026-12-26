export default {
  name: 'dice',
  aliases: ['roll'],
  about: 'Roll a dice (or any number)',
  usage: 'dice [highest number]',
  async run(ctx) {
    const most = Math.min(Math.max(parseInt(ctx.args[0], 10) || 6, 2), 1000000);
    await ctx.reply(`🎲 ${1 + Math.floor(Math.random() * most)}`);
  },
};
