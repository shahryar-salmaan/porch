export default {
  name: 'rename',
  about: 'Give the group a new name',
  usage: 'rename New name',
  who: 'group admin',
  where: 'group',
  async run(ctx) {
    if (!ctx.text) return ctx.reply(`Like this: ${ctx.config.prefix}${this.usage}`);
    return ctx.group('rename', { text: ctx.text });
  },
};
