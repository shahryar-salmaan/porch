export default {
  name: 'unfollow',
  about: 'I stop following you, or someone you name',
  usage: 'unfollow [username]',
  who: 'bot owner',
  async run(ctx) {
    await ctx.unfollow(ctx.args[0]);
    return ctx.reply("I don't follow them any more.");
  },
};
