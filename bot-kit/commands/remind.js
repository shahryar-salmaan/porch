const UNIT = { s: 1000, m: 60000, h: 3600000, d: 86400000 };

export default {
  name: 'remind',
  about: 'I remind you later',
  usage: 'remind 10m drink water (s, m, h or d)',
  where: 'chat',
  async run(ctx) {
    const [, n, unit] = /^(\d{1,4})([smhd])$/i.exec(ctx.args[0] || '') || [];
    const what = ctx.args.slice(1).join(' ');
    if (!n || !what) return ctx.reply(`Like this: ${ctx.config.prefix}${this.usage}`);
    const all = ctx.store.get('reminders', []);
    if (all.filter((r) => r.person === ctx.from.id).length >= 10) return ctx.reply('You already have 10 reminders waiting.');
    all.push({ at: Date.now() + Number(n) * UNIT[unit.toLowerCase()], chat: ctx.chat.id, message: ctx.message.id, person: ctx.from.id, username: ctx.from.username, what });
    ctx.store.set('reminders', all);
    startClock(ctx.bot);
    return ctx.react('👍');
  },
};

// Reminders are kept in data.json, so they are still there after a restart.
let clock = null;
export function startClock(bot) {
  clock ||= setInterval(async () => {
    const all = bot.store.get('reminders', []); const due = all.filter((r) => r.at <= Date.now());
    if (!due.length) return;
    bot.store.set('reminders', all.filter((r) => r.at > Date.now()));
    for (const r of due) await bot.api.send(r.chat, `⏰ @${r.username} ${r.what}`, { replyTo: r.message }).catch((e) => console.error(e.message));
  }, 5000);
}
