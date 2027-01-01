// Somebody's first minutes in Porch: a picture, then a few people. The rules are the same as in the Android app
// (Welcome.kt, and usernamesFrom in Components.kt), with the same examples in both tests.
const DAY = 24 * 3600000;

// Made in the last days, and the only profile here: somebody's second profile isn't a new person.
export function isNewPerson(me, profiles, days = 3, now = Date.now()) {
  if (!me || me.is_page || me.is_bot || (profiles || []).filter((p) => !p.is_page && !p.is_bot).length !== 1) return false;
  const made = Date.parse(me.created_at || '');
  return Number.isFinite(made) && Math.abs(now - made) < days * DAY;
}

// What to show: nothing when a picture is there and people are followed (done in the app, or another browser).
export const welcomeSteps = (picture, following) => [!picture && 'picture', following < 3 && 'people'].filter(Boolean);

const valid = (u) => /^[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]$/.test(u) && !/[._-]{2}/.test(u) && !u.endsWith('bot') && /[a-z]/.test(u);

// Usernames to offer for a name; none when it has too few Latin letters.
export function usernamesFrom(name, number = 10 + Math.floor(Math.random() * 90)) {
  const words = name.normalize('NFD').toLowerCase().replace(/\p{M}/gu, '').split(/[^a-z0-9]+/).filter(Boolean).slice(0, 3);
  const whole = words.join('.').slice(0, 17).replace(/\.+$/, '');
  return [...new Set([whole, words.join('').slice(0, 17), whole + number, (words[0] || '').slice(0, 15) + number].filter(valid))];
}
