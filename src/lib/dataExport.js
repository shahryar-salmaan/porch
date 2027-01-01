// "Download your data": everything your profiles made, as one JSON file.
// The database sends at most 1000 rows per request, so each list is read page by page;
// without that, long lists (messages above all) were silently cut off.

export const EXPORT_PAGE = 1000;

/** Every row of a query, page by page. makeQuery() must return a fresh query ordered by a unique column. */
export async function fetchAllRows(makeQuery, page = EXPORT_PAGE, max = 200000) {
  const rows = [];
  for (let from = 0; from < max; from += page) {
    const { data, error } = await makeQuery().range(from, from + page - 1);
    if (error) throw error;
    rows.push(...(data || []));
    if (!data || data.length < page) break;
  }
  return rows;
}

/** The lists in the file: [name, table, owner column, order column, columns]. */
export const EXPORT_LISTS = [
  ['posts', 'posts', 'author_id', 'id', '*'],
  ['comments', 'comments', 'author_id', 'id', '*'],
  ['reactions_on_posts', 'likes', 'user_id', 'post_id', '*'],
  ['reactions_on_comments', 'comment_reactions', 'profile_id', 'comment_id', '*'],
  ['reactions_on_messages', 'message_reactions', 'profile_id', 'message_id', '*'],
  ['reposts', 'reposts', 'profile_id', 'post_id', '*'],
  ['saved_posts', 'post_bookmarks', 'profile_id', 'id', '*'],
  ['messages_sent', 'messages', 'sender_id', 'id', 'id, chat_id, sender_id, body, image_url, audio_url, reply_to, created_at, edited_at, deleted_at'],
  ['following', 'follows', 'follower', 'id', '*'],
  ['followers', 'follows', 'followee', 'id', '*'],
  ['stories', 'stories', 'profile_id', 'id', '*'],
  ['notes', 'notes', 'profile_id', 'id', '*'],
  ['about', 'profile_details', 'profile_id', 'profile_id', '*'],
  ['tagged_in', 'post_tags', 'profile_id', 'post_id', '*'],
  ['poll_votes', 'poll_votes', 'profile_id', 'post_id', '*'],
  ['close_friends', 'close_friends', 'owner_id', 'friend_id', '*'],
  ['muted_words', 'muted_words', 'owner_id', 'word', '*'],
  ['my_stickers', 'my_stickers', 'profile_id', 'id', '*'],
  ['test_results', 'test_results', 'profile_id', 'id', '*'],
  ['favourite_stickers', 'favourite_stickers', 'profile_id', 'sticker', '*'],
  ['coins', 'coin_ledger', 'profile_id', 'id', '*'],
  ['from_the_coin_shop', 'shop_owned', 'profile_id', 'item_id', '*'],
  ['problem_reports', 'problem_reports', 'profile_id', 'id', 'id, profile_id, kind, body, device, status, answer, created_at'],
  ['reactions_on_stories', 'story_reactions', 'profile_id', 'story_id', '*'],
];

// Lists from newer database updates: if the table isn't there yet, the file says so instead of failing.
const MISSING = new Set(['42P01', 'PGRST205', '42501']);

export async function buildExport(supabase, ids) {
  const out = {};
  for (const [name, table, owner, order, cols] of EXPORT_LISTS) {
    try {
      out[name] = await fetchAllRows(() => supabase.from(table).select(cols).in(owner, ids)
        .order(order, { ascending: true }).order(owner, { ascending: true }));
    } catch (e) {
      if (!MISSING.has(e?.code)) throw e;
      out[name] = 'not available yet';
    }
  }
  try { out.about_your_account = await fetchAllRows(() => supabase.from('person_facts').select('*').order('owner_id', { ascending: true })); } catch (e) { if (!MISSING.has(e?.code)) throw e; }
  out.friendships = await fetchAllRows(() => supabase.from('friendships').select('*').order('id', { ascending: true }));
  return out;
}
