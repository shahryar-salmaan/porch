import { useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { reactionsAsked, replaceReactions } from './reactionsAsked.js';

export function useChatReactions(chatId, messages, setSavedReactions) {
  const [reactTick, setReactTick] = useState(0);
  const msgIdsKey = messages.map((m) => m.id).join(',');
  const [reactsAsked] = useState(reactionsAsked);
  const latest = useRef(messages);
  latest.current = messages;
  useEffect(() => {
    const recent = latest.current.filter((m) => m.id > 0).slice(-200);
    const ids = reactsAsked.needed(chatId, recent);
    if (!ids.length || document.hidden) return;
    let alive = true;
    const revision = reactsAsked.revision;
    supabase.from('message_reactions').select('message_id, profile_id, emoji').in('message_id', ids)
      .then(({ data, error }) => {
        if (!alive || error || revision !== reactsAsked.revision) return;
        const visible = recent.map((m) => m.id);
        setSavedReactions((old) => replaceReactions(old, ids, data || [], visible));
        reactsAsked.done(chatId, ids, visible);
      });
    return () => { alive = false; };
  }, [chatId, msgIdsKey, reactTick, reactsAsked, setSavedReactions]);

  useEffect(() => {
    let current;
    const change = (id) => {
      reactsAsked.changed(id);
      setReactTick((n) => n + 1);
    };
    const close = () => {
      const previous = current;
      current = null;
      if (previous) supabase.removeChannel(previous);
    };
    const follow = (visibilityEvent) => {
      close();
      if (document.hidden) return;
      if (visibilityEvent) change();
      let joined = false;
      const channel = current = supabase.channel(`reacts-${chatId}-${Math.random().toString(36).slice(2)}`);
      channel.on('postgres_changes', { event: '*', schema: 'public', table: 'message_reactions', filter: `chat_id=eq.${chatId}` },
        ({ new: row, old }) => {
          if (current === channel) change(row?.message_id ?? old?.message_id);
        }).subscribe((status) => {
          if (current !== channel || status !== 'SUBSCRIBED') return;
          if (joined) change();
          joined = true;
        });
    };
    follow();
    document.addEventListener('visibilitychange', follow);
    return () => { document.removeEventListener('visibilitychange', follow); close(); };
  }, [chatId, reactsAsked]);

  return (id) => {
    reactsAsked.changed(id);
    setReactTick((n) => n + 1);
  };
}
