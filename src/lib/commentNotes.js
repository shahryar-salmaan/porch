// The comment behind a notification ("Rafi commented on your post"), so its words stand there with a heart and Reply.
// Both are saved in one step, so they carry the very same time: never a guess. The same in the Android app (Repo.withComments, SaidIt.kt).
import { mutedMatch } from './mutedWords.js';

export const ABOUT_COMMENTS = ['comment', 'comment_reply', 'mention'];
const keyOf = (post, author, at) => `${post}/${author}/${at}`;

/** Puts `said` on the notifications whose comment was found: { id, body, photo, mine }. */
export function joinComments(rows, comments) {
  const map = new Map((comments || []).map((c) => [keyOf(c.post_id, c.author_id, c.created_at), c]));
  return rows.map((n) => {
    const c = ABOUT_COMMENTS.includes(n.kind) && n.post_id && map.get(keyOf(n.post_id, n.actor?.id, n.created_at));
    return c ? { ...n, said: { id: c.id, body: c.body || '', photo: !!c.image_url, mine: c.comment_reactions?.[0]?.emoji || null } } : n;
  });
}

export async function withComments(supabase, me, rows) {
  const about = rows.filter((n) => ABOUT_COMMENTS.includes(n.kind) && n.post_id).slice(0, 40); // the newest; older ones show as before
  if (!about.length) return rows;
  const { data } = await supabase.from('comments').select('id, post_id, author_id, body, image_url, created_at, comment_reactions(emoji)')
    .in('created_at', [...new Set(about.map((n) => n.created_at))])
    .eq('comment_reactions.profile_id', me);
  return joinComments(rows, data);
}

/** The line with a comment's words; null when it has none to show (or a word you muted). */
export function saidLine(said, muted, photo = '📷 Photo') {
  if (mutedMatch(said.body, muted)) return null;
  return said.body.trim() || (said.photo ? photo : null);
}

// "Reply" on a notification: the post opens with this comment being answered. Kept for the next post that opens only.
let answer = null;
export const askAnswer = (post, comment) => { answer = { post, comment }; };
export function takeAnswer(post) {
  const found = answer?.post === post ? answer.comment : null;
  answer = null;
  return found;
}
