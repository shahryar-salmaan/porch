// The comment behind a notification ("Rafi commented on your post"), so its words stand there with a heart and Reply.
// Both are saved in one step, so they carry the very same time: never a guess. The same in the Android app (Repo.withComments, SaidIt.kt).
import { mutedMatch } from './mutedWords.js';

export const ABOUT_COMMENTS = ['comment', 'comment_reply', 'mention'];
const keyOf = (post, actor, at) => `${post}/${actor}/${at}`;

/**
 * Puts `said` on the notifications whose comment was found: { id, body, photo, mine }.
 * `hearts`: reactions on your own comments, saved in one step with their notification too; then `yours` is true.
 */
export function joinComments(rows, comments, hearts) {
  const map = new Map((comments || []).map((c) => [keyOf(c.post_id, c.author_id, c.created_at), c]));
  const yours = new Map((hearts || []).filter((h) => h.comments).map((h) => [keyOf(h.comments.post_id, h.profile_id, h.created_at), h.comments]));
  return rows.map((n) => {
    if (!n.post_id) return n;
    const key = keyOf(n.post_id, n.actor?.id, n.created_at);
    const own = n.kind === 'comment_reaction' && yours.get(key);
    if (own) return { ...n, said: { id: own.id, body: own.body || '', photo: !!own.image_url, mine: null, yours: true } };
    const c = ABOUT_COMMENTS.includes(n.kind) && map.get(key);
    return c ? { ...n, said: { id: c.id, body: c.body || '', photo: !!c.image_url, mine: c.comment_reactions?.[0]?.emoji || null } } : n;
  });
}

export async function withComments(supabase, me, rows) {
  const about = rows.filter((n) => ABOUT_COMMENTS.includes(n.kind) && n.post_id).slice(0, 40); // the newest; older ones show as before
  const hearts = rows.filter((n) => n.kind === 'comment_reaction' && n.post_id && n.actor).slice(0, 40);
  const times = (list) => [...new Set(list.map((n) => n.created_at))];
  const [a, b] = await Promise.all([
    about.length ? supabase.from('comments').select('id, post_id, author_id, body, image_url, created_at, comment_reactions(emoji)')
      .in('created_at', times(about)).eq('comment_reactions.profile_id', me) : null,
    hearts.length ? supabase.from('comment_reactions').select('profile_id, created_at, comments!inner(id, post_id, body, image_url)')
      .in('profile_id', [...new Set(hearts.map((n) => n.actor.id))]).in('created_at', times(hearts)).eq('comments.author_id', me) : null,
  ]);
  return joinComments(rows, a?.data, b?.data);
}

/** The line with a comment's words; null when it has none to show (or a word you muted). */
export function saidLine(said, muted, photo = '📷 Photo') {
  if (mutedMatch(said.body, muted)) return null;
  return said.body.trim() || (said.photo ? photo : null);
}

// A notification about a comment opens the post at that comment; "Reply" (write) also starts answering it.
// Kept for the next post that opens only.
let asked = null;
export const askComment = (post, comment, write = false) => { asked = { post, comment, write }; };
export function takeComment(post) {
  const found = asked?.post === post ? { comment: asked.comment, write: asked.write } : null;
  asked = null;
  return found;
}
