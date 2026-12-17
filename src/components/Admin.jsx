import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';

export default function Admin() {
  return (
    <>
      <Reports />
      <VerificationRequests />
      <BotRequests />
      <Invites />
    </>
  );
}

function Reports() {
  const { version } = useApp();
  const t = useT();
  const [reports, setReports] = useState(null);

  const load = useCallback(async () => {
    const { data, error } = await supabase
      .from('reports')
      .select(
        'id, reason, created_at, reported_body, reported_image, reported_by_author:profiles!reports_reported_author_fkey(id, username, display_name), reporter_profile:profiles!reports_reporter_fkey(username), post:posts(id, body, image_url, author:profiles!posts_author_id_fkey(id, username, display_name)), message:messages!reports_message_id_fkey(id, body, image_url, deleted_at, sender:profiles!messages_sender_id_fkey(id, username, display_name))',
      )
      .eq('resolved', false)
      .order('created_at', { ascending: false });
    if (error) window.alert(error.message);
    setReports(data || []);
  }, []);

  useEffect(() => {
    load();
  }, [load, version]);

  async function removePost(r) {
    if (!window.confirm(t('confirmRemovePost'))) return;
    const { error } = await supabase.from('posts').delete().eq('id', r.post.id);
    if (error) return window.alert(error.message);
    await supabase.from('reports').update({ resolved: true }).eq('id', r.id);
    load();
  }

  async function removeMessage(r) {
    if (!window.confirm(t('confirmRemoveMessage'))) return;
    const { error } = await supabase.rpc('admin_remove_message', { p_message: r.message.id });
    if (error) return window.alert(error.message);
    await supabase.from('reports').update({ resolved: true }).eq('id', r.id);
    load();
  }

  async function dismiss(r) {
    await supabase.from('reports').update({ resolved: true }).eq('id', r.id);
    load();
  }

  return (
    <section className="card">
      <h3>{t('openReports')}</h3>
      {reports === null && <p className="muted small">{t('loading')}</p>}
      {reports?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {reports?.map((r) => (
        <div key={r.id} className="report">
          <p className="small muted">
            {t('reportedBy', { user: r.reporter_profile?.username || '?', time: t.ago(r.created_at) })}
            {r.reason ? ` · "${r.reason}"` : ''}
          </p>
          {r.message ? (
            <blockquote className="reported-message">
              <span className="muted small">{t('chatMessage')}</span>{' '}
              <strong>{r.message.sender?.display_name}</strong> <span className="muted small">@{r.message.sender?.username}</span>
              {r.message.deleted_at ? <p className="muted">{t('messageDeleted')}</p> : <p>{r.message.body}</p>}
              {r.message.image_url && <img className="post-img" src={r.message.image_url} alt="" />}
            </blockquote>
          ) : r.post ? (
            <blockquote>
              <strong>{r.post.author?.display_name}</strong> <span className="muted small">@{r.post.author?.username}</span>
              {r.post.body && <p>{r.post.body}</p>}
              {r.post.image_url && <img className="post-img" src={r.post.image_url} alt="" />}
            </blockquote>
          ) : (
            <blockquote>
              <span className="muted small">{t('savedCopy')}</span>{' '}
              <strong>{r.reported_by_author?.display_name}</strong> <span className="muted small">@{r.reported_by_author?.username}</span>
              {r.reported_body && <p>{r.reported_body}</p>}
              {r.reported_image && <img className="post-img" src={r.reported_image} alt="" />}
            </blockquote>
          )}
          {!r.post && !r.message && r.reported_by_author && <LinkedProfiles profileId={r.reported_by_author.id} />}
          {r.post?.author && <LinkedProfiles profileId={r.post.author.id} />}
          {r.message?.sender && <LinkedProfiles profileId={r.message.sender.id} />}
          <div className="row wrap">
            {r.post && <button className="btn small danger" onClick={() => removePost(r)}>{t('removePost')}</button>}
            {r.message && !r.message.deleted_at && (
              <button className="btn small danger" onClick={() => removeMessage(r)}>{t('removeMessage')}</button>
            )}
            {(r.post?.author || r.message?.sender || r.reported_by_author) && (
              <a className="btn small" href={`#/u/${encodeURIComponent((r.post?.author || r.message?.sender || r.reported_by_author).username)}`}>{t('openProfile')}</a>
            )}
            <button className="btn small" onClick={() => dismiss(r)}>{t('dismiss')}</button>
          </div>
        </div>
      ))}
    </section>
  );
}

function Invites() {
  const t = useT();
  const [codes, setCodes] = useState([]);
  const [code, setCode] = useState('');
  const [uses, setUses] = useState(10);

  const load = useCallback(async () => {
    const { data } = await supabase.from('invite_codes').select('*').order('created_at', { ascending: false });
    setCodes(data || []);
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  async function create(e) {
    e.preventDefault();
    const value = (code.trim() || Math.random().toString(36).slice(2, 10)).toUpperCase();
    const { error } = await supabase.from('invite_codes').insert({ code: value, uses_left: Number(uses) || 1 });
    if (error) return window.alert(error.code === '23505' ? t('codeExists') : error.message);
    setCode('');
    load();
  }

  async function disable(c) {
    await supabase.from('invite_codes').update({ uses_left: 0 }).eq('code', c);
    load();
  }

  return (
    <section className="card">
      <h3>{t('inviteCodes')}</h3>
      <form className="row wrap" onSubmit={create}>
        <input placeholder={t('codePlaceholder')} value={code} onChange={(e) => setCode(e.target.value)} />
        <input type="number" min="1" max="1000" value={uses} onChange={(e) => setUses(e.target.value)} style={{ width: 90 }} />
        <button className="btn primary">{t('create')}</button>
      </form>
      <table className="table">
        <thead>
          <tr>
            <th>{t('code')}</th>
            <th>{t('usesLeft')}</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {codes.map((c) => (
            <tr key={c.code}>
              <td><code>{c.code}</code></td>
              <td>{t.num(c.uses_left)}</td>
              <td>{c.uses_left > 0 && <button className="btn small" onClick={() => disable(c.code)}>{t('turnOff')}</button>}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

// Admins only: the other profiles owned by the same person.
function LinkedProfiles({ profileId }) {
  const t = useT();
  const [list, setList] = useState(null);
  useEffect(() => {
    supabase.rpc('linked_profiles', { p: profileId }).then(({ data }) => setList(data || []));
  }, [profileId]);
  const others = (list || []).filter((p) => p.id !== profileId);
  if (others.length === 0) return null;
  return (
    <p className="linked">
      {t('samePerson', { list: others.map((p) => `@${p.username}${p.is_main ? ' (main)' : ''}`).join(', ') })}
    </p>
  );
}

function VerificationRequests() {
  const { version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('verification_requests')
      .select('id, kind, note, link, created_at, profile:profiles(id, username, display_name)')
      .eq('status', 'pending')
      .order('created_at');
    setItems(data || []);
  }, []);

  useEffect(() => {
    load();
  }, [load, version]);

  async function review(r, approve) {
    const { error } = await supabase.rpc('review_verification', { p_request: r.id, p_approve: approve });
    if (error) window.alert(error.message);
    load();
  }

  return (
    <section className="card">
      <h3>{t('verificationRequests')}</h3>
      {items?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {items?.map((r) => (
        <div key={r.id} className="report">
          <p>
            <a href={`#/u/${encodeURIComponent(r.profile?.username || '')}`}><strong>{r.profile?.display_name}</strong> @{r.profile?.username}</a>
            <span className="muted small"> · {t(`verified_${r.kind}`)} · {t.ago(r.created_at)}</span>
          </p>
          {r.note && <p className="small">{r.note}</p>}
          {r.link && <p className="small"><a className="link" href={r.link} target="_blank" rel="noreferrer noopener">{r.link}</a></p>}
          {r.profile && <LinkedProfiles profileId={r.profile.id} />}
          <div className="row">
            <button className="btn small primary" onClick={() => review(r, true)}>{t('approve')}</button>
            <button className="btn small" onClick={() => review(r, false)}>{t('declineRequest')}</button>
          </div>
        </div>
      ))}
    </section>
  );
}

function BotRequests() {
  const { version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('bots')
      .select('profile_id, can_post, can_read, request_note, profile:profiles(id, username, display_name)')
      .or('can_post.eq.requested,can_read.eq.requested');
    setItems(data || []);
  }, []);

  useEffect(() => {
    load();
  }, [load, version]);

  async function review(b, what, approve) {
    const { error } = await supabase.rpc('review_bot_access', { p_bot: b.profile_id, p_what: what, p_approve: approve });
    if (error) window.alert(error.message);
    load();
  }

  return (
    <section className="card">
      <h3>{t('botRequests')}</h3>
      {items?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {items?.map((b) => (
        <div key={b.profile_id} className="report">
          <p>
            <a href={`#/u/${encodeURIComponent(b.profile?.username || '')}`}><strong>{b.profile?.display_name}</strong> @{b.profile?.username}</a>
          </p>
          {b.request_note && <p className="small">"{b.request_note}"</p>}
          {b.profile && <LinkedProfiles profileId={b.profile.id} />}
          {['post', 'read'].map((what) =>
            b[what === 'post' ? 'can_post' : 'can_read'] === 'requested' ? (
              <div key={what} className="row">
                <span className="small grow">{t(what === 'post' ? 'wantsPost' : 'wantsRead')}</span>
                <button className="btn small primary" onClick={() => review(b, what, true)}>{t('approve')}</button>
                <button className="btn small" onClick={() => review(b, what, false)}>{t('declineRequest')}</button>
              </div>
            ) : null,
          )}
        </div>
      ))}
    </section>
  );
}
