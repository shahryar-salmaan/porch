// Asks an AI. Fill in "ai" in config.json (address, key, model) with any service that offers the common
// "chat completions" way of asking; most do. Without it, this command stays hidden.
import { config } from '../core/config.js';

export const ready = () => Boolean(config.ai.url && config.ai.model);

export async function answer(ctx) {
  const about = [
    ctx.post && `The post (by ${ctx.post.from?.name}): ${ctx.post.text}`,
    ctx.quoted?.text && `They answered to ${ctx.quoted.from?.name || 'someone'}: ${ctx.quoted.text}`,
    `${ctx.from.name} asks: ${ctx.text || 'What do you think of this?'}`,
  ].filter(Boolean).join('\n\n').slice(0, 8000);
  await ctx.typing();
  const r = await fetch(config.ai.url, {
    method: 'POST', signal: AbortSignal.timeout(60000),
    headers: { 'content-type': 'application/json', ...(config.ai.key && { authorization: `Bearer ${config.ai.key}` }) },
    body: JSON.stringify({ model: config.ai.model, messages: [
      { role: 'system', content: `${config.ai.about}${ctx.chat ? '' : ' Keep it under 450 letters.'}` }, { role: 'user', content: about }] }),
  });
  const said = (await r.json().catch(() => null))?.choices?.[0]?.message?.content;
  if (!said) throw new Error(`the AI answered ${r.status}`);
  await ctx.reply(said.trim());
}

export default {
  name: 'ai',
  aliases: ['ask'],
  about: 'Ask me anything',
  usage: 'ai why is the sky blue?',
  cooldown: 10,
  hidden: !ready(),
  run: (ctx) => (ready() ? answer(ctx) : ctx.reply('My AI is not set up yet.')),
};
