// The counting behind Streaks, the same as in the Android app: clean time runs from the start,
// or from the last relapse after it.
import { addDays, daysBetween, isoDay } from './dates.js';

const DAY = 86400000;
export const MILESTONES = [1, 3, 7, 14, 30, 60, 90, 180, 365];
const at = (s) => new Date(s).getTime();
export const relapses = (s, logs) => logs.filter((l) => l.streak_id === s.id && l.kind === 'relapse').map((l) => at(l.happened_at)).sort((a, b) => a - b);

/** Every try, newest first: { from, to, ongoing, length } in milliseconds. */
export function attempts(s, logs, now = Date.now()) {
  const start = at(s.started_at);
  const marks = [start, ...relapses(s, logs).filter((r) => r > start)];
  return marks.map((from, i) => {
    const ongoing = i === marks.length - 1;
    const to = ongoing ? Math.max(now, from) : marks[i + 1];
    return { from, to, ongoing, length: to - from };
  }).reverse();
}
export const current = (s, logs, now) => attempts(s, logs, now)[0].length;
export const longest = (s, logs, now) => Math.max(...attempts(s, logs, now).map((a) => a.length));
export const relapseCount = (s, logs) => relapses(s, logs).filter((r) => r > at(s.started_at)).length;

export const nextMilestone = (days) => MILESTONES.find((m) => m > days) || (Math.floor(days / 365) + 1) * 365;
export const previousMilestone = (days) => (days >= 365 ? Math.floor(days / 365) * 365 : [0, ...MILESTONES].filter((m) => m <= days).pop());
/** How far to the next milestone, from 0 to 1. */
export function progress(length) {
  const days = Math.floor(length / DAY);
  const prev = previousMilestone(days);
  return Math.min(1, Math.max(0, (length / DAY - prev) / (nextMilestone(days) - prev)));
}

/** What a day was: 'clean', 'relapse', 'before' or 'future'. */
export function dayKind(s, logs, day, today = isoDay()) {
  if (day > today) return 'future';
  if (day < isoDay(new Date(s.started_at))) return 'before';
  return relapses(s, logs).some((r) => isoDay(new Date(r)) === day) ? 'relapse' : 'clean';
}
export function cleanDays(s, logs, today = isoDay()) {
  const start = isoDay(new Date(s.started_at));
  if (start > today) return 0;
  const bad = new Set(relapses(s, logs).map((r) => isoDay(new Date(r))).filter((d) => d >= start && d <= today));
  return daysBetween(start, today) + 1 - bad.size;
}

const checkins = (s, logs) => new Set(logs.filter((l) => l.streak_id === s.id && l.kind === 'checkin').map((l) => isoDay(new Date(l.happened_at))));
export const checkedIn = (s, logs, day = isoDay()) => checkins(s, logs).has(day);
/** Check-ins in a row up to today (or yesterday, if today's isn't done yet). */
export function checkInRun(s, logs, today = isoDay()) {
  const days = checkins(s, logs);
  let d = days.has(today) ? today : addDays(today, -1);
  let n = 0;
  while (days.has(d)) { n++; d = addDays(d, -1); }
  return n;
}
/** Money not spent during the current clean time, or null. */
export const saved = (s, logs, now) => (s.daily_cost ? Number(s.daily_cost) * Math.floor(current(s, logs, now) / 60000) / 1440 : null);

const unit = (t, n, word) => t(n === 1 ? `ma_1${word}` : `ma_n${word}`, { n: t.num(n) });
/** "12 days", "5 hours", "20 minutes" */
export function short(ms, t) {
  const m = Math.floor(ms / 60000), h = Math.floor(m / 60), d = Math.floor(h / 24);
  return d >= 1 ? unit(t, d, 'day') : h >= 1 ? unit(t, h, 'hour') : unit(t, m, 'minute');
}
/** "1 year 2 months", "12 days 4 hours", "3 hours 20 minutes" */
export function long(ms, t) {
  const m = Math.floor(ms / 60000), h = Math.floor(m / 60), d = Math.floor(h / 24);
  const two = (a, aw, b, bw) => unit(t, a, aw) + (b > 0 ? ` ${unit(t, b, bw)}` : '');
  if (d >= 365) return two(Math.floor(d / 365), 'year', Math.floor((d % 365) / 30), 'month');
  if (d >= 60) return two(Math.floor(d / 30), 'month', d % 30, 'day');
  if (d >= 1) return two(d, 'day', h % 24, 'hour');
  if (h >= 1) return two(h, 'hour', m % 60, 'minute');
  return unit(t, m, 'minute');
}
