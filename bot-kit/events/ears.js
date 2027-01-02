// With "hearsGroup": true in config.json (under "ai"), the AI knows what was said in a group just before it was called.
// Those words then go to your AI service too, so say it in the bot's bio. Kept only in memory, for six hours at most.
export default {
  on: 'message',
  run(ctx) {
    const { ai } = ctx.bot;
    if (ai.ready && ai.set.hearsGroup && ctx.isGroup && !ctx.update.for_me) ai.hear(ctx.chat.id, ctx.from.name, ctx.text);
  },
};
