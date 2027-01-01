// Writing an @name: what is being typed, who fits it, and taking a whole name away at once.
// Mentioning.kt does the same, with the same examples in both tests.
const TYPING = /(?:^|[^A-Za-z0-9._@/-])@([\p{L}\p{M}\p{N}._'-]{0,20})$/u;
const NAME = /(?<![A-Za-z0-9._@/-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])$/;

/** What is typed of a name before the cursor ('' right after the @), or null. */
export const typingName = (text, cursor) => TYPING.exec(text.slice(0, cursor))?.[1] ?? null;

/** Who fits: a name or username that starts with it first, then those that only contain it. The order given stays otherwise. */
export function fitting(typed, people) {
  const q = typed.toLowerCase();
  if (!q) return people;
  const rank = (p) => {
    const user = p.username.toLowerCase(); const name = (p.display_name || '').toLowerCase();
    if (user.startsWith(q) || name.split(' ').some((w) => w.startsWith(q))) return 0;
    return user.includes(q) || name.includes(q) ? 1 : 2;
  };
  return people.map((p) => [p, rank(p)]).filter(([, r]) => r < 2).sort((a, b) => a[1] - b[1]).map(([p]) => p);
}

/** Those who wrote last come first (lately: ids, the newest first); the others keep their order. */
export function latelyFirst(people, lately) {
  const at = (p) => { const i = lately.indexOf(p.id); return i < 0 ? lately.length : i; };
  return [...people].sort((a, b) => at(a) - at(b));
}

/** Where the @name that ends at `end` starts, when known(username) says it is one; null otherwise. */
export function wholeBefore(text, end, known) {
  if (end < text.length && /[\p{L}\p{N}_-]/u.test(text[end])) return null;
  const m = NAME.exec(text.slice(0, end));
  return m && known(m[1].toLowerCase()) ? m.index : null;
}

/** One letter was taken away right behind a whole name: the text without the whole name, and where the cursor goes. Null otherwise. */
export function withoutName(before, after, cursor, known) {
  if (after.length !== before.length - 1 || before.slice(0, cursor) + before.slice(cursor + 1) !== after) return null;
  const from = wholeBefore(before, cursor + 1, known);
  return from === null ? null : { text: before.slice(0, from) + before.slice(cursor + 1), cursor: from };
}
