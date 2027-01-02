import { randomUUID } from 'node:crypto';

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
    if (!addReminder(ctx, Number(n) * UNIT[unit.toLowerCase()], what)) return ctx.reply('You already have 10 reminders waiting.');
    return ctx.react('👍');
  },
};

/** False when this person already has ten of them. The AI's tool uses it too. */
export function addReminder(ctx, ms, what) {
  const all = ctx.store.get('reminders', []);
  if (all.filter((r) => r.person === ctx.from.id).length >= 10) return false;
  all.push({ once: randomUUID(), at: Date.now() + ms, chat: ctx.chat.id, message: ctx.message.id, person: ctx.from.id, username: ctx.from.username, what });
  ctx.store.set('reminders', all);
  ctx.store.saveNow?.();
  startClock(ctx.bot);
  return true;
}

// Reminders are kept in data.json, so they are still there after a restart.
const started = new WeakSet();
export function startClock(bot) {
  if (started.has(bot)) return;
  started.add(bot);
  let running = false;
  const { store } = bot;
  setInterval(async () => {
    if (running) return;
    running = true;
    try {
      const all = store.get('reminders', []);
      const due = all.filter(r => r.at <= Date.now() && (r.retryAt || 0) <= Date.now());
      for (const r of due) {
        // Older data files have no ID. Save one before sending, even on the first attempt.
        if (!r.once) {
          r.once = randomUUID();
          store.set('reminders', store.get('reminders', []));
          try { store.saveNow?.(); }
          catch (e) { delete r.once; throw e; }
        }
        try {
          await bot.api.send(r.chat, `⏰ @${r.username} ${r.what}`, { replyTo: r.message, once: r.once });
        } catch (e) {
          if (e.message !== 'bot is not in this chat') {
            r.delay = Math.min(600000, (r.delay || 5000) * 2);
            r.retryAt = Date.now() + r.delay;
            store.set('reminders', store.get('reminders', []));
            store.saveNow?.();
            continue;
          }
          console.error('Reminder could not be delivered.');
        }
        store.set('reminders', store.get('reminders', []).filter(item => item.once !== r.once));
        store.saveNow?.();
      }
    } catch (e) { console.error(`⚠️  reminders: ${e.message}`); }
    finally { running = false; }
  }, 5000);
}
