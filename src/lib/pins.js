import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { showError } from './feedback.jsx';

// Read under the viewer's normal access policies. Keep pins out of pagination cursors.
const types = {
  post: ['profile_pins', 'profile_id', 'post_id'],
  comment: ['comment_pins', 'post_id', 'comment_id'],
  message: ['message_pins', 'chat_id', 'message_id, message:messages(*)'],
};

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
  return { id, message: data?.message, toggle };
}
