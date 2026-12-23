import { addDays, daysInMonth, weekday } from './dates.js';

/** Does a (maybe repeating) event happen on this day? The same rules as the Android app. */
export function happensOn(e, day) {
  const start = e.starts_on;
  if (!start || day < start) return false;
  if (day <= (e.ends_on || start)) return true;
  if (e.repeat === 'weekly') return weekday(day) === weekday(start);
  if (e.repeat === 'monthly') return day.slice(8) === start.slice(8);
  if (e.repeat === 'yearly') return day.slice(5) === start.slice(5);
  return false;
}

export const TASK_GROUPS = ['overdue', 'today', 'tomorrow', 'week', 'later', 'nodate'];
export function taskGroup(due, today) {
  if (!due) return 'nodate';
  if (due < today) return 'overdue';
  if (due === today) return 'today';
  if (due === addDays(today, 1)) return 'tomorrow';
  return due < addDays(today, 7) ? 'week' : 'later';
}
const by = (...keys) => (a, b) => { for (const k of keys) { const x = k(a), y = k(b); if (x < y) return -1; if (x > y) return 1; } return 0; };
export const taskOrder = by((x) => x.due_on || '9', (x) => x.due_time || '9', (x) => -x.priority, (x) => x.created_at || '9');

/** Friends' birthdays on a day (29 February is kept on the 28th in other years by the database's date). */
export const birthdaysOn = (list, day) => list.filter((b) => String(b.next_birthday).slice(5, 10) === day.slice(5));

export function noteMatches(n, query) {
  const q = query.trim().toLowerCase();
  return !q || n.title.toLowerCase().includes(q) || n.body.toLowerCase().includes(q) || (n.checklist || []).some((i) => i.t.toLowerCase().includes(q));
}
export const noteEmpty = (n) => !n.title.trim() && !n.body.trim() && !(n.checklist || []).some((i) => i.t.trim());

/** Moves a chosen day into another month, keeping the day number where it exists. */
export const sameDayIn = (month, day) => `${month}-${String(Math.min(Number(day.slice(8)), daysInMonth(month))).padStart(2, '0')}`;
