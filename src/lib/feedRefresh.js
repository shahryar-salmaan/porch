// Helpers for live updates (src/lib/live.js).
//
// Each open app listens only to changes about its own profile: notifications,
// friendships and the chats it is in. Supabase allows at most 100 values in
// one live-update filter, so only the newest 100 chats are followed live.
export const LIVE_CHAT_LIMIT = 100;

// "chat_id=in.(a,b,c)" for a Supabase live-update filter, or null when there are none.
export function inFilter(column, ids) {
  const clean = [...new Set((ids || []).filter((id) => typeof id === 'string' && /^[0-9a-f-]{36}$/i.test(id)))]
    .slice(0, LIVE_CHAT_LIMIT);
  return clean.length ? `${column}=in.(${clean.join(',')})` : null;
}

// Friendship changes can change which posts you may see, so they refresh the feed.
const FEED_TABLES = new Set(['friendships']);
export const changesFeed = (table) => FEED_TABLES.has(table);

// The home feed checks for new posts with one small request a minute
// instead of being told about every post, like and comment on Porch.
export const NEW_POST_CHECK_MS = 60000;

// True when the newest visible post is newer than the one seen at the last check.
// The first check only records where we are.
export const hasNewerPost = (lastSeen, newest) =>
  Number.isFinite(lastSeen) && Number.isFinite(newest) && newest > lastSeen;
