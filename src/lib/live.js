import { notificationRefresh, receiptOnly } from './liveRefresh.js';
import { createContext, useContext, useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { changesFeed, hasNewerPost, inFilter, LIVE_CHAT_LIMIT, NEW_POST_CHECK_MS } from './feedRefresh.js';
import { viewAs } from './viewAs.js';
import { watchPresenceVisibility } from './presenceSchedule.js';

export const AppContext = createContext(null);
export const useApp = () => useContext(AppContext);

// Something about you changed (a notification, a friendship, a chat).
// Screens re-load their data when these numbers go up, so everything stays live.
//
// Each open app listens only to its own profile's notifications, friendships
// and chats. (It used to hear about every post, like and comment on Porch,
// which made the database check every change once per open app and reload
// everyone's screens: with many people online that took the server down.)
// New posts are found with one small request a minute instead.
const messageListeners = new Set();
const notificationListeners = new Set();
export function onLiveNotification(listener) {
  notificationListeners.add(listener);
  return () => notificationListeners.delete(listener);
}

// Keep a post and its comments live without reloading unrelated screens.
export function usePostApp(postId) {
  const app = useApp();
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    if (!postId) return;
    let timer;
    const stop = onLiveNotification((row) => {
      if (row.user_id !== app.me.id || String(row.post_id) !== String(postId)) return;
      if (notificationRefresh('INSERT', row).screens || timer) return;
      timer = setTimeout(() => { timer = null; setRevision((v) => v + 1); }, 400);
    });
    return () => { stop(); clearTimeout(timer); };
  }, [postId, app.me.id]);
  return { ...app, version: app.version + revision };
}

// Called with each new or edited message in your chats (used for browser notifications).
export function onLiveMessage(listener) {
  messageListeners.add(listener);
  return () => messageListeners.delete(listener);
}

// Called when someone in one of your chats read or got messages, joined, left or changed their settings.
const memberListeners = new Set();
export function onLiveMember(listener) {
  memberListeners.add(listener);
  return () => memberListeners.delete(listener);
}

// Called when somebody calls you, or that call is answered or ends (update 140).
const callListeners = new Set();
export function onLiveCall(listener) {
  callListeners.add(listener);
  return () => callListeners.delete(listener);
}

