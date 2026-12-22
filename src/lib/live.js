import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { changesFeed } from './feedRefresh.js';
import { watchPresenceVisibility } from './presenceSchedule.js';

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

// Live status dots use the database's normal presence and visibility rules.
const STALE_MS = 70000;

export function usePresence(me) {
  const [rows, setRows] = useState({});
  const [now, setNow] = useState(Date.now());
  const id = me?.id;
  const status = me?.status;
  const activity = me?.activity;
  const stateRef = useRef({ status, activity });
  const lastSettings = useRef(null);
  const scheduleRef = useRef(null);
  stateRef.current = { status, activity };

  useEffect(() => {
    if (!id) return undefined;
    let alive = true;
    let reading = false;
    const publish = async (hidden) => {
      const s = stateRef.current;
      const state = ['dnd', 'playing', 'invisible', 'away'].includes(s.status) ? s.status : hidden ? 'away' : 'online';
      await supabase.from('presence').upsert({ user_id: id, state, activity: s.activity || '', source: 'manual' });
    };
    const loadAll = async () => {
      if (reading) return;
      reading = true;
      try {
        const { data, error } = await supabase.from('presence').select('user_id, state, activity, updated_at');
        if (!alive || error) return;
        setRows(Object.fromEntries((data || []).map(r => [r.user_id, r])));
        setNow(Date.now());
      } catch { /* Keep the last successful result through a connection hiccup. */ }
      finally { reading = false; }
    };

    const channel = supabase
      .channel(`porch-presence-${Math.random().toString(36).slice(2)}`)
      .on('postgres_changes', { event: '*', schema: 'public', table: 'presence' }, (payload) => {
        if (!alive) return;
        if (payload.eventType === 'DELETE') {
          const gone = payload.old?.user_id;
          if (gone) setRows((m) => { const c = { ...m }; delete c[gone]; return c; });
        } else if (payload.new?.user_id) {
          setRows((m) => ({ ...m, [payload.new.user_id]: payload.new }));
        }
      })
      .subscribe();

    lastSettings.current = stateRef.current;
    const schedule = watchPresenceVisibility({ doc: document, publish, read: loadAll });
    scheduleRef.current = schedule;
    const tick = setInterval(() => { if (!document.hidden) setNow(Date.now()); }, 15000);

    return () => {
      alive = false;
      schedule.stop();
      scheduleRef.current = null;
      clearInterval(tick);
      supabase.removeChannel(channel);
    };
  }, [id]);

  useEffect(() => {
    if (lastSettings.current?.status === status && lastSettings.current?.activity === activity) return;
    lastSettings.current = { status, activity };
    scheduleRef.current?.refresh();
  }, [id, status, activity]);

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
