// Prayer times worked out in the browser with the usual astronomy formulas, the same as in the Android app:
// any city in the world (cities.js), by the rule usual in its country. A mosque's own times can differ by a few minutes.
// Times are minutes since midnight in the city; a moment is a "wall clock" number: minutes since 1970 there.
import { addDays } from './dates.js';

const OLD = { Kolkata: 'IN', Makkah: 'SA', Madinah: 'SA', Riyadh: 'SA', Dubai: 'AE', Doha: 'QA', 'Kuala Lumpur': 'MY', Singapore: 'SG', London: 'GB', 'New York': 'US', Toronto: 'CA', Sydney: 'AU' };
// The first versions knew these by name; a browser can still have one saved so.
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
].map(([name, lat, lng, zone]) => ({ name, lat, lng, zone, country: OLD[name] || 'BD' }));
export const PRAYERS = ['Fajr', 'Sunrise', 'Dhuhr', 'Asr', 'Maghrib', 'Isha'];

// How a country works its times out, the same list as PrayerTimes.kt: [key, name, Fajr angle, Isha angle, Isha minutes after Maghrib,
// angle of Maghrib where it is later than sunset, minutes added to the six times]. Source: api.aladhan.com/v1/methods.
export const METHODS = [
  ['karachi', 'University of Islamic Sciences, Karachi', 18, 18], ['mwl', 'Muslim World League', 18, 17],
  ['morocco', 'Morocco, Ministry of Habous', 19, 17, 0, 0, [0, 0, 5, 0, 5, 0]], ['algeria', 'Algeria, Ministry of Religious Affairs', 18, 17],
  ['tunisia', 'Tunisia, Ministry of Religious Affairs', 18, 18], ['egypt', 'Egyptian General Authority of Survey', 19.5, 17.5],
  ['makkah', 'Umm al-Qura University, Makkah', 18.5, 0, 90], ['gulf', 'Gulf region', 19.5, 0, 90],
  ['dubai', 'United Arab Emirates', 18.2, 18.2, 0, 0, [0, 0, 3, 0, 3, 0]], ['qatar', 'Qatar', 18, 0, 90], ['kuwait', 'Kuwait', 18, 17.5],
  ['jordan', 'Jordan, Ministry of Awqaf', 18, 18, 0, 0, [0, 0, 0, 0, 5, 0]], ['turkey', 'Turkey, Diyanet', 18, 17, 0, 0, [0, -7, 5, 4, 7, 0]],
  ['tehran', 'University of Tehran', 17.7, 14, 0, 4.5], ['singapore', 'Malaysia, Singapore and Indonesia', 20, 18],
  ['russia', 'Russia, Spiritual Administration of Muslims', 16, 15], ['france', 'France, UOIF', 12, 12],
  ['portugal', 'Portugal, Islamic Community of Lisbon', 18, 0, 77, 0, [0, 0, 0, 0, 3, 0]], ['isna', 'Islamic Society of North America', 15, 15],
].map(([key, label, fajr, isha, ishaMinutes = 0, maghribAngle = 0, plus = [0, 0, 0, 0, 0, 0]]) => ({ key, label, fajr, isha, ishaMinutes, maghribAngle, plus }));
const RULES = { karachi: 'BD PK IN AF LK NP BT MM', morocco: 'MA EH', algeria: 'DZ', tunisia: 'TN', egypt: 'EG SD LY SY LB IQ PS', makkah: 'SA YE', gulf: 'BH OM', dubai: 'AE',
  qatar: 'QA', kuwait: 'KW', jordan: 'JO', turkey: 'TR', tehran: 'IR', singapore: 'MY SG ID BN', russia: 'RU', france: 'FR', portugal: 'PT', isna: 'US CA' };
/** The rule usual in a country; the Muslim World League's where there is no own one. */
export const methodOf = (country) => { const key = Object.keys(RULES).find((k) => RULES[k].split(' ').includes(country)) || 'mwl'; return METHODS.find((m) => m.key === key); };
/** Where most mosques pray the later (Hanafi) Asr. */
export const hanafi = (country) => 'BD PK IN AF NP BT MM UZ KZ KG TJ TM'.split(' ').includes(country);

const read = (key) => { try { return localStorage.getItem(`porch.prayer.${key}`); } catch { return null; } };
const here = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'Asia/Dhaka';
const parse = (text) => { try { const c = JSON.parse(text); return c && c.zone && Number.isFinite(c.lat) ? c : null; } catch { return null; } };
/** The city you chose, or the biggest one with this device's clock (found by guessCity in cities.js; only the time zone is read, never where you are). */
export function readCity() {
  const chosen = parse(read('place')) || CITIES.find((c) => c.name === read('city'));
  if (chosen) return chosen;
  const guess = parse(read('guess'));
  return guess && guess.for === here() ? guess : CITIES[0];
}
export const needsGuess = () => !parse(read('place')) && !read('city') && here() !== 'Asia/Dhaka' && parse(read('guess'))?.for !== here() ? here() : null;
/** Until you choose, the country decides about Asr and the rule. */
export const readShafi = (city = readCity()) => { const own = read('shafi'); return own === null ? !hanafi(city.country) : own === '1'; };
export const chosenMethod = () => METHODS.find((m) => m.key === read('method')) || null;
export const MOST_MINE = 30, NONE = [0, 0, 0, 0, 0, 0];
/** Your own minutes for the six times, so they are your mosque's ("-2,0,0,5,3,0"). For one city and calculation: choosing another starts at 0. */
export function parseMine(text) {
  const m = (text || '').split(',').map((n) => (/^-?\d+$/.test(n) ? Math.max(-MOST_MINE, Math.min(MOST_MINE, Number(n))) : 0));
  return m.length === 6 ? m : NONE;
}
export const readMine = () => parseMine(read('mine'));
export const savePrayer = (key, value) => { try { if (value === null) localStorage.removeItem(`porch.prayer.${key}`); else localStorage.setItem(`porch.prayer.${key}`, value); } catch { /* private window: only for now */ } };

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

