// Days as 'YYYY-MM-DD' and times as 'HH:MM', the way the database keeps them. A day is counted at noon UTC,
// so clocks going forward or back never move it.
const p2 = (n) => String(n).padStart(2, '0');
export const isoDay = (d = new Date()) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
const noon = (day) => new Date(`${day}T12:00:00Z`);
export const addDays = (day, n) => new Date(noon(day).getTime() + n * 86400000).toISOString().slice(0, 10);
export const daysBetween = (a, b) => Math.round((noon(b) - noon(a)) / 86400000);
export const weekday = (day) => noon(day).getUTCDay(); // Sunday = 0
export const addMonths = (month, n) => {
  const [y, m] = month.split('-').map(Number);
  const total = y * 12 + m - 1 + n;
  return `${Math.floor(total / 12)}-${p2((total % 12) + 1)}`;
};
export const daysInMonth = (month) => { const [y, m] = month.split('-').map(Number); return new Date(Date.UTC(y, m, 0)).getUTCDate(); };

const locale = (lang) => (lang === 'bn' ? 'bn-BD' : 'en-GB');
export const showDay = (day, options, lang) => noon(day).toLocaleDateString(locale(lang), { timeZone: 'UTC', ...options });
export const monthName = (month, lang) => showDay(`${month}-01`, { month: 'long', year: 'numeric' }, lang);

/** "Today", "Tomorrow", "Yesterday", "Fri" within a week, else "12 Jan" (with the year when it isn't this one). */
export function dayLabel(day, t, today = isoDay()) {
  const n = daysBetween(today, day);
  if (n === 0) return t('ma_today');
  if (n === 1) return t('ma_tomorrow');
  if (n === -1) return t('ma_yesterday');
  if (n > 1 && n < 7) return showDay(day, { weekday: 'short' }, t.lang);
  return showDay(day, { day: 'numeric', month: 'short', ...(day.slice(0, 4) === today.slice(0, 4) ? {} : { year: 'numeric' }) }, t.lang);
}

/** '15:38' or '15:38:00' → "3:38 PM" */
export function clock(time) {
  if (!time) return '';
  const [h, m] = time.split(':').map(Number);
  return `${h % 12 || 12}:${p2(m)} ${h < 12 ? 'AM' : 'PM'}`;
}
export const isoTime = (d = new Date()) => `${p2(d.getHours())}:${p2(d.getMinutes())}`;

/** The weeks of a month as rows of seven days, Sunday first, with the neighbours' days filled in. */
export function monthGrid(month) {
  const first = `${month}-01`;
  const lead = weekday(first);
  const cells = Math.ceil((lead + daysInMonth(month)) / 7) * 7;
  return Array.from({ length: cells }, (_, i) => addDays(first, i - lead));
}
