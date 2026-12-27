// The bot follows you, or somebody else: its followers, people it shares a chat with, bots and pages.
export default {
  name: 'follow',
  about: 'I follow you, or someone you name',
  usage: 'follow [username]',
  who: 'bot owner',
  cooldown: 3,
  async run(ctx) {
    const status = await ctx.follow(ctx.args[0]);
    return ctx.reply(status === 'pending' ? 'I asked to follow them.' : 'Following! 👋');
  },
};
