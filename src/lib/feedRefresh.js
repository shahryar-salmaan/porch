// Only these subscribed tables can change the items, engagement or visibility
// of the home feed. Other screens still receive the general signal.
const FEED_TABLES = new Set(['posts', 'likes', 'reposts', 'comments', 'profiles', 'friendships', 'follows']);

export const changesFeed = (table) => FEED_TABLES.has(table);
