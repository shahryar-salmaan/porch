// The world's cities (cities.txt, made by android/tools/cities.py; the Android app has the same file and searches the same way).
import { needsGuess, savePrayer } from './prayer.js';

export function parseCities(text) {
  const out = []; let zones = [];
  for (const line of text.split('\n')) {
    if (!line || line[0] === '#') continue;
    if (line[0] === '@') { zones = line.slice(1).split(' '); continue; }
    const f = line.split('\t');
    if (line[0] === '=') { out.push({ code: f[0].slice(1), name: f[1], key: flat(f[1]), other: (f[2] || '').split(',').filter(Boolean), places: [] }); continue; }
    const c = out[out.length - 1];
    c.places.push({ key: flat(f[0]), other: (f[4] || '').split(',').filter(Boolean), city: { name: f[0], lat: +f[1], lng: +f[2], zone: zones[+f[3]], country: c.code } });
  }
  return out;
}
export const flat = (s) => s.trim().normalize('NFD').replace(/\p{Mn}+/gu, '').toLowerCase();

let list = null;
/** Downloaded once, when it is needed. */
export function allCities() {
  list ||= import('./cities.txt?url').then((m) => fetch(m.default)).then((r) => { if (!r.ok) throw new TypeError('Failed to fetch'); return r.text(); }).then(parseCities)
    .catch((e) => { list = null; throw e; });
  return list;
}

/** Typed in English, French, Arabic...: cities whose name starts so, then those of a country, then the middle of a name. Bigger ones first. */
export function searchCities(all, typed, most = 60) {
  const q = flat(typed); if (!q) return [];
  const steps = [[], [], [], []];
  const starts = (x) => x.key.startsWith(q), also = (x) => x.other.some((o) => flat(o).startsWith(q));
  for (const c of all) {
    const land = q.length > 2 && (starts(c) || also(c));
    c.places.forEach((p, size) => {
      const step = starts(p) ? 0 : also(p) ? 1 : land ? 2 : q.length > 2 && p.key.includes(q) ? 3 : -1;
      if (step >= 0) steps[step].push([size, { city: p.city, country: c.name }]);
    });
  }
  return steps.flatMap((s) => s.sort((a, b) => a[0] - b[0])).slice(0, most).map((x) => x[1]);
}

/** The first city of the country that has most cities on this clock. */
export function biggestIn(all, zone) {
  let best = null, most = 0;
  for (const c of all) { const n = c.places.filter((p) => p.city.zone === zone).length; if (n > most) { most = n; best = c; } }
  return best?.places.find((p) => p.city.zone === zone)?.city || null;
}

/** Nothing chosen yet, and the device's clock isn't Bangladesh's: finds the city to start with. True when it changed. */
export async function guessCity() {
  const zone = needsGuess(); if (!zone) return false;
  const city = biggestIn(await allCities(), zone); if (!city) return false;
  savePrayer('guess', JSON.stringify({ ...city, for: zone }));
  return true;
}
