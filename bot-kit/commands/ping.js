export default {
  name: 'ping',
  about: 'Am I awake?',
  async run(ctx) {
    const min = Math.floor((Date.now() - ctx.bot.started) / 60000);
    await ctx.reply(`Pong! 🏓 Awake for ${Math.floor(min / 60)} h ${min % 60} min.`);
  },
};
