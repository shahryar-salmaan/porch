// What a bot did, in words: "120 messages, 4 comments". The app says the same (botDid in BotsTab.kt).
const WHAT = ['messages', 'comments', 'posts', 'reactions', 'photos', 'group changes'];

export const botDid = (did, t) => WHAT.filter((w) => did?.[w] > 0)
  .map((w) => t(`bots_${did[w] === 1 ? 'one' : 'n'}_${w.replace(' ', '_')}`, { n: did[w].toLocaleString('en') })).join(', ');

/** Is this bot of yours paused right now? */
export const isPaused = (b, now = Date.now()) => Boolean(b.paused_at) && (!b.paused_until || new Date(b.paused_until) > now);
