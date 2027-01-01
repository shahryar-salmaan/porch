// What the one quiet line under a post is about. The same rules as talkOf in FeedCards.kt, same examples in both tests.
// The invitation comes only where nobody wrote yet and you gave a heart just now: most posts got hearts but no words (Dec 2026).
export function talkOf(post, { feed, me, said, hearted, likes }) {
  if (feed && said) return 'yours';
  if (post.peek) return 'peek';
  if (feed && hearted && !post.commentCount && (post.author_id || post.author?.id) !== me && !post.author?.is_bot) return 'first';
  return post.likedBy && likes > 0 ? 'liked' : 'nothing';
}

// What you did under posts since the page was opened, by profile and post: a heart, and the words you wrote.
const did = new Map();
const key = (me, post) => `${me}/${post}`;
export const talkDone = (me, post) => did.get(key(me, post)) || {};
export function noteTalk(me, post, change) {
  did.set(key(me, post), { ...talkDone(me, post), ...change });
}