const ramadan = (day) => { try { return new Intl.DateTimeFormat('en-u-ca-islamic-umalqura-nu-latn', { month: 'numeric', timeZone: 'UTC' }).format(new Date(`${day}T12:00:00Z`)) === '9'; } catch { return false; } };

/** The six times of a day, as wall clock numbers of the city (far north in summer, Maghrib and Isha can come after midnight). */
export function moments(day, { lat, lng, zone, country = 'BD' }, shafi = false, method = { ...(chosenMethod() || methodOf(country)), mine: readMine() }) {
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
  const side = (a, h, at) => { const [decl] = sun(h); return (-sin(a) - sin(decl) * sin(at)) / (cos(decl) * cos(at)); };
  // Where the sun doesn't rise or set at all that day: the nearest place in the same direction where it does.
  let there = lat;
  while (Math.abs(there) > 50 && (Math.abs(side(0.833, 6, there)) >= 1 || Math.abs(side(0.833, 18, there)) >= 1)) there -= there > 0 ? 0.5 : -0.5;
  /** null: the sun never gets that low that night. */
  const angle = (a, h, before) => {
    const x = side(a, h, there);
    if (x < -1 || x > 1) return null;
    const span = Math.acos(x) / rad / 15;
    return noon(h) + (before ? -span : span);
  };
  const sunrise = angle(0.833, 6, true), sunset = angle(0.833, 18, false), night = 24 - (sunset - sunrise);
  const asr = angle(-Math.atan(1 / ((shafi ? 1 : 2) + tan(Math.abs(there - sun(13)[0])))) / rad, 13, false);
  // In northern summers dawn and dusk meet: then Fajr and Isha take their share of the night, as mosques there do.
  const fajr = Math.max(angle(method.fajr, 5, true) ?? -99, sunrise - (method.fajr / 60) * night);
  const maghrib = method.maghribAngle ? Math.min(angle(method.maghribAngle, 18, false) ?? 99, sunset + (method.maghribAngle / 60) * night) : sunset;
  const mine = method.mine || NONE;
  const wait = method.key === 'makkah' && ramadan(day) ? 120 : method.ishaMinutes; // Umm al-Qura: two hours in Ramadan
  const isha = wait ? maghrib + (wait + method.plus[4]) / 60 : Math.min(angle(method.isha, 18, false) ?? 99, sunset + (method.isha / 60) * night);
  const mid = noon(12), shift = offset - lng / 15;
  const clock = wrap(mid + shift, 24) - mid; // from the sun's hours to the city's clock
  return [fajr, sunrise, mid, asr, maghrib, isha].map((h, i) => wallOf(day, Math.floor((h + clock) * 60 + 0.5) + method.plus[i] + mine[i]));
}
/** The same as minutes since midnight. */
export const timesOf = (day, city, shafi) => moments(day, city, shafi).map((w) => wrap(w, 1440));

/** The five waqts of a day with start and end; Isha ends at the next Fajr. */
export function waqts(day, city, shafi) {
  const w = moments(day, city, shafi);
  const [fajr] = moments(addDays(day, 1), city, shafi);
  return [['Fajr', w[0], w[1]], ['Dhuhr', w[2], w[3]], ['Asr', w[3], w[4]], ['Maghrib', w[4], w[5]], ['Isha', w[5], fajr]]
    .map(([name, start, end]) => ({ name, start, end }));
}
/** Times to avoid praying: after sunrise, just before midday, before sunset. */
export function avoidTimes(day, city, shafi) {
  const w = moments(day, city, shafi);
  return [{ name: 'sunrise', start: w[1], end: w[1] + 15 }, { name: 'midday', start: w[2] - 10, end: w[2] }, { name: 'sunset', start: w[4] - 15, end: w[4] }];
}
/** The waqt it is now (after midnight that is still yesterday's Isha), or null between sunrise and Dhuhr. */
export const currentWaqt = ({ day, wall }, city, shafi) =>
  [waqts(addDays(day, -1), city, shafi)[4], ...waqts(day, city, shafi)].find((w) => wall >= w.start && wall < w.end) || null;
/** The next prayer: { name, start }. */
export const nextPrayer = ({ day, wall }, city, shafi) =>
  [waqts(addDays(day, -1), city, shafi)[4], ...waqts(day, city, shafi), ...waqts(addDays(day, 1), city, shafi)].find((w) => w.start > wall);
