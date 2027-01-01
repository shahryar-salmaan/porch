// What is limited on someone's account (database update 178), in words. The same as Limits.kt, with the same examples in both tests.

/** "send messages, comment or post" */
export function limitedThings(l) {
  const w = [l.messages && 'send messages', l.comments && 'comment', l.posts && 'post'].filter(Boolean);
  return w.length < 2 ? w.join('') : `${w.slice(0, -1).join(', ')} or ${w[w.length - 1]}`;
}

export const limitTitle = (l) => (l.kind === 'ban' ? 'Your account is banned' : l.kind === 'suspension' ? 'Your account is suspended' : `You can't ${limitedThings(l)}`);

/** The database says which rule stopped it: 'violates row-level security policy "restricted: no messages"'. Null when it was something else. */
export function limitStopped(message) {
  const m = /restricted: no (messages|comments|posts|reposts|stories)/.exec(message || '');
  if (!m) return null;
  return `You can't ${m[1] === 'messages' ? 'send messages' : m[1] === 'comments' ? 'comment' : 'post'} for now. See why at the top of Home.`;
}
