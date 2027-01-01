import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { showError } from './feedback.jsx';

// Read under the viewer's normal access policies. Keep pins out of pagination cursors.
const types = {
  post: ['profile_pins', 'profile_id', 'post_id'],
  comment: ['comment_pins', 'post_id', 'comment_id'],
};

// Each chat's pins as last seen (memory only): opening it again shows the bar at once, not half a second later.
const lastPins = new Map();
supabase.auth?.onAuthStateChange?.((event) => { if (event === 'SIGNED_OUT') lastPins.clear(); });

/** The pinned messages of a chat, newest first (several since update 128). `set(id, on)` tells whether it worked. */
export function usePinnedMessages(chatId, viewer) {
  const [row, setRow] = useState(null);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    if (!chatId) return;
    let current = true;
    let request = 0;
    async function refresh() {
      if (document.hidden) return;
      const ticket = ++request;
      const { data, error } = await supabase.from('message_pins').select('message_id, message:messages(*)').eq('chat_id', chatId);
      if (!current || ticket !== request || error) return;
      const next = { chatId, viewer, list: (data || []).map((r) => r.message).filter(Boolean).sort((a, b) => b.id - a.id) };
      lastPins.set(`${viewer}/${chatId}`, next);
      setRow(next);
    }
    refresh();
    document.addEventListener('visibilitychange', refresh);
    return () => { current = false; document.removeEventListener('visibilitychange', refresh); };
  }, [chatId, viewer, revision]);
  async function set(id, on) {
    const { error } = await supabase.rpc('set_pin', { p_kind: 'message', p_id: id, p_pin: on });
    if (error) { showError(error); return false; }
    setRevision((n) => n + 1);
    return true;
  }
  const now = row && row.chatId === chatId && row.viewer === viewer ? row : lastPins.get(`${viewer}/${chatId}`);
  return { list: now?.list || NONE, set };
}
const NONE = [];

export function usePin(kind, parent, viewer) {
  const [row, setRow] = useState(null);
  const [revision, setRevision] = useState(0);
  const [table, column, fields] = types[kind];
  useEffect(() => {
    if (!parent) return;
    let current = true;
    let request = 0;
    async function refresh() {
      if (document.hidden) return;
      const ticket = ++request;
      const { data, error } = await supabase.from(table).select(fields).eq(column, parent).maybeSingle();
      if (current && ticket === request && !error) setRow({ parent, viewer, data });
    }
    refresh();
    document.addEventListener('visibilitychange', refresh);
    return () => { current = false; document.removeEventListener('visibilitychange', refresh); };
  }, [parent, viewer, table, column, fields, revision]);
  const data = row && row.parent === parent && row.viewer === viewer ? row.data : null;
  const id = data?.[kind + '_id'];
  async function toggle(target) {
    const { error } = await supabase.rpc('set_pin', { p_kind: kind, p_id: target, p_pin: id !== target });
    if (error) return showError(error);
    setRevision(n => n + 1);
  }
  return { id, toggle };
}
