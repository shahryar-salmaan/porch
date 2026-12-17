import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { acceptRequest, removeFriendship } from '../lib/friends.js';
import { Avatar } from './Bits.jsx';
import { RelationshipRequest } from './ProfileAbout.jsx';


export default function Notifications() {
  const { me, rel, refreshRel, refreshUnread, version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('notifications')
      .select(
        'id, kind, read, created_at, post_id, chat_id, actor:profiles!notifications_actor_id_fkey(id, username, display_name, avatar_url), post:posts!notifications_post_id_fkey(body, image_url)',
      )
      .eq('user_id', me.id)
      .order('created_at', { ascending: false })
      .limit(100);
    const rows = (data || []).filter((n) => n.actor);
    setItems(rows);
    // Opening this page marks everything as read.
    if (rows.some((n) => !n.read)) {
      await supabase.from('notifications').update({ read: true }).eq('user_id', me.id).eq('read', false);
      refreshUnread();
    }
  }, [me.id, refreshUnread]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function clearAll() {
    if (!window.confirm(t('confirmClear'))) return;
    await supabase.from('notifications').delete().eq('user_id', me.id);
    load();
  }

  async function act(fn) {
    const { error } = await fn();
    if (error) window.alert(error.message);
    refreshRel();
  }

  if (items === null) return <p className="muted center">{t('loading')}</p>;

  return (
    <section className="card">
      <div className="row between">
        <h3>{t('notifications')}</h3>
        {items.length > 0 && <button className="btn small ghost" onClick={clearAll}>{t('clearAll')}</button>}
      </div>
      {items.length === 0 && <p className="muted small">{t('noNotifications')}</p>}
      {items.map((n) => {
        const link = n.chat_id
          ? `#/c/${n.chat_id}`
          : n.post_id
            ? `#/p/${n.post_id}`
            : n.kind === 'verified'
              ? `#/u/${encodeURIComponent(me.username)}`
              : `#/u/${encodeURIComponent(n.actor.username)}`;
        const snippet = n.post ? n.post.body || (n.post.image_url ? t('photo') : '') : '';
        const pending = n.kind === 'friend_request' && rel.incoming.includes(n.actor.id);
        return (
          <div key={n.id} className={`notification ${n.read ? '' : 'unread'}`}>
            <a href={`#/u/${encodeURIComponent(n.actor.username)}`}>
              <Avatar profile={n.actor} />
            </a>
            <a className="grow" href={link}>
              <strong>{n.actor.display_name}</strong> {t(`n_${n.kind}`)}
              {snippet && <span className="muted"> · "{snippet.length > 60 ? `${snippet.slice(0, 60)}…` : snippet}"</span>}
              <div className="muted small">{t.ago(n.created_at)}</div>
            </a>
            {n.kind === 'relationship' && <RelationshipRequest fromId={n.actor.id} />}
            {pending && (
              <div className="row">
                <button className="btn small primary" onClick={() => act(() => acceptRequest(me.id, n.actor.id))}>{t('accept')}</button>
                <button className="btn small" onClick={() => act(() => removeFriendship(me.id, n.actor.id))}>{t('decline')}</button>
              </div>
            )}
          </div>
        );
      })}
    </section>
  );
}
