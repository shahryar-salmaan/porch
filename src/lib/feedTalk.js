// What the one quiet line under a post is about. The same rules as talkOf in FeedCards.kt, same examples in both tests.
export function talkOf(post, { feed, said }) {
  if (feed && said) return 'yours';
  if (post.peek) return 'peek';
  return 'nothing';
}

// What you did under posts since the page was opened, by profile and post: the words you wrote.
const did = new Map();
const key = (me, post) => `${me}/${post}`;
export const talkDone = (me, post) => did.get(key(me, post)) || {};
export function noteTalk(me, post, change) {
  did.set(key(me, post), { ...talkDone(me, post), ...change });
}
