// How disappearing messages are told. The Android app says the same: `ui/chats/Disappearing.kt`.

const ON = ' set new text messages to disappear after ';
const OFF = ' turned off disappearing messages';

/** The line a chat gets when somebody changes the timer: { who, after } (after null: turned off), or null for any other line. */
export function timerNews(line = '') {
  const i = line.lastIndexOf(ON);
  if (i >= 0) return { who: line.slice(0, i), after: line.slice(i + ON.length).replace(/\.$/, '') };
  return line.endsWith(OFF) ? { who: line.slice(0, -OFF.length), after: null } : null;
}

/**
 * How long a message still has, short: "45 sec", "12 min", "5 h", "6 days". A little over a whole number still is that
 * number: the device's clock is often some seconds behind the server's, and an hour was called "2 h".
 */
export function timeLeft(ms) {
  if (ms < 60_000) return `${Math.max(1, Math.floor(ms / 1000))} sec`;
  if (ms < 3_600_000) return `${Math.ceil((ms - 20_000) / 60_000)} min`;
  if (ms < 48 * 3_600_000) return `${Math.ceil((ms - 300_000) / 3_600_000)} h`;
  return `${Math.ceil((ms - 3_600_000) / 86_400_000)} days`;
}
