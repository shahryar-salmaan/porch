// Posts on the bot's own profile. Porch has to allow it first: Settings, then Developer, then your bot.
export default {
  name: 'post',
  about: 'Write a post on my profile',
  usage: 'post Hello Porch!',
  who: 'bot owner',
  cooldown: 10,
  async run(ctx) {
    if (!ctx.text) return ctx.reply(`Like this: ${ctx.config.prefix}${this.usage}`);
    await ctx.api.call('post', { text: ctx.text });
    await ctx.reply('Posted.').catch(() => console.error('Posted, but confirmation failed.'));
  },
};
