import { addDays, addMonths, daysBetween, daysInMonth, weekday } from './dates.js';

/** Working days in Bangladesh: Sunday to Thursday. */
const workday = (day) => weekday(day) < 5;
export const REPEATS = ['none', 'daily', 'weekdays', 'weekly', 'monthly', 'yearly'];

/** Does a (maybe repeating) event happen on this day? The same rules as the Android app. */
export function happensOn(e, day) {
  const start = e.starts_on;
  if (!start || day < start) return false;
  if (day <= (e.ends_on || start)) return true;
  if (e.repeat === 'daily') return true;
  if (e.repeat === 'weekdays') return workday(day);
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
/** Where a note stands when arranged by hand (update 117): its own place, or when it was made. Bigger is higher. */
export const placeOf = (n) => n.position ?? (n.created_at ? Date.parse(n.created_at) / 1000 : 1e12);
/** The number between a note's new neighbours, so moving one changes only that one. */
export const placeBetween = (above, below) => (above && below ? (placeOf(above) + placeOf(below)) / 2 : below ? placeOf(below) + 1 : above ? placeOf(above) - 1 : null);
/** Rename a label on every note, or take it off (next = null). */
export const relabel = (notes, old, next) => notes.filter((n) => n.labels.includes(old)).map((n) => ({ ...n, labels: [...new Set(n.labels.map((l) => (l === old ? next : l)).filter(Boolean))] }));
export const noteEmpty = (n) => !n.title.trim() && !n.body.trim() && !(n.checklist || []).some((i) => i.t.trim());

/** Moves a chosen day into another month, keeping the day number where it exists. */
export const sameDayIn = (month, day) => `${month}-${String(Math.min(Number(day.slice(8)), daysInMonth(month))).padStart(2, '0')}`;

/** The next day of a repeating task: the first one after both its date and today, so a late one doesn't come back late. */
export function nextDue(due, repeat, today) {
  const after = due > today ? due : today;
  if (repeat === 'daily' || repeat === 'weekdays') { let d = addDays(after, 1); while (repeat === 'weekdays' && !workday(d)) d = addDays(d, 1); return d; }
  if (repeat === 'weekly') return addDays(due, 7 * (Math.floor(daysBetween(due, after) / 7) + 1));
  if (repeat !== 'monthly' && repeat !== 'yearly') return null;
  const step = repeat === 'monthly' ? 1 : 12;
  for (let n = step; ; n += step) { const d = sameDayIn(addMonths(due.slice(0, 7), n), due); if (d > after) return d; }
}

/** What ticking a task changes: the task and, when it repeats, the next one (the ticked one stops repeating). */
export function ticked(task, today, now, newId) {
  if (task.done) return [{ ...task, done: false, done_at: null }];
  const done = { ...task, done: true, done_at: now, repeat: 'none' };
  const next = nextDue(task.due_on || today, task.repeat, today);
  if (!next) return [done];
  const again = { ...task, id: newId(), due_on: next, steps: task.steps?.map((s) => ({ ...s, d: false })) || null };
  delete again.created_at;
  delete again.updated_at;
  return [done, again];
}

const DAYS = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday'], ANY = DAYS.join('|');
const EVERY_DAY = /\bevery ?day\b|\bdaily\b/i, EVERY = new RegExp(`\\bevery (week|month|year|workday|weekday|${ANY})\\b`, 'i');
const DAY = new RegExp(`\\b(today|tonight|tomorrow|(?:on |next )(?:${ANY}|sun|mon|tue|wed|thu|fri|sat)|${ANY})\\b`, 'i');
const CLOCK = /\b(?:at )?(1[0-2]|0?[1-9])(?:[:.]([0-5]\d))? ?(am|pm)\b|\b(?:at )?([01]?\d|2[0-3]):([0-5]\d)\b/i, BANGS = /(?:^|\s)(!{1,2})(?=\s|$)/;
/** What was typed in "Add a task", understood: "Pay rent tomorrow 5pm !!". The same as in the Android app. */
export function parseQuick(text, today, now = '00:00') {
  let left = text, due = null, time = null, priority = 0, repeat = 'none';
  const coming = (name) => { const w = DAYS.findIndex((d) => d.startsWith(name.slice(0, 3))); return addDays(today, (w - weekday(today) + 7) % 7); };
  const take = (re, got) => { const m = re.exec(left); if (m) { got(m); left = left.slice(0, m.index) + left.slice(m.index + m[0].length); } };
  take(BANGS, (m) => { priority = m[1].length; });
  take(EVERY_DAY, () => { repeat = 'daily'; });
  if (repeat === 'none') take(EVERY, (m) => {
    const w = m[1].toLowerCase();
    repeat = { week: 'weekly', month: 'monthly', year: 'yearly', workday: 'weekdays', weekday: 'weekdays' }[w] || 'weekly';
    if (DAYS.includes(w)) due = coming(w);
  });
  take(CLOCK, (m) => { time = m[1] ? `${String((Number(m[1]) % 12) + (m[3].toLowerCase() === 'pm' ? 12 : 0)).padStart(2, '0')}:${m[2] || '00'}` : `${m[4].padStart(2, '0')}:${m[5]}`; });
  if (!due) take(DAY, (m) => {
    const w = m[1].toLowerCase();
    if (w === 'today' || w === 'tonight') { due = today; if (w === 'tonight' && !time) time = '20:00'; }
    else if (w === 'tomorrow') due = addDays(today, 1);
    else { due = coming(w.split(' ').pop()); if (w.startsWith('next ') && due === today) due = addDays(due, 7); }
  });
  if (!due && (time || repeat !== 'none')) {
    due = time && time < now ? addDays(today, 1) : today;
    while (repeat === 'weekdays' && !workday(due)) due = addDays(due, 1);
  }
  const title = left.replace(/\s+/g, ' ').trim();
  return title ? { title, due, time, priority, repeat } : { title: text.trim(), due: null, time: null, priority: 0, repeat: 'none' };
}

/** The same few days every year in Bangladesh. Days that follow the moon move, and are not guessed here. */
export const holiday = (day) => ({ '02-21': 'International Mother Language Day', '03-26': 'Independence Day', '04-14': 'Pohela Boishakh', '05-01': 'May Day', '12-16': 'Victory Day', '12-25': 'Christmas Day' }[day.slice(5)] || null);
/** Event colours by the name kept in the database ('' is red, as events always were). */
export const EVENT_COLORS = { '': '#e5484d', orange: '#f2711c', yellow: '#d9a300', green: '#1fa35b', teal: '#0e8c8c', purple: '#8e4ec6', gray: '#8b8d98' };
export const eventColor = (name) => EVENT_COLORS[name] || EVENT_COLORS[''];
/** A task made from a note: its title or first line, its list as steps, the rest as details. Null when the note is empty. */
export function taskFrom(n, id) {
  const lines = (n.body || '').trim().split('\n'), all = (n.checklist || []).filter((i) => i.t.trim()), named = Boolean((n.title || '').trim());
  const title = (named ? n.title : n.checklist ? all[0]?.t || '' : lines[0]).trim().slice(0, 300);
  if (!title) return null;
  const steps = (named ? all : all.slice(1)).slice(0, 50);
  return { id, title, notes: n.checklist ? '' : (named ? n.body || '' : lines.slice(1).join('\n')).trim().slice(0, 2000), steps: steps.length ? steps : null, list: '', due_on: null, due_time: null, priority: 0, done: false, repeat: 'none' };
}
export const wordsIn = (n) => [n.title, n.body, ...(n.checklist || []).map((i) => i.t)].join(' ').split(/\s+/).filter(Boolean).length;
