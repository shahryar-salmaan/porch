// Where the new messages start when you open a chat with several of them: a line above the first one, and a button
// that goes there. The Android app does the same (NewMessages.kt), with the same examples in both tests.
export const NEW_LINE_FROM = 4;   // fewer are all in sight anyway

/**
 * [messages]: oldest first. [readTo]: what you had read when you opened the chat, [newest]: the newest message then.
 * null when no line is needed; else how many, the first one's id (null while it isn't loaded), and whether there are more.
 */
export function newHere(messages, readTo, newest, me, allLoaded) {
  if (!(readTo > 0)) return null;
  const list = messages.filter((m) => m.id > readTo && m.id <= newest && m.sender_id !== me && m.kind !== 'system');
  if (list.length < NEW_LINE_FROM) return null;
  const whole = allLoaded || messages.some((m) => m.id > 0 && m.id <= readTo);
  return { count: list.length, first: whole ? list[0].id : null, more: !whole };
}
