import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { acceptRequest, declineRequest, removeFriendship } from '../lib/friends.js';
import { Avatar } from './Bits.jsx';
import { RelationshipRequest } from './ProfileAbout.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';


export default function Notifications() {
  const [friendBusy, setFriendBusy] = useState(false);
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
    if (!(await ask(t('confirmClear')))) return;
    await supabase.from('notifications').delete().eq('user_id', me.id);
    load();
  }

  // One friend action at a time: the buttons are disabled until it finishes,
  // so a double tap can't send two requests.
  async function act(fn) {
    if (friendBusy) return;
    setFriendBusy(true);
    try {
      const { error } = await fn();
      if (error) showError(error);
    } finally {
      setFriendBusy(false);
      refreshRel();
    }
  }

  // Tag requests: show the post on your profile, or take your name off it.
  async function tagAnswer(n, accept) {
    const { error } = await supabase.rpc('respond_tag', { p_post: n.post_id, p_accept: accept });
    if (error) return showError(error);
    toast(t(accept ? 'tagAllowed' : 'tagRemoved'));
    if (!accept) await supabase.from('notifications').delete().eq('id', n.id);
    load();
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
              : n.kind === 'verify_declined'
                ? '#/settings/verification'
                : `#/u/${encodeURIComponent(n.actor.username)}`;
        const label = n.kind === 'mention' && !n.chat_id ? 'n_mention_post' : `n_${n.kind}`;
        const snippet = n.post ? n.post.body || (n.post.image_url ? t('photo') : '') : '';
        const pending = n.kind === 'friend_request' && rel.incoming.includes(n.actor.id);
        return (
          <div key={n.id} className={`notification ${n.read ? '' : 'unread'}`}>
            <a href={`#/u/${encodeURIComponent(n.actor.username)}`}>
              <Avatar profile={n.actor} />
            </a>
            <a className="grow" href={link}>
              <strong>{n.actor.display_name}</strong> {t(label)}
              {snippet && <span className="muted"> · "{snippet.length > 60 ? `${snippet.slice(0, 60)}…` : snippet}"</span>}
              <div className="muted small">{t.ago(n.created_at)}</div>
            </a>
            {n.kind === 'relationship' && <RelationshipRequest fromId={n.actor.id} />}
            {(n.kind === 'tag_request' || n.kind === 'tag') && n.post_id && (
              <div className="row">
                {n.kind === 'tag_request' && (
                  <button className="btn small primary" onClick={() => tagAnswer(n, true)}>{t('allowTag')}</button>
                )}
                <button className="btn small" onClick={() => tagAnswer(n, false)}>{t('removeTag')}</button>
              </div>
            )}
            {pending && (
              <div className="row">
                <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => acceptRequest(me.id, n.actor.id))}>{t('accept')}</button>
                <button className="btn small" disabled={friendBusy} onClick={() => act(() => declineRequest(me.id, n.actor.id))}>{t('decline')}</button>
              </div>
            )}
          </div>
        );
      })}
    </section>
  );
}
