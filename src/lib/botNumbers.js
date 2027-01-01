// What a bot did, in words: "120 messages, 4 comments". The app says the same (botDid in BotsTab.kt).
const WHAT = ['messages', 'comments', 'posts', 'reactions', 'photos', 'group changes'];

export const botDid = (did, t) => WHAT.filter((w) => did?.[w] > 0)
  .map((w) => t(`bots_${did[w] === 1 ? 'one' : 'n'}_${w.replace(' ', '_')}`, { n: did[w].toLocaleString('en') })).join(', ');

/** Is this bot of yours paused right now? */
export const isPaused = (b, now = Date.now()) => Boolean(b.paused_at) && (!b.paused_until || new Date(b.paused_until) > now);

/** May a bot be called this? The same rule as in the database and the app (OwnBots.goodName). */
export const goodBotName = (u) => /^([a-z0-9][a-z0-9._-]{0,16})?bot$/.test(u) && !/[._-]{2}/.test(u);
