import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { changesFeed } from './feedRefresh.js';

export const AppContext = createContext(null);
export const useApp = () => useContext(AppContext);

// Goes up by one whenever something changes in the database
// (new post, like, comment, profile edit, friend request, notification).
// Screens re-load their data when it changes, so everything stays live.
export function useLiveVersion(enabled) {
  const [version, setVersion] = useState(0);
  const [chatVersion, setChatVersion] = useState(0);
  const [feedVersion, setFeedVersion] = useState(0);
  useEffect(() => {
    if (!enabled) return undefined;
    let timer;
    let chatTimer;
    let feedTimer;
    const bump = () => {
      clearTimeout(timer);
      timer = setTimeout(() => setVersion((v) => v + 1), 400);
    };
    const bumpFeed = () => {
      clearTimeout(feedTimer);
      feedTimer = setTimeout(() => setFeedVersion((v) => v + 1), 400);
    };
    // Chat changes only refresh chat screens, so a busy group doesn't reload the feed.
    const bumpChat = () => {
      clearTimeout(chatTimer);
      chatTimer = setTimeout(() => setChatVersion((v) => v + 1), 250);
    };
    // A unique name per mount avoids clashing with a channel that is still closing.
    const channel = supabase.channel(`porch-db-${Math.random().toString(36).slice(2)}`);
    for (const table of ['posts', 'likes', 'reposts', 'comments', 'profiles', 'friendships', 'notifications', 'notes', 'follows', 'stories']) {
      channel.on('postgres_changes', { event: '*', schema: 'public', table }, () => {
        bump();
        if (changesFeed(table)) bumpFeed();
      });
    }
    for (const table of ['messages', 'chats', 'chat_members']) {
      channel.on('postgres_changes', { event: '*', schema: 'public', table }, bumpChat);
    }
    channel.subscribe();
    return () => {
      clearTimeout(timer);
      clearTimeout(chatTimer);
      clearTimeout(feedTimer);
      supabase.removeChannel(channel);
    };
  }, [enabled]);
  return { version, chatVersion, feedVersion };
}

// Live status dots, stored in the database so each person's privacy
// setting is enforced there. While the app is open it saves your state
// every 25 seconds; anyone not seen for over a minute shows as Offline.
const HEARTBEAT_MS = 25000;
const STALE_MS = 70000;

export function usePresence(me) {
  const [rows, setRows] = useState({});
  const [now, setNow] = useState(Date.now());
  const stateRef = useRef({ status: 'auto', activity: '' });
  const id = me?.id;
  const status = me?.status;
  const activity = me?.activity;
  stateRef.current = { status, activity };

  const save = async () => {
    if (!id) return;
    const s = stateRef.current;
    const state = ['dnd', 'playing', 'invisible', 'away'].includes(s.status) ? s.status : document.hidden ? 'away' : 'online';
    await supabase.from('presence').upsert({ user_id: id, state, activity: s.activity || '', source: 'manual' });
  };

  // Keep saving your own state while the app is open.
  useEffect(() => {
    if (!id) return undefined;
    save();
    const timer = setInterval(save, HEARTBEAT_MS);
    const onVisibility = () => save();
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisibility);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

  // Status or activity changed in Settings: save right away.
  useEffect(() => {
    save();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [status, activity]);

  // Load everyone you're allowed to see, then follow changes live.
  useEffect(() => {
    if (!id) return undefined;
    let alive = true;
    const loadAll = async () => {
      const { data } = await supabase.from('presence').select('user_id, state, activity, updated_at');
      if (!alive) return;
      const map = {};
      for (const r of data || []) map[r.user_id] = r;
      setRows(map);
    };
    loadAll();
    const reload = setInterval(loadAll, 60000); // catches anything missed
    const tick = setInterval(() => setNow(Date.now()), 15000);

    const channel = supabase
      .channel(`porch-presence-${Math.random().toString(36).slice(2)}`)
      .on('postgres_changes', { event: '*', schema: 'public', table: 'presence' }, (payload) => {
        if (payload.eventType === 'DELETE') {
          const gone = payload.old?.user_id;
          if (gone) setRows((m) => { const c = { ...m }; delete c[gone]; return c; });
        } else if (payload.new?.user_id) {
          setRows((m) => ({ ...m, [payload.new.user_id]: payload.new }));
        }
      })
      .subscribe();

    return () => {
      alive = false;
      clearInterval(reload);
      clearInterval(tick);
      supabase.removeChannel(channel);
    };
  }, [id]);

  // { [userId]: { state, activity } } for people you can see; stale = offline.
  return useMemo(() => {
    const visible = {};
    for (const [uid, r] of Object.entries(rows)) {
      const fresh = now - new Date(r.updated_at).getTime() < STALE_MS;
      visible[uid] = fresh ? { state: r.state, activity: r.activity } : { state: 'offline', activity: '' };
    }
    return visible;
  }, [rows, now]);
}
