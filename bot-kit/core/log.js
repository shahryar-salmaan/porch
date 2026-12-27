// What you see in the terminal. "logs": false in config.json makes it quiet; mistakes always show.
import { config } from './config.js';

export const clock = (d = new Date()) => [d.getHours(), d.getMinutes(), d.getSeconds()].map((n) => String(n).padStart(2, '0')).join(':');
export function log(words) { if (config.logs !== false) console.log(`${clock()}  ${words}`); }

/** Who did what and where, never the words of a message: "@sam in Tea group: /weather". */
export function line(u, did) {
  const where = u.chat ? (u.chat.kind === 'group' ? ` in ${u.chat.name || 'a group'}` : '') : (u.post ? ' under a post' : '');
  return `${u.from?.username ? `@${u.from.username}` : 'someone'}${where}: ${did}`;
}
