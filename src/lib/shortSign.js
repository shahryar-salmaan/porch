// What a short message is about: done gets a tick, trouble a small alert sign.
// The Android app does the same (ShortMessage.kt), with the same examples in both tests.
const TROUBLE = /n['’]t\b|\bcannot\b|\bnot\b|\bno\b|\bfailed\b|went wrong|\btoo \w+/i;
const DONE = /\b(posted|deleted|removed|saved|copied|sent|shared|added|hidden|pinned|unpinned|reposted|bookmarked|joined|verified|confirmed|turned (on|off)|taken (off|away)|done|kept|snoozed|here|on|back)\b/i;

export function signOf(text) {
  if (TROUBLE.test(text)) return 'trouble';
  return text.length <= 45 && DONE.test(text) ? 'done' : null;
}

/** How long it stays: long enough to read, longer when there is something to press. */
export function staysFor(text, button) {
  const ms = Math.min(6500, Math.max(2400, 1800 + text.length * 55));
  return button ? Math.max(ms, 6000) : ms;
}
