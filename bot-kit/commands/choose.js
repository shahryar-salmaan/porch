export default {
  name: 'choose',
  aliases: ['pick'],
  about: 'I pick one for you',
  usage: 'choose tea, coffee, juice',
  async run(ctx) {
    const from = ctx.text.split(/,|\bor\b/).map((x) => x.trim()).filter(Boolean);
    if (from.length < 2) return ctx.reply(`Give me at least two, like: ${ctx.config.prefix}choose tea, coffee`);
    return ctx.reply(`I say: ${from[Math.floor(Math.random() * from.length)]}`);
  },
};