export function useLiveVersion(profileId) {
  const [notificationVersion, setNotificationVersion] = useState(0);
  const [unreadVersion, setUnreadVersion] = useState(0);
  const [deliveryVersion, setDeliveryVersion] = useState(0);
  const [version, setVersion] = useState(0);
  const [chatVersion, setChatVersion] = useState(0);
  const [feedVersion, setFeedVersion] = useState(0);
  useEffect(() => {
    if (!profileId) return undefined;
    let alive = true;
    let alertTimer;
    let listPending = false;
    const alerts = (list) => {
      listPending ||= list;
      if (alertTimer) return;
      alertTimer = setTimeout(() => {
        alertTimer = null;
        setUnreadVersion((v) => v + 1);
        if (listPending) setNotificationVersion((v) => v + 1);
        listPending = false;
      }, 400);
    };
    let timer;
    let chatTimer;
    let seenTimer = null;
    let feedTimer;
    let rebuildTimer;
    let channel = null;
    let chatKey = null;
    let newestPost = NaN;
    let checkingPosts = false;
    const bump = () => {
      clearTimeout(timer);
      timer = setTimeout(() => setVersion((v) => v + 1), 400);
    };
    const bumpFeed = () => {
      clearTimeout(feedTimer);
      feedTimer = setTimeout(() => setFeedVersion((v) => v + 1), 400);
    };
    let deliveryPending = false;
    const bumpChat = (delivery = false) => {
      deliveryPending ||= delivery;
      if (chatTimer) return;
      chatTimer = setTimeout(() => {
        chatTimer = null;
        setChatVersion((v) => v + 1);
        if (deliveryPending) setDeliveryVersion((v) => v + 1);
        deliveryPending = false;
      }, 250);
    };

    // (Re)connect, following the chats this profile is in right now.
    let connecting = false;
    let again = false;
    const connect = async () => {
      if (connecting) { again = true; return; }
      connecting = true;
      try { await follow(); } finally {
        connecting = false;
        if (again && alive) { again = false; connect(); }
      }
    };
    const follow = async () => {
      const { data, error } = await supabase.from('chat_members').select('chat_id')
        .eq('profile_id', profileId).order('id', { ascending: false }).limit(LIVE_CHAT_LIMIT);
      if (!alive || (error && channel)) return;
      const chats = inFilter('chat_id', (data || []).map((r) => r.chat_id));
      const key = chats || '';
      if (channel && key === chatKey) return;
      chatKey = key;
      if (channel) supabase.removeChannel(channel);
      // A unique name per connection avoids clashing with a channel that is still closing.
      const next = supabase.channel(`porch-live-${Math.random().toString(36).slice(2)}`);
      const on = (table, filter, handler) =>
        next.on('postgres_changes', { event: '*', schema: 'public', table, filter }, handler);
      on('notifications', `user_id=eq.${profileId}`, ({ eventType, new: row }) => {
        if (!alive || channel !== next) return;
        const refresh = notificationRefresh(eventType, row);
        if (refresh.screens) bump();
        if (refresh.unread) alerts(refresh.list);
        if (eventType === 'INSERT' && row?.user_id === profileId) {
          for (const listener of notificationListeners) listener(row);
        }
      });
      for (const column of ['requester', 'addressee']) {
        on('friendships', `${column}=eq.${profileId}`, () => { bump(); if (changesFeed('friendships')) bumpFeed(); });
      }
      if (!viewAs) on('calls', `callee=eq.${profileId}`, (payload) => callListeners.forEach((l) => l(payload)));
      const previous = new Map();
      function deliveryOnly(payload) {
        if (payload.eventType !== 'UPDATE') { previous.clear(); return false; }
        const row = payload.new;
        if (!row?.chat_id || !row.profile_id) return false;
        const key = row.chat_id + ':' + row.profile_id;
        const before = previous.get(key);
        previous.set(key, row);
        return receiptOnly(before, row);
      }
      // Joining or leaving a chat changes which chats to follow.
      on('chat_members', `profile_id=eq.${profileId}`, (payload) => {
        if (!deliveryOnly(payload)) bumpChat(payload.eventType !== 'UPDATE');
        if (payload.eventType === 'UPDATE') return; // only read markers and settings
        clearTimeout(rebuildTimer);
        rebuildTimer = setTimeout(connect, 1000);
      });
      if (chats) {
        on('messages', chats, (payload) => {
          bumpChat(payload.eventType === 'INSERT');
          for (const listener of messageListeners) {
            try { listener(payload); } catch { /* one listener's problem stays its own */ }
          }
        });
        on('chat_members', chats, (payload) => {
          // Others reading your messages: the open chat takes it from here. The list only shows a small
          // "seen" mark, so it may come a moment later, together with what else happens.
          if (payload.eventType !== 'UPDATE') bumpChat();
          else if (payload.new?.profile_id !== profileId && !deliveryOnly(payload) && !seenTimer) {
            seenTimer = setTimeout(() => { seenTimer = null; bumpChat(); }, 3000);
          }
          for (const listener of memberListeners) {
            try { listener(payload); } catch { /* one listener's problem stays its own */ }
          }
        });
        // (reactions: the open chat listens for its own, and the list doesn't show them)
        on('chats', inFilter('id', (data || []).map((r) => r.chat_id)), () => bumpChat());
      }
      channel = next;
      let joined = false;
      next.subscribe((status) => {
        if (!alive || channel !== next || status !== 'SUBSCRIBED') return;
        if (joined) { bumpChat(true); alerts(true); bump(); }
        joined = true;
      });
    };

    // New posts: one small request a minute while Porch is on screen.
    const checkPosts = async () => {
      if (checkingPosts || document.hidden) return;
      checkingPosts = true;
      try {
        const { data } = await supabase.from('posts').select('id').order('id', { ascending: false }).limit(1).maybeSingle();
        const newest = Number(data?.id);
        if (!alive || !Number.isFinite(newest)) return;
        if (hasNewerPost(newestPost, newest)) bumpFeed();
        newestPost = newest;
      } catch { /* try again next time */ }
      finally { checkingPosts = false; }
    };
    const onVisible = () => {
      if (document.hidden) return;
      checkPosts();
      connect(); // catch up on chats joined while away
    };

    connect();
    checkPosts();
    const postTimer = setInterval(checkPosts, NEW_POST_CHECK_MS);
    // Live updates follow your own sign-in, so the owner's read-only view asks again now and then instead.
    const viewTimer = viewAs && setInterval(() => { if (!document.hidden) { bump(); bumpChat(); alerts(true); } }, 20000);
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      alive = false;
      clearTimeout(timer);
      clearTimeout(alertTimer);
      clearTimeout(chatTimer);
      clearTimeout(seenTimer);
      clearTimeout(feedTimer);
      clearTimeout(rebuildTimer);
      clearInterval(postTimer);
      if (viewTimer) clearInterval(viewTimer);
      document.removeEventListener('visibilitychange', onVisible);
      if (channel) supabase.removeChannel(channel);
    };
  }, [profileId]);
  return { version, chatVersion, feedVersion, notificationVersion, unreadVersion, deliveryVersion };
}

// Live status dots use the database's normal presence and visibility rules.
// Read twice a minute (not live: live presence sent every heartbeat of every
// person to every open app). Only rows from the last few minutes are read, so a
// clock that is a little off on this device can't hide people.
const STALE_MS = 70000;
const RECENT_MS = 5 * 60000;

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
    // "I'm here" and who else is, in one request (database update 125).
    const here = async () => {
      if (viewAs) return loadAll(); // looking only
      const s = stateRef.current;
      const state = ['dnd', 'playing', 'invisible', 'away'].includes(s.status) ? s.status : 'online';
      const { data, error } = await supabase.rpc('im_here', { p_profile: id, p_state: state, p_activity: (s.activity || '').slice(0, 60) });
      if (error?.code === 'PGRST202') { await publish(false); return loadAll(); }
      if (!alive || error) return undefined;
      const at = Date.now();
      setRows(Object.fromEntries((data || []).map((r) => [r.user_id, { ...r, updated_at: new Date(at - r.ago * 1000).toISOString() }])));
      setNow(at);
      return undefined;
    };
    const loadAll = async () => {
      if (reading) return;
      reading = true;
      try {
        // Only people seen in the last few minutes: the rest are offline anyway.
        const since = new Date(Date.now() - RECENT_MS).toISOString();
        const { data, error } = await supabase.from('presence').select('user_id, state, activity, updated_at').gte('updated_at', since);
        if (!alive || error) return;
        setRows(Object.fromEntries((data || []).map(r => [r.user_id, r])));
        setNow(Date.now());
      } catch { /* Keep the last successful result through a connection hiccup. */ }
      finally { reading = false; }
    };

    lastSettings.current = stateRef.current;
    const schedule = watchPresenceVisibility({ doc: document, publish: (hidden) => (hidden ? publish(true) : here()) });
    scheduleRef.current = schedule;
    const tick = setInterval(() => { if (!document.hidden) setNow(Date.now()); }, 15000);

    return () => {
      alive = false;
      schedule.stop();
      scheduleRef.current = null;
      clearInterval(tick);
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
