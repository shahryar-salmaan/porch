// Extra details the feed shows beside a post: the group it was posted in,
// and whether to offer "Follow" next to the author's name (For you only).
// The database still decides everything: these are just reads it allows.
import { supabase } from '../supabase.js';

const groups = new Map(); // id -> { id, name, slug }

export async function groupNames(ids) {
  const want = [...new Set(ids.filter((id) => id && !groups.has(id)))];
  if (want.length) {
    const { data } = await supabase.from('communities').select('id, name, slug').in('id', want);
    (data || []).forEach((g) => groups.set(g.id, g));
  }
  return Object.fromEntries(ids.filter((id) => groups.has(id)).map((id) => [id, groups.get(id)]));
}

// People (not pages you already follow, not friends, not bots, not you)
// who let anyone follow them and whom you don't follow yet.
export async function followSuggestions(meId, authors) {
  const ids = [...new Set(authors.filter((a) => a && a.id !== meId && !a.is_bot).map((a) => a.id))];
  if (!ids.length) return new Set();
  const [follows, friends, open] = await Promise.all([
    supabase.from('follows').select('followee').eq('follower', meId).in('followee', ids),
    supabase.from('friendships').select('requester, addressee').eq('status', 'accepted')
      .or(`requester.eq.${meId},addressee.eq.${meId}`),
    supabase.from('profiles').select('id').in('id', ids).eq('follow_privacy', 'everyone'),
  ]);
  if (follows.error || open.error) return new Set();
  const skip = new Set((follows.data || []).map((f) => f.followee));
  (friends.data || []).forEach((f) => skip.add(f.requester === meId ? f.addressee : f.requester));
  return new Set((open.data || []).map((p) => p.id).filter((id) => !skip.has(id)));
}

// Whom of these you can follow, and who of them follows you already: asked together, so the buttons are there sooner.
export async function followOffers(meId, authors) {
  const ids = [...new Set(authors.filter((a) => a && a.id !== meId && !a.is_bot).map((a) => a.id))];
  const [can, back] = await Promise.all([followSuggestions(meId, authors), followersAmong(meId, ids).catch(() => new Set())]);
  return { can, back: new Set([...back].filter((id) => can.has(id))) };
}

// Which of these people follow you (a request still waiting doesn't count): their button says "Follow back".
export async function followersAmong(meId, ids) {
  if (!ids.length) return new Set();
  const { data } = await supabase.from('follows').select('follower').eq('followee', meId).eq('status', 'accepted').in('follower', ids);
  return new Set((data || []).map((f) => f.follower));
}

// Why someone is suggested: "Friends with Rina", "Follows you" and the like.
export function suggestionReason(p, t) {
  if (p.reason === 'follows_you') return t('sg_followsYou');
  if (p.reason === 'mutual') return p.mutual_count > 1 ? t('sg_mutualMany', { name: p.reason_name, n: p.mutual_count - 1 }) : t('sg_mutualOne', { name: p.reason_name });
  if (p.reason === 'followed_by') return t('sg_followedBy', { name: p.reason_name });
  if (p.reason === 'new') return t('sg_new');
  if (p.reason === 'posts') return t('sg_posts');
  return null;
}
