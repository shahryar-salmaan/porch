// Notifications in the browser while Porch is open in a tab (even a hidden
// one): new messages and new alerts. You switch them on in Settings →
// Notifications; nothing is shown until you allow it.
import { useEffect, useRef } from 'react';
import { supabase } from '../supabase.js';
import { translate } from './i18n.jsx';
import { onLiveMessage } from './live.js';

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

export async function show(title, body, link, icon, tag) {
  const options = { body, icon: icon || '/icon-192.png', badge: '/badge-96.png', tag, data: { link } };
  const r = await registration();
  if (r?.showNotification) return r.showNotification(title, options);
  const n = new Notification(title, options); // older desktop browsers
  n.onclick = () => { window.focus(); window.location.hash = link; n.close(); };
}

export function useBrowserNotifications(me) {
  const myId = me?.id;
  const quiet = useRef(false); quiet.current = me?.status === 'dnd'; // "Do not disturb"
  useEffect(() => {
    if (!myId || !browserNotifySupported()) return undefined;
    registration();
    const onMessage = (e) => e.data?.type === 'open' && (window.location.hash = e.data.link);
    navigator.serviceWorker?.addEventListener('message', onMessage);

    // New messages come from the app's one live connection (src/lib/live.js),
    // which follows only your own chats.
    const stopMessages = onLiveMessage(async ({ eventType, new: m }) => {
      if (eventType !== 'INSERT') return;
      if (!browserNotifyOn() || quiet.current || !m || m.sender_id === myId || m.deleted_at) return;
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
    });

    const channel = supabase
      .channel(`browser-notify-${Math.random().toString(36).slice(2)}`)
      .on('postgres_changes', { event: 'INSERT', schema: 'public', table: 'notifications', filter: `user_id=eq.${myId}` }, async ({ new: n }) => {
        if (!browserNotifyOn() || quiet.current || !n || !document.hidden) return;
        const { data: actor } = n.actor_id && n.kind !== 'verified' && n.kind !== 'verify_declined'   // those come from Porch
          ? await supabase.from('profiles').select('display_name, avatar_url').eq('id', n.actor_id).maybeSingle()
          : { data: null };
        const label = n.kind === 'mention' && !n.chat_id ? 'n_mention_post' : `n_${n.kind}`;
        const link = n.chat_id ? `#/c/${n.chat_id}` : n.post_id ? `#/p/${n.post_id}` : '#/alerts';
        show('Porch', `${actor?.display_name || ''} ${translate(label)}`.trim(), link, actor?.avatar_url, `n-${n.id}`);
      })
      .subscribe();
    return () => {
      navigator.serviceWorker?.removeEventListener('message', onMessage);
      stopMessages();
      supabase.removeChannel(channel);
    };
  }, [myId]);
}
