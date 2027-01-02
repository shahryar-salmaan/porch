// /ai: asks the bot's AI. How it thinks is in core/ai.js, its settings are "ai" in config.json. Without them this stays hidden.
import { config } from '../core/config.js';

// for events people wrote themselves
export const ready = () => Boolean(config.ai.url && config.ai.model);
export const answer = (ctx) => ctx.bot.ai.answer(ctx);

export default {
  name: 'ai',
  aliases: ['ask'],
  about: 'Ask me anything',
  usage: 'ai why is the sky blue?',
  cooldown: 5,
  hidden: !ready(),
  run: (ctx) => (ctx.bot.ai.ready ? ctx.bot.ai.answer(ctx) : ctx.reply('My AI is not set up yet.')),
};
