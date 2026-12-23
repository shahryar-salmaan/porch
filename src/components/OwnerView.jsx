import { useCallback, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { useIdleTimeout } from '../lib/idleTimeout.js';
import { Avatar } from './Bits.jsx';

const IDLE_MS = 20 * 60 * 1000;
const PAGE_SIZE = 30;
const SECTIONS = ['posts', 'chats', 'notifications', 'profile'];

// Support preview deliberately never swaps me(), the JWT, or the active profile.
// All reads use a server-verified, owner-only, read-only RPC instead of regular
// profile queries, so a clicked control cannot accidentally write as the target.
export default function OwnerView({ sessionId }) {
  const t = useT();
  const [profile, setProfile] = useState(null);
  const [section, setSection] = useState('posts');
  const [chat, setChat] = useState(null);
  const [rows, setRows] = useState([]);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const closing = useRef(false);
  const request = useRef(0);

  const exit = useCallback(async (reason = 'manual') => {
    if (closing.current) return;
    closing.current = true;
    const { error } = await supabase.rpc('owner_view_as_end', {
      p_session: sessionId,
      p_reason: reason,
    });
    // Leave the page either way: being stuck in it because the internet dropped helps nobody,
    // and the database ends the session by itself.
    if (error) showError(error);
    window.location.hash = '#/admin/users';
  }, [sessionId]);

  const load = useCallback(async (next = 'posts', nextChat = null, before = null, append = false) => {
    const ticket = ++request.current;
    setLoading(true);
    setFailed(false);
    const { data, error } = await supabase.rpc('owner_view_as_read', {
      p_session: sessionId,
      p_section: next,
      p_chat: nextChat,
      p_before: before,
      p_limit: PAGE_SIZE,
    });
    if (ticket !== request.current) return;
    setLoading(false);
    if (error) {
      setFailed(true);
      showError(error);
      return;
    }
    if (data?.expired) {
      void exit('idle_timeout');
      return;
    }
    const items = data?.rows || [];
    setProfile(data.profile);
    setSection(next);
    setRows((old) => (append ? [...old, ...items] : items));
    setHasMore(items.length === PAGE_SIZE);
  }, [sessionId, exit]);

  useEffect(() => {
    void load('posts');
    return () => { request.current += 1; };
  }, [load]);

  // Leaving through normal navigation is an exit too, even if the user did not
  // press Exit. The server additionally rejects sessions after 20 minutes idle.
  useEffect(() => {
    const onRoute = () => {
      if (!window.location.hash.startsWith('#/admin-view/' + sessionId) && !closing.current) {
        closing.current = true;
        void supabase.rpc('owner_view_as_end', { p_session: sessionId, p_reason: 'manual' });
      }
    };
    window.addEventListener('hashchange', onRoute);
    return () => window.removeEventListener('hashchange', onRoute);
  }, [sessionId]);

  useIdleTimeout(
    () => { void exit('idle_timeout'); },
    IDLE_MS,
    () => {
      void supabase.rpc('owner_view_as_touch', { p_session: sessionId }).then(({ data, error }) => {
        if (!error && data === false) void exit('idle_timeout');
      });
    },
  );

  function openSection(next) {
    setChat(null);
    setRows([]);
    void load(next);
  }

  function openChat(item) {
    setChat(item);
    setRows([]);
    void load('messages', item.id);
  }

  function older() {
    const last = rows[rows.length - 1];
    if (!last || loading) return;
    void load(section, chat?.id || null, last.id, true);
  }

  return (
    <div className="owner-view" data-readonly="true">
      <div className="owner-view-bar" role="status">
        <span className="owner-view-indicator" aria-hidden="true" />
        <strong>{profile ? t('viewAsViewing', { name: profile.display_name }) : t('viewAsOpening')}</strong>
        <span className="owner-view-pill">{t('viewAsReadOnly')}</span>
        <button type="button" className="btn small" onClick={() => void exit()}>{t('viewAsExit')}</button>
      </div>

      <div className="owner-view-body">
        <p className="muted small">{t('viewAsScope')}</p>
        {profile && (
          <div className="owner-view-identity">
            <Avatar profile={profile} size={52} />
            <div><strong>{profile.display_name}</strong><p className="muted small">@{profile.username}</p></div>
          </div>
        )}

        <nav className="owner-view-tabs" aria-label={t('viewAsNavigate')}>
          {SECTIONS.map((s) => (
            <button key={s} type="button" className={(section === s || (s === 'chats' && section === 'messages')) ? 'on' : ''}
              onClick={() => openSection(s)}>{t('viewAsTab_' + s)}</button>
          ))}
        </nav>

        {section === 'messages' && (
          <button className="btn small" type="button" onClick={() => openSection('chats')}>
            {t('viewAsBackChats')}
          </button>
        )}
        {section === 'messages' && chat && <h3>{chat.name || chat.members || t('viewAsChat')}</h3>}

        {section === 'profile' && profile && (
          <section className="card owner-view-item">
            <h3>{profile.display_name}</h3>
            <p className="muted">@{profile.username}</p>
            <p>{profile.bio || t('viewAsNoBio')}</p>
            <p className="muted small">{t('viewAsJoined', { date: t.date(profile.created_at) })}</p>
          </section>
        )}

        {section === 'posts' && rows.map((p) => (
          <article className="card owner-view-item" key={p.id}>
            <p className="muted small">{t('viewAsPostAt', { date: t.date(p.created_at) })}</p>
            {p.body && <p className="owner-view-post-body">{p.body}</p>}
            {p.image_url && <img className="owner-view-post-image" src={p.image_url} alt={t('photo')} loading="lazy" />}
          </article>
        ))}

        {section === 'chats' && rows.map((c) => (
          <button className="card owner-view-chat" key={c.id} type="button" onClick={() => openChat(c)}>
            <strong>{c.name || c.members || t('viewAsChat')}</strong>
            {c.last_message_at && <span className="muted small">{t('viewAsUpdated', { date: t.date(c.last_message_at) })}</span>}
          </button>
        ))}

        {section === 'messages' && rows.map((m) => (
          <article className="card owner-view-item" key={m.id}>
            <p className="muted small">{m.sender_name || t('deletedUser')} · {t.date(m.created_at)}</p>
            {m.body && <p className="owner-view-post-body">{m.body}</p>}
            {(m.image_url || m.audio_url) && <p className="muted small">{t('viewAsAttachment')}</p>}
          </article>
        ))}

        {section === 'notifications' && rows.map((n) => (
          <article className="card owner-view-item" key={n.id}>
            <strong>{n.actor_name || t('deletedUser')}</strong>
            <span className="muted"> · {n.kind.replace(/_/g, ' ')}</span>
            <p className="muted small">{t.date(n.created_at)}</p>
          </article>
        ))}

        {loading && <p className="muted center">{t('loading')}</p>}
        {failed && <button className="btn" type="button" onClick={() => void load(section, chat?.id)}>{t('tryAgain')}</button>}
        {!loading && !failed && section !== 'profile' && rows.length === 0 && <p className="muted center">{t('viewAsEmpty')}</p>}
        {!loading && !failed && hasMore && ['posts', 'messages', 'notifications'].includes(section) &&
          <button className="btn" type="button" onClick={older}>{t('loadMore')}</button>}
      </div>
    </div>
  );
}
