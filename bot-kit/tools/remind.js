// "Remind me in two hours to call Mum." Uses the same clock as the command /remind.
import { addReminder } from '../commands/remind.js';

export default {
  name: 'remind',
  about: 'Reminds this person of something later, once. Work out the minutes from the time now.',
  takes: { what: { type: 'string', description: 'what to remind them of' }, minutes: { type: 'number', description: 'in how many minutes' } },
  needs: ['what', 'minutes'],
  where: 'chat',
  run(ctx, { what, minutes }) {
    const n = Number(minutes);
    if (!(n > 0 && n <= 366 * 1440)) return 'That time is not possible.';
    return addReminder(ctx, n * 60000, String(what).slice(0, 300)) ? `Set for ${new Date(Date.now() + n * 60000).toLocaleString('en-GB')}.` : 'They already have 10 reminders waiting.';
  },
};
