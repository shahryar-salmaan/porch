// Which messages' reactions were asked for already. A message that only just arrived has none yet, and a
// reaction to it comes by itself, so a new message alone asks nothing (it used to load 200 messages' reactions).
// The same rule as ReactionsAsked in the Android app.
export function reactionsAsked(now = Date.now) {
  let why = null;
  const have = new Set();
  return {
    done(reason, ids) { why = reason; for (const id of ids) have.add(id); },
    covers: (reason, messages) => why === reason && messages.every((m) => !(m.id > 0) || have.has(m.id)
      || Math.abs(now() - new Date(m.created_at).getTime()) < 60000),
  };
}
