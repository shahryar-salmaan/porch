import { useEffect, useSyncExternalStore } from 'react';
import { supabase } from '../supabase.js';
import { groupStories, isStale, storiesOf } from './storyGroups.js';

// The stories in your row on Home, shared with the chats (Android: StoryTray.kt): the circle round someone's picture
// there comes from what was loaded anyway. Asked again only when it is a few minutes old, or after you watched one.
let kept = { me: null, at: 0, groups: null };
let turn = Promise.resolve();
const listeners = new Set();
const listen = (l) => { listeners.add(l); return () => listeners.delete(l); };

export function loadStories(meId, evenIfFresh = false) {
  const go = async () => {
    if (!evenIfFresh && !isStale(kept, meId, Date.now())) return;
    const cols = 'id, profile_id, image_url, text_body, bg, audience, created_at, author:profiles!stories_profile_id_fkey(id, username, display_name, avatar_url)';
    // Only you and people you follow (update 025); older databases: every story you may see.
    const tray = async () => {
      const r = await supabase.rpc('story_tray').select(cols);
      if (!r.error) return r;
      return supabase.from('stories').select(cols).gt('expires_at', new Date().toISOString())
        .order('created_at', { ascending: true }).limit(300);
    };
    const [{ data: stories, error }, { data: views }] = await Promise.all([
      tray(),
      supabase.from('story_views').select('story_id').eq('viewer', meId),
    ]);
    if (error) return;
    kept = { me: meId, at: Date.now(), groups: groupStories(stories, (views || []).map((v) => v.story_id), meId) };
    listeners.forEach((l) => l());
  };
  // one at a time: the second one asking finds what the first got
  turn = turn.then(go, go).catch(() => {});
  return turn;
}

export function useStories(meId) {
  const state = useSyncExternalStore(listen, () => kept);
  return state.me === meId ? state.groups : null;
}

/** The stories of the person in a chat, or null. */
export function useStoryOf(meId, otherId) {
  const state = useSyncExternalStore(listen, () => kept);
  useEffect(() => { if (otherId) loadStories(meId); }, [meId, otherId]);
  return storiesOf(state, meId, otherId);
}
