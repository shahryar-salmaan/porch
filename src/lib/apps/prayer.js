// Prayer times worked out in the browser with the usual astronomy formulas, the same as in the Android app:
// Karachi angles (Fajr and Isha at 18°) and Hanafi Asr. A mosque's own times can differ by a minute or two.
// Times are minutes since midnight in the city; a moment is a "wall clock" number: minutes since 1970 there.
import { addDays } from './dates.js';

export const CITIES = [
  ['Dhaka', 23.8103, 90.4125, 'Asia/Dhaka'], ['Chattogram', 22.3569, 91.7832, 'Asia/Dhaka'], ['Sylhet', 24.8949, 91.8687, 'Asia/Dhaka'],
  ['Khulna', 22.8456, 89.5403, 'Asia/Dhaka'], ['Rajshahi', 24.3745, 88.6042, 'Asia/Dhaka'], ['Barishal', 22.701, 90.3535, 'Asia/Dhaka'],
  ['Rangpur', 25.7439, 89.2752, 'Asia/Dhaka'], ['Mymensingh', 24.7471, 90.4203, 'Asia/Dhaka'], ['Cumilla', 23.4607, 91.1809, 'Asia/Dhaka'],
  ['Gazipur', 23.9999, 90.4203, 'Asia/Dhaka'], ['Narayanganj', 23.6238, 90.5, 'Asia/Dhaka'], ["Cox's Bazar", 21.4272, 92.0058, 'Asia/Dhaka'],
  ['Bogura', 24.8465, 89.3773, 'Asia/Dhaka'], ['Jashore', 23.1664, 89.2081, 'Asia/Dhaka'], ['Kolkata', 22.5726, 88.3639, 'Asia/Kolkata'],
  ['Makkah', 21.3891, 39.8579, 'Asia/Riyadh'], ['Madinah', 24.5247, 39.5692, 'Asia/Riyadh'], ['Dubai', 25.2048, 55.2708, 'Asia/Dubai'],
  ['Doha', 25.2854, 51.531, 'Asia/Qatar'], ['Riyadh', 24.7136, 46.6753, 'Asia/Riyadh'], ['Kuala Lumpur', 3.139, 101.6869, 'Asia/Kuala_Lumpur'],
  ['Singapore', 1.3521, 103.8198, 'Asia/Singapore'], ['London', 51.5072, -0.1276, 'Europe/London'], ['New York', 40.7128, -74.006, 'America/New_York'],
  ['Toronto', 43.6532, -79.3832, 'America/Toronto'], ['Sydney', -33.8688, 151.2093, 'Australia/Sydney'],
].map(([name, lat, lng, zone]) => ({ name, lat, lng, zone }));
export const PRAYERS = ['Fajr', 'Sunrise', 'Dhuhr', 'Asr', 'Maghrib', 'Isha'];

export const readCity = () => { try { return CITIES.find((c) => c.name === localStorage.getItem('porch.prayer.city')) || CITIES[0]; } catch { return CITIES[0]; } };
export const readShafi = () => { try { return localStorage.getItem('porch.prayer.shafi') === '1'; } catch { return false; } };
export const savePrayer = (key, value) => { try { localStorage.setItem(`porch.prayer.${key}`, value); } catch { /* private window: only for now */ } };

/** The city's clock at a moment: { day: 'YYYY-MM-DD', wall: minutes since 1970 on that clock }. */
export function cityNow(zone, ms = Date.now()) {
  const f = {};
  for (const p of new Intl.DateTimeFormat('en-GB', { timeZone: zone, hourCycle: 'h23', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' }).formatToParts(ms)) f[p.type] = p.value;
  const day = `${f.year}-${f.month}-${f.day}`;
  return { day, wall: Date.parse(`${day}T${f.hour}:${f.minute}:00Z`) / 60000 };
}
const wallOf = (day, minutes) => Date.parse(`${day}T00:00:00Z`) / 60000 + minutes;
export const wallClock = (wall) => new Date(wall * 60000).toISOString().slice(11, 16);

const rad = Math.PI / 180;
const sin = (d) => Math.sin(d * rad), cos = (d) => Math.cos(d * rad), tan = (d) => Math.tan(d * rad);
const wrap = (a, n) => a - n * Math.floor(a / n);

/** The six times of a day, as minutes since midnight in the city. */
export function timesOf(day, { lat, lng, zone }, shafi = false) {
  const middle = Date.parse(`${day}T12:00:00Z`);
  const offset = (cityNow(zone, middle).wall - middle / 60000) / 60;
  const jd = Date.parse(`${day}T00:00:00Z`) / 86400000 + 2440587.5 - lng / 360;
  const sun = (h) => {
    const d = jd + h / 24 - 2451545;
    const g = wrap(357.529 + 0.98560028 * d, 360), q = wrap(280.459 + 0.98564736 * d, 360);
    const l = wrap(q + 1.915 * sin(g) + 0.02 * sin(2 * g), 360), e = 23.439 - 0.00000036 * d;
    const ra = Math.atan2(cos(e) * sin(l), cos(l)) / rad / 15;
    return [Math.asin(sin(e) * sin(l)) / rad, q / 15 - wrap(ra, 24)];
  };
  const noon = (h) => wrap(12 - sun(h)[1], 24);
  const angle = (a, h, before) => {
    const [decl] = sun(h);
    const x = (-sin(a) - sin(decl) * sin(lat)) / (cos(decl) * cos(lat));
    const span = Math.acos(Math.min(1, Math.max(-1, x))) / rad / 15;
    return noon(h) + (before ? -span : span);
  };
  const asr = angle(-Math.atan(1 / ((shafi ? 1 : 2) + tan(Math.abs(lat - sun(13)[0])))) / rad, 13, false);
  return [angle(18, 5, true), angle(0.833, 6, true), noon(12), asr, angle(0.833, 18, false), angle(18, 18, false)]
    .map((h) => Math.floor(wrap(h + offset - lng / 15, 24) * 60 + 0.5) % 1440);
}

/** The five waqts of a day with start and end; Isha ends at the next Fajr. */
export function waqts(day, city, shafi) {
  const w = timesOf(day, city, shafi).map((m) => wallOf(day, m));
  if (w[5] < w[4]) w[5] += 1440; // far north in summer, Isha comes after midnight
  const fajr = wallOf(addDays(day, 1), timesOf(addDays(day, 1), city, shafi)[0]);
  return [['Fajr', w[0], w[1]], ['Dhuhr', w[2], w[3]], ['Asr', w[3], w[4]], ['Maghrib', w[4], w[5]], ['Isha', w[5], fajr]]
    .map(([name, start, end]) => ({ name, start, end }));
}
/** Times to avoid praying: after sunrise, just before midday, before sunset. */
export function avoidTimes(day, city, shafi) {
  const w = timesOf(day, city, shafi).map((m) => wallOf(day, m));
  return [{ name: 'sunrise', start: w[1], end: w[1] + 15 }, { name: 'midday', start: w[2] - 10, end: w[2] }, { name: 'sunset', start: w[4] - 15, end: w[4] }];
}
/** The waqt it is now (after midnight that is still yesterday's Isha), or null between sunrise and Dhuhr. */
export const currentWaqt = ({ day, wall }, city, shafi) =>
  [waqts(addDays(day, -1), city, shafi)[4], ...waqts(day, city, shafi)].find((w) => wall >= w.start && wall < w.end) || null;
/** The next prayer: { name, start }. */
export const nextPrayer = ({ day, wall }, city, shafi) =>
  [...waqts(day, city, shafi), ...waqts(addDays(day, 1), city, shafi)].find((w) => w.start > wall);
