// Loads posts through the database's feed function (ranked "For you",
// privacy, hidden-from-profile and tags are all decided there) and turns
// each row into the shape PostCard uses.
import { supabase } from '../supabase.js';

export const REACTIONS = [
  ['love', '❤️'], ['haha', '😆'], ['wow', '😮'], ['sad', '😢'], ['angry', '😡'],
];
// The emoji for a saved reaction: one of the five names above, or (since update 016) the emoji itself.
export const reactionEmoji = (k) => (REACTIONS.find(([key]) => key === k) || (k && k !== 'like' ? [k, k] : REACTIONS[0]))[1];
// Its name for screen readers and tooltips: "Love", "Haha"… or the emoji for any other.
export const reactionLabel = (t, k) => (REACTIONS.some(([key]) => key === k) ? t(`r_${k}`) : reactionEmoji(k));
export const AUDIENCES = ['public', 'friends', 'fof', 'only_me', 'custom'];
// For You reach levels staff can pick: 0 hides, 0.1 shows last (under everything), 1 is normal.
export const REACH_LEVELS = [0, 0.1, 0.5, 1, 2, 3];
export const audienceIcon = (a) => ({ public: 'globe', friends: 'friends', fof: 'people', only_me: 'lock', custom: 'person' }[a] || 'globe');

export function normalize(r) {
  return {
    id: r.id,
    body: r.body || '',
    audience: r.audience,
    image_url: r.image_url,
    additional_image_urls: r.additional_image_urls || [],
    poll: r.poll || null,
    video: r.video || null,
    giftCoins: Number(r.gift_coins || 0),
    created_at: r.created_at,
    community_id: r.community_id,
    author_id: r.author_id,
    author: {
      id: r.author_id, username: r.author_username, display_name: r.author_name, avatar_url: r.author_avatar,
      verified: r.author_verified, is_bot: r.author_is_bot, is_page: r.author_is_page,
    },
    likeCount: Number(r.like_count || 0),
    commentCount: Number(r.comment_count || 0),
    repostCount: Number(r.repost_count || 0),
    likedByMe: Boolean(r.liked_by_me),
    myReaction: (r.my_reaction === 'like' ? 'love' : r.my_reaction) || (r.liked_by_me ? 'love' : null),
    repostedByMe: Boolean(r.reposted_by_me),
    topReactions: [...new Set((r.top_reactions || (Number(r.like_count) > 0 ? ['love'] : [])).map((k) => (k === 'like' ? 'love' : k)))],
    hidden: Boolean(r.hidden_from_profile),
    feeling: r.feeling || null,
    location: r.location || null,
    quoteOf: r.quote_of || null,
    editedAt: r.edited_at || null,
    tagged: r.tagged || [],
    boost: r.boost ?? 1,
    bookmarkId: r.bookmark_id || null, // saved by you
    collection: r.collection || null,
    again: Boolean(r.again), // For You (update 110): you saw it on an earlier visit
    back: Boolean(r.back), // you saw it, and people wrote new comments since
    rankedAt: r.ranked_at || null,
    peek: r.peek || null, // one comment to read under the post (update 183)
    likedBy: r.liked_by || null, // or else somebody you follow who liked it
    fewFollowed: Boolean(r.few_followed), // you follow few people: For You offers some a little way down
    ask: Boolean(r.ask), // it makes sense to ask "Interested?" about it (update 112)
  };
}

// tab: 'for_you' | 'following' | 'friends'. Uses an offset for the ranked feed
// and "older than" for the others.
export async function loadPosts({ tab = 'for_you', authorId = null, communityId = null, postId = null, offset = 0, before = null, limit = 20 }) {
  const args = { p_tab: tab, p_limit: limit, p_author: authorId, p_community: communityId, p_post: postId, p_before: before };
  const page = { ...args, p_offset: offset };
  let { data, error } = await supabase.rpc('feed_posts_with_photos', page);
  if (error?.code === 'PGRST202') {
    ({ data, error } = await supabase.rpc('feed_posts', page));
    // Before database update 006 the function has no offset.
    if (error?.code === 'PGRST202') ({ data, error } = await supabase.rpc('feed_posts', args));
  }
  if (error) throw error;
  return (data || []).map(normalize);
}

// What a profile reposted, newest first, in one request (database update 099). They have their own tab.
export async function loadReposts(profileId, limit = 50) {
  const { data, error } = await supabase.rpc('profile_reposts', { p_profile: profileId, p_limit: limit });
  if (error) throw error;
  return (data || []).map((r) => ({ post: normalize(r), at: r.reposted_at, repostedBy: r.reposter }));
}

// Posts with a hashtag, newest first (database update 055).
export async function loadTagPosts(tag, beforeId = null, limit = 20) {
  const { data, error } = await supabase.rpc('tag_posts', { p_tag: tag, p_before: beforeId, p_limit: limit });
  if (error) throw error;
  return (data || []).map(normalize);
}

// Your saved posts, newest save first (042; collections since 090). beforeId is a bookmark id.
export async function loadSavedPosts(collection = null, beforeId = null, limit = 20) {
  const args = { p_before: beforeId, p_limit: limit };
  if (collection) args.p_collection = collection;
  const { data, error } = await supabase.rpc('saved_posts', args);
  if (error) throw error;
  return (data || []).filter(Boolean).map(normalize);
}

export async function loadPost(id) {
  const list = await loadPosts({ postId: id, limit: 1 });
  return list[0] || null;
}

// "Quote" on any post opens the composer on the feed with that post attached.
export function startQuote(id) {
  sessionStorage.setItem('porch-quote', String(id));
  window.dispatchEvent(new Event('porch-quote'));
  if (window.location.hash !== '#/' && window.location.hash !== '') window.location.hash = '#/';
  window.scrollTo({ top: 0, behavior: 'smooth' });
}
