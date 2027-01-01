// Counting for the story circles (storyTray.js). The same rules as StoryTray.kt.
const FRESH_MS = 3 * 60000;

/** From rows of stories and the ids you have seen: grouped by person, yours first, then the unseen ones. */
export function groupStories(stories, seenIds, meId) {
  const seen = new Set(seenIds);
  const byProfile = new Map();
  for (const s of stories || []) {
    if (!s.author) continue;
    if (!byProfile.has(s.profile_id)) byProfile.set(s.profile_id, { profile: s.author, stories: [] });
    byProfile.get(s.profile_id).stories.push({ ...s, seen: seen.has(s.id) || s.profile_id === meId });
  }
  const mine = byProfile.get(meId);
  const others = [...byProfile.values()]
    .filter((g) => g.profile.id !== meId)
    .map((g) => ({ ...g, unseen: g.stories.some((s) => !s.seen), latest: g.stories[g.stories.length - 1].created_at }))
    .sort((a, b) => Number(b.unseen) - Number(a.unseen) || b.latest.localeCompare(a.latest));
  return mine ? [{ ...mine, unseen: false }, ...others] : others;
}

/** The colour of the circle: '' when it was seen, else 'unseen', and 'close' for one for close friends. */
export const ringOf = (g) => (!g?.unseen ? 'seen' : g.stories.some((s) => !s.seen && s.audience === 'close_friends') ? 'unseen close' : 'unseen');

/** Someone's stories. Never your own: a chat with yourself has no circle. */
export const storiesOf = (state, meId, otherId) =>
  (!otherId || otherId === meId || state.me !== meId ? null : state.groups?.find((g) => g.profile.id === otherId) || null);

export const isStale = (state, meId, now) => state.me !== meId || now - state.at > FRESH_MS || now < state.at;
