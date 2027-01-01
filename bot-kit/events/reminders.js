// Goes on with reminders from before a restart. "ready" happens once, when the bot has started.
import { startClock } from '../commands/remind.js';

export default { on: 'ready', run(ctx) { startClock(ctx.bot); } };
