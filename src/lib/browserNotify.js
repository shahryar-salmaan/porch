// Notifications in the browser while Porch is open in a tab (even a hidden
// one): new messages and new alerts. You switch them on in Settings →
// Notifications; nothing is shown until you allow it.
import { useEffect } from 'react';
import { supabase } from '../supabase.js';
import { stillActive } from './sessionScope.js';
import { translate } from './i18n.jsx';

const KEY = 'porch-browser-notify';
export const browserNotifySupported = () => typeof window !== 'undefined' && 'Notification' in window;
export const browserNotifyOn = () =>
  browserNotifySupported() && Notification.permission === 'granted' && localStorage.getItem(KEY) !== 'off';

let reg = null;
async function registration() {
  if (reg || !('serviceWorker' in navigator)) return reg;
  try {
    reg = await navigator.serviceWorker.register('/sw.js');
  } catch {
    reg = null;
  }
  return reg;
}

export async function setBrowserNotify(on) {
  if (!browserNotifySupported()) return false;
  if (!on) {
    localStorage.setItem(KEY, 'off');
    return false;
  }
  const result = await Notification.requestPermission();
  localStorage.setItem(KEY, result === 'granted' ? 'on' : 'off');
  if (result === 'granted') await registration();
  return result === 'granted';
}

export function useBrowserNotifications(me, scope) {
  const myId = me?.id;
  useEffect(() => {
    if (!myId || !browserNotifySupported()) return undefined;
    let live = true;
    const alive = () => live && !scope.closed;
    const notifications = new Set();
    const clear = async (stale) => {
      try {
        const r = await registration();
        const list = await r?.getNotifications?.();
        for (const n of list || []) {
          if ((n.data?.profileId !== myId) === stale && (!stale || alive())) n.close();
        }
      } catch { /* notification permissions may have changed */ }
    };
    clear(true);
    const open = async (link) => {
      if (await stillActive(supabase, myId, alive)) window.location.hash = link;
    };
    const onMessage = (e) => {
      if (e.data?.type === 'open' && e.data.profileId === myId) open(e.data.link);
    };

    async function show(title, body, link, icon, tag) {
      const options = { body, icon: icon || '/icon-192.png', badge: '/badge-96.png',
        tag: myId + '-' + tag, data: { link, profileId: myId } };
      try {
        const r = await registration();
        if (!await stillActive(supabase, myId, alive) || !browserNotifyOn()) return;
        if (r?.showNotification) {
          await r.showNotification(title, options);
          if (!alive()) clear(false);
          return;
        }
        const n = new Notification(title, options);
        notifications.add(n);
        n.onclose = () => notifications.delete(n);
        n.onclick = () => { window.focus(); open(link); n.close(); };
      } catch { /* notifications are optional */ }
    }
    navigator.serviceWorker?.addEventListener('message', onMessage);

    const channel = supabase
      .channel(`browser-notify-${Math.random().toString(36).slice(2)}`)
      .on('postgres_changes', { event: 'INSERT', schema: 'public', table: 'messages' }, async ({ new: m }) => {
        if (!browserNotifyOn() || !m || m.sender_id === myId || m.deleted_at) return;
        const link = `#/c/${m.chat_id}`;
        if (!document.hidden && window.location.hash === link) return; // you're looking at it
        const [{ data: mine }, { data: sender }, { data: chat }] = await Promise.all([
          supabase.from('chat_members').select('*').match({ chat_id: m.chat_id, profile_id: myId }).maybeSingle(),
          supabase.from('profiles').select('display_name, avatar_url').eq('id', m.sender_id).maybeSingle(),
          supabase.from('chats').select('kind, name').eq('id', m.chat_id).maybeSingle(),
        ]);
        if (!mine) return; // a message for another of your profiles
        const mu = mine.muted_until;
        if (mu && (mu === 'infinity' || new Date(mu) > new Date())) return;
        const who = sender?.display_name || 'Porch';
        const text = m.body || (m.audio_url ? translate('voiceMessage') : m.image_url ? translate('photo') : '');
        const title = chat?.kind === 'group' ? chat.name : who;
        show(title, chat?.kind === 'group' && m.kind !== 'system' ? `${who}: ${text}` : text, link, sender?.avatar_url, `chat-${m.chat_id}`);
      })
      .on('postgres_changes', { event: 'INSERT', schema: 'public', table: 'notifications', filter: `user_id=eq.${myId}` }, async ({ new: n }) => {
        if (!browserNotifyOn() || !n || !document.hidden) return;
        const { data: actor } = n.actor_id
          ? await supabase.from('profiles').select('display_name, avatar_url').eq('id', n.actor_id).maybeSingle()
          : { data: null };
        const label = n.kind === 'mention' && !n.chat_id ? 'n_mention_post' : `n_${n.kind}`;
        const link = n.chat_id ? `#/c/${n.chat_id}` : n.post_id ? `#/p/${n.post_id}` : '#/alerts';
        show('Porch', `${actor?.display_name || ''} ${translate(label)}`.trim(), link, actor?.avatar_url, `n-${n.id}`);
      })
      .subscribe();
    return () => {
      live = false;
      for (const n of notifications) n.close();
      clear(false);
      navigator.serviceWorker?.removeEventListener('message', onMessage);
      supabase.removeChannel(channel);
    };
  }, [myId, scope]);
}
