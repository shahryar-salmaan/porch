// Places to choose from when you add a location to a post: the same list the Android app has inside
// (`android/app/src/main/assets/places_bd.tsv`, copied into the site when it is built), downloaded only when asked for.
// Counts and orders the same way as `TripLogic.kt`; keep both the same, with the same examples in both tests.

export const FIRST = ['Dhaka', 'Chattogram', 'Sylhet', 'Rajshahi', 'Khulna', 'Barishal', 'Rangpur', 'Mymensingh', "Cox's Bazar"];

// Cities abroad where many people from Bangladesh live or travel. The app has the same (`WorldPlaces` in PlacePicker.kt).
export const WORLD = [
  ['London', 'United Kingdom'], ['Birmingham', 'United Kingdom'], ['Manchester', 'United Kingdom'], ['New York', 'United States'], ['Los Angeles', 'United States'],
  ['Toronto', 'Canada'], ['Sydney', 'Australia'], ['Melbourne', 'Australia'], ['Dubai', 'United Arab Emirates'], ['Abu Dhabi', 'United Arab Emirates'],
  ['Riyadh', 'Saudi Arabia'], ['Jeddah', 'Saudi Arabia'], ['Makkah', 'Saudi Arabia'], ['Madinah', 'Saudi Arabia'], ['Doha', 'Qatar'],
  ['Kuwait City', 'Kuwait'], ['Muscat', 'Oman'], ['Manama', 'Bahrain'], ['Kuala Lumpur', 'Malaysia'], ['Singapore', 'Singapore'],
  ['Tokyo', 'Japan'], ['Seoul', 'South Korea'], ['Kolkata', 'India'], ['Delhi', 'India'], ['Mumbai', 'India'],
  ['Rome', 'Italy'], ['Paris', 'France'], ['Berlin', 'Germany'], ['Istanbul', 'Türkiye'],
].map(([name, area]) => ({ name, area, kind: 'c', other: '' }));

let asked = null;
export function loadPlaces() {
  asked ||= fetch('/places_bd.tsv').then((r) => { if (!r.ok) throw new Error('no places'); return r.text(); }).then((text) => [...readPlaces(text), ...WORLD])
    .catch(() => { asked = null; return []; });
  return asked;
}

export function readPlaces(text) {
  return text.split('\n').filter((l) => l.trim() && !l.startsWith('#')).map((l) => l.split('\t')).filter((p) => p.length >= 5)
    .map(([name, area, kind, , , other = '']) => ({ name, area, kind, other }));
}

const plain = (s) => s.toLowerCase().replace(/[^\p{L}\p{N}\p{Mn}\p{Mc} ]/gu, '').trim();

/** Best matches first: the name begins with it, then another spelling, then a word of it, then anywhere. */
export function searchPlaces(all, typed, most = 8) {
  const words = plain(typed).split(' ').filter(Boolean);
  if (!words.length) return [];
  const q = words.join(' ');
  const found = [];
  for (const p of all) {
    const name = plain(p.name);
    const whole = `${name} ${plain(p.area)} ${p.other}`;
    const rank = name === q ? 0 : name.startsWith(q) ? 1 : p.other.split(',').some((o) => o.startsWith(q)) ? 2
      : name.includes(` ${q}`) ? 3 : words.every((w) => whole.includes(w)) ? 4 : -1;
    if (rank < 0) continue;
    const kind = 'cdubrsfa'.indexOf(p.kind);
    found.push([rank * 10 + (kind < 0 ? 8 : kind), p]);
  }
  return found.sort((a, b) => a[0] - b[0]).slice(0, most).map(([, p]) => p);
}

/** What the post says: "Dhanmondi, Dhaka"; a town, station or airport by its name alone. */
export function placeLabel(p) {
  const part = p.area.split(', ').pop();
  return ('cabrf'.includes(p.kind) || !part || part === p.name ? p.name : `${p.name}, ${part}`).slice(0, 80);
}

/** The places of your last posts, kept in this browser only. */
const key = (profile) => `porch-places-${profile}`;
export function recentPlaces(profile) {
  try { return JSON.parse(localStorage.getItem(key(profile)) || '[]'); } catch { return []; }
}
export function rememberPlace(profile, name) {
  try { localStorage.setItem(key(profile), JSON.stringify([name, ...recentPlaces(profile).filter((x) => x !== name)].slice(0, 4))); } catch { /* private window */ }
}
