import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { Avatar } from './Bits.jsx';
import { BadgeManager } from './StaffTools.jsx';

// The staff dashboard. Every list and action here is a database function that
// checks the person's staff role itself, so hiding a tab is only for tidiness:
// someone without permission gets an error from the database, not the data.
// Private chats are never shown here, only messages someone reported.

const TABS = [
  ['overview', 'stats.view'],
  ['users', 'users.view'],
  ['reports', 'reports.view'],
  ['verification', 'verification.review'],
  ['staff', 'roles.view'],
  ['bots', 'bots.review'],
  ['badges', 'badges.manage'],
  ['audit', 'audit.view'],
];

export default function Admin() {
  const t = useT();
  const { can, staff } = useApp();
  const tabs = TABS.filter(([, perm]) => can(perm));
  const [tab, setTab] = useState(tabs[0]?.[0] || 'overview');
  return (
    <>
      <section className="card">
        <h2>{t('adm_title')}</h2>
        <p className="muted small">{t('adm_yourRole', { role: t(`role_${staff.role}`) })}</p>
        <div className="row wrap admin-tabs">
          {tabs.map(([key]) => (
            <button key={key} className={`btn small ${tab === key ? 'primary' : ''}`} onClick={() => setTab(key)}>
              {t(`adm_tab_${key}`)}
            </button>
          ))}
        </div>
      </section>
      {tab === 'overview' && <Overview go={setTab} />}
      {tab === 'users' && <Users />}
      {tab === 'reports' && <Reports />}
      {tab === 'verification' && <Verification />}
      {tab === 'staff' && <Staff />}
      {tab === 'bots' && <Bots />}
      {tab === 'badges' && <BadgeManager />}
      {tab === 'audit' && <Audit />}
    </>
  );
}

async function rpc(fn, args) {
  const { data, error } = await supabase.rpc(fn, args);
  if (error) {
    showError(error);
    return { ok: false };
  }
  return { ok: true, data };
}

// ------------------------------------------------------------------ overview

function Overview({ go }) {
  const t = useT();
  const { version } = useApp();
  const [s, setS] = useState(null);
  useEffect(() => {
    rpc('admin_overview').then((r) => r.ok && setS(r.data));
  }, [version]);
  if (!s) return <p className="muted center">{t('loading')}</p>;
  const tiles = [
    ['accounts', s.accounts, `+${s.new_accounts_7d} ${t('adm_this_week')}`],
    ['active_7d', s.active_7d],
    ['profiles', s.profiles],
    ['posts', s.posts, `+${s.posts_7d} ${t('adm_this_week')}`],
    ['comments', s.comments],
    ['groups', s.groups],
    ['pages', s.pages],
    ['bots', s.bots],
    ['open_reports', s.open_reports, null, 'reports'],
    ['pending_verification', s.pending_verification, null, 'verification'],
    ['banned', s.banned, null, 'users'],
    ['staff', s.staff, null, 'staff'],
  ];
  return (
    <section className="stat-grid">
      {tiles.map(([key, value, sub, link]) => (
        <button key={key} className="card stat" onClick={() => link && go(link)} disabled={!link}>
          <span className="stat-value">{Number(value || 0).toLocaleString()}</span>
          <span className="stat-label">{t(`adm_stat_${key}`)}</span>
          {sub && <span className="muted small">{sub}</span>}
        </button>
      ))}
    </section>
  );
}

// ------------------------------------------------------------------ users

function Users() {
  const t = useT();
  const { can } = useApp();
  const [q, setQ] = useState('');
  const [filter, setFilter] = useState('all');
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('admin_users', { p_query: q.trim(), p_filter: filter, p_limit: 50, p_offset: 0 });
    setRows(r.ok ? r.data : []);
  }, [q, filter]);
  useEffect(() => {
    const id = setTimeout(load, 300);
    return () => clearTimeout(id);
  }, [load]);

  async function suspend(u) {
    const days = await askText(t('adm_suspendDays', { name: u.display_name }), { placeholder: '7', required: true });
    if (days === null) return;
    const n = Math.min(30, Math.max(1, parseInt(days, 10) || 7));
    const reason = await askText(t('adm_reasonPrompt'), { required: true });
    if (reason === null) return;
    if ((await rpc('suspend_profile_owner', { p_profile: u.id, p_reason: reason, p_days: n })).ok) { toast(t('adm_done')); load(); }
  }
  async function ban(u) {
    const reason = await askText(t('adm_banPrompt', { name: u.display_name }), { danger: true, required: true, confirm: t('ban') });
    if (reason === null) return;
    if ((await rpc('ban_profile_owner', { p_profile: u.id, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }
  async function unban(u) {
    if (!(await ask(t('adm_unbanConfirm', { name: u.display_name }), { danger: false }))) return;
    if ((await rpc('unban_profile_owner', { p_profile: u.id })).ok) { toast(t('adm_done')); load(); }
  }

  return (
    <section className="card">
      <div className="row wrap">
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={t(can('users.email') ? 'adm_searchUsersEmail' : 'adm_searchUsers')} style={{ flex: 1, minWidth: 200 }} />
        <select value={filter} onChange={(e) => setFilter(e.target.value)}>
          {['all', 'people', 'new', 'reported', 'suspended', 'banned', 'staff', 'pages', 'bots'].map((f) => (
            <option key={f} value={f}>{t(`adm_filter_${f}`)}</option>
          ))}
        </select>
      </div>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.length === 0 && <p className="muted small">{t('adm_noUsers')}</p>}
      {rows?.map((u) => (
        <div key={u.id} className="admin-row">
          <a href={`#/u/${u.username}`}><Avatar profile={u} size={40} /></a>
          <div className="grow">
            <div>
              <a href={`#/u/${u.username}`}><strong>{u.display_name}</strong></a>{' '}
              <span className="muted small">@{u.username}</span>
              {u.role && <span className="pill">{t(`role_${u.role}`)}</span>}
              {u.is_page && <span className="pill">{t('adm_page')}</span>}
              {u.is_bot && <span className="pill">{t('adm_bot')}</span>}
              {!u.is_main && !u.is_page && !u.is_bot && <span className="pill">{t('adm_altProfile')}</span>}
              {u.ban_state !== 'none' && <span className="pill danger">{t(`adm_state_${u.ban_state}`)}</span>}
            </div>
            <div className="muted small">
              {u.email && <>{u.email} · </>}
              {t('adm_joined', { date: t.date(u.created_at) })}
              {u.last_sign_in_at && <> · {t('adm_lastSeen', { when: t.ago(u.last_sign_in_at) })}</>}
              {' · '}{t('adm_postsReports', { posts: u.post_count, reports: u.report_count })}
              {u.ban_state === 'suspended' && u.ban_until && <> · {t('adm_until', { date: t.date(u.ban_until) })}</>}
              {u.ban_reason && u.ban_state !== 'none' && <> · “{u.ban_reason}”</>}
            </div>
          </div>
          <div className="row">
            {u.ban_state === 'none' ? (
              <>
                {can('users.suspend') && <button className="btn small" onClick={() => suspend(u)}>{t('adm_suspend')}</button>}
                {can('users.ban') && <button className="btn small danger" onClick={() => ban(u)}>{t('ban')}</button>}
              </>
            ) : (
              (can('users.suspend') || can('users.ban')) && <button className="btn small" onClick={() => unban(u)}>{t('unban')}</button>
            )}
          </div>
        </div>
      ))}
    </section>
  );
}

// ------------------------------------------------------------------ reports

function Reports() {
  const t = useT();
  const { version, can } = useApp();
  const [open, setOpen] = useState(true);
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('mod_reports', { p_open: open, p_limit: 100 });
    setRows(r.ok ? r.data : []);
  }, [open]);
  useEffect(() => { load(); }, [load, version]);

  async function resolve(r, action) {
    const note = await askText(t(action === 'remove' ? 'adm_removeConfirm' : 'adm_dismissConfirm'), {
      placeholder: t('adm_notePlaceholder'), danger: action === 'remove', confirm: t(action === 'remove' ? 'adm_remove' : 'dismiss'),
    });
    if (note === null) return;
    if ((await rpc('resolve_report', { p_report: r.id, p_action: action, p_note: note })).ok) { toast(t('adm_done')); load(); }
  }

  return (
    <section className="card">
      <div className="row between">
        <h3>{t('adm_tab_reports')}</h3>
        <div className="row">
          <button className={`btn small ${open ? 'primary' : ''}`} onClick={() => setOpen(true)}>{t('adm_open')}</button>
          <button className={`btn small ${!open ? 'primary' : ''}`} onClick={() => setOpen(false)}>{t('adm_resolved')}</button>
        </div>
      </div>
      <p className="muted small">{t('adm_privacyNote')}</p>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {rows?.map((r) => (
        <div key={r.id} className="report">
          <p className="small muted">
            <span className="pill">{t(`adm_kind_${r.kind}`)}</span>
            {r.category && <span className="pill">{t(`rcat_${r.category}`)}</span>}
            {t('reportedBy', { user: r.reporter_username || '?', time: t.ago(r.created_at) })}
            {r.reason ? ` · “${r.reason}”` : ''}
          </p>
          <blockquote>
            {r.author_username && (
              <>
                <a href={`#/u/${r.author_username}`}><strong>{r.author_name}</strong></a>{' '}
                <span className="muted small">@{r.author_username}</span>
                {r.author_open_reports > 1 && <span className="pill danger">{t('adm_moreReports', { n: r.author_open_reports })}</span>}
              </>
            )}
            {r.reported_body && <p>{r.reported_body}</p>}
            {r.reported_image && <img className="post-img" src={r.reported_image} alt="" />}
            {!r.still_exists && <p className="muted small">{t('adm_alreadyGone')}</p>}
            {r.kind === 'post' && r.still_exists && <a className="small" href={`#/p/${r.post_id}`}>{t('adm_openPost')}</a>}
          </blockquote>
          {open && can('reports.resolve') && (
            <div className="row">
              {r.still_exists && can('content.remove') && (
                <button className="btn small danger" onClick={() => resolve(r, 'remove')}>{t('adm_removeAndClose')}</button>
              )}
              <button className="btn small" onClick={() => resolve(r, 'dismiss')}>{t('dismiss')}</button>
            </div>
          )}
          {!open && r.resolution && <p className="muted small">{t('adm_resolution', { what: r.resolution, when: t.ago(r.resolved_at) })}</p>}
        </div>
      ))}
    </section>
  );
}

// ------------------------------------------------------------------ verification

function Verification() {
  const t = useT();
  const { version, staff } = useApp();
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('verification_queue');
    setRows(r.ok ? r.data : []);
  }, []);
  useEffect(() => { load(); }, [load, version]);

  async function review(r, approve) {
    let reason = '';
    if (!approve) {
      reason = await askText(t('adm_declineReason'), { danger: true, confirm: t('declineRequest') });
      if (reason === null) return;
    }
    if ((await rpc('review_verification', { p_request: r.id, p_approve: approve, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }

  return (
    <section className="card">
      <h3>{t('verificationRequests')}</h3>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {rows?.map((r) => (
        <div key={r.id} className="report">
          <div className="row">
            <a href={`#/u/${r.username}`}><Avatar profile={r} size={40} /></a>
            <div className="grow">
              <a href={`#/u/${r.username}`}><strong>{r.display_name}</strong></a> <span className="muted small">@{r.username}</span>
              <div className="muted small">
                {t(`verified_${r.kind}`)} · {t.ago(r.created_at)} · {t('adm_verifyStats', { followers: r.followers, posts: r.posts })}
                {r.previous_declines > 0 && <> · {t('adm_prevDeclines', { n: r.previous_declines })}</>}
              </div>
            </div>
          </div>
          {r.note && <blockquote>{r.note}</blockquote>}
          {r.link && <p className="small"><a href={r.link} target="_blank" rel="noreferrer noopener">{r.link}</a></p>}
          {r.is_mine && staff.role !== 'owner' ? (
            <p className="muted small">{t('adm_ownRequest')}</p>
          ) : (
            <div className="row">
              <button className="btn small primary" onClick={() => review(r, true)}>{t('approve')}</button>
              <button className="btn small" onClick={() => review(r, false)}>{t('declineRequest')}</button>
            </div>
          )}
        </div>
      ))}
    </section>
  );
}

// ------------------------------------------------------------------ staff

const ROLES = ['owner', 'admin', 'moderator', 'support'];

function Staff() {
  const t = useT();
  const { can, staff } = useApp();
  const [rows, setRows] = useState(null);
  const [username, setUsername] = useState('');
  const [role, setRole] = useState('moderator');
  const load = useCallback(async () => {
    const r = await rpc('staff_list');
    setRows(r.ok ? r.data : []);
  }, []);
  useEffect(() => { load(); }, [load]);

  const assignable = ROLES.filter((r) => r !== 'owner' && (r !== 'admin' || can('roles.manage_admins')));

  async function setStaffRole(profileId, newRole, name) {
    const text = newRole ? t('adm_roleConfirm', { name, role: t(`role_${newRole}`) }) : t('adm_roleRemoveConfirm', { name });
    if (!(await ask(text, { danger: !newRole }))) return;
    if ((await rpc('set_staff_role', { p_profile: profileId, p_role: newRole })).ok) { toast(t('adm_done')); load(); }
  }

  async function add(e) {
    e.preventDefault();
    const name = username.trim().replace(/^@/, '').toLowerCase();
    const { data: p } = await supabase.from('profiles').select('id, display_name').eq('username', name).maybeSingle();
    if (!p) return toast(t('noUser'), 'error');
    await setStaffRole(p.id, role, p.display_name);
    setUsername('');
  }

  return (
    <section className="card">
      <h3>{t('adm_tab_staff')}</h3>
      <p className="muted small">{t('adm_rolesHelp')}</p>
      <ul className="small muted">
        {ROLES.map((r) => <li key={r}><strong>{t(`role_${r}`)}</strong>: {t(`role_${r}_help`)}</li>)}
      </ul>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.map((s) => (
        <div key={s.profile_id} className="admin-row">
          <a href={`#/u/${s.username}`}><Avatar profile={s} size={36} /></a>
          <div className="grow">
            <a href={`#/u/${s.username}`}><strong>{s.display_name}</strong></a> <span className="muted small">@{s.username}</span>
            <div className="muted small">
              {t(`role_${s.role}`)} · {t.ago(s.granted_at)}{s.granted_by_username ? ` · ${t('adm_grantedBy', { user: s.granted_by_username })}` : ''}
            </div>
          </div>
          {can('roles.manage') && s.role !== 'owner' && (s.role !== 'admin' || can('roles.manage_admins')) && (
            <div className="row">
              <select value={s.role} onChange={(e) => setStaffRole(s.profile_id, e.target.value, s.display_name)}>
                {assignable.map((r) => <option key={r} value={r}>{t(`role_${r}`)}</option>)}
              </select>
              <button className="btn small danger" onClick={() => setStaffRole(s.profile_id, null, s.display_name)}>{t('adm_removeRole')}</button>
            </div>
          )}
        </div>
      ))}
      {can('roles.manage') && (
        <form className="row wrap" onSubmit={add}>
          <input value={username} onChange={(e) => setUsername(e.target.value)} placeholder={t('adm_usernamePlaceholder')} required />
          <select value={role} onChange={(e) => setRole(e.target.value)}>
            {assignable.map((r) => <option key={r} value={r}>{t(`role_${r}`)}</option>)}
          </select>
          <button className="btn primary">{t('adm_addStaff')}</button>
        </form>
      )}
      {staff.role === 'owner' && <p className="muted small">{t('adm_ownerNote')}</p>}
    </section>
  );
}

// ------------------------------------------------------------------ bots

function Bots() {
  const t = useT();
  const { version } = useApp();
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const { data, error } = await supabase
      .from('bots')
      .select('profile_id, can_post, can_read, request_note, created_at, profile:profiles!bots_profile_id_fkey(id, username, display_name, avatar_url)')
      .or('can_post.eq.requested,can_read.eq.requested');
    if (error) showError(error);
    setRows(data || []);
  }, []);
  useEffect(() => { load(); }, [load, version]);
  async function review(b, what, approve) {
    if ((await rpc('review_bot_access', { p_bot: b.profile_id, p_what: what, p_approve: approve })).ok) load();
  }
  return (
    <section className="card">
      <h3>{t('botRequests')}</h3>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {rows?.map((b) => (
        <div key={b.profile_id} className="report">
          <a href={`#/u/${b.profile?.username}`}><strong>{b.profile?.display_name}</strong></a> <span className="muted small">@{b.profile?.username}</span>
          {b.request_note && <blockquote>{b.request_note}</blockquote>}
          {['post', 'read'].map((what) => (b[`can_${what}`] === 'requested') && (
            <div key={what} className="row">
              <span className="small">{t(`adm_botWants_${what}`)}</span>
              <button className="btn small primary" onClick={() => review(b, what, true)}>{t('approve')}</button>
              <button className="btn small" onClick={() => review(b, what, false)}>{t('declineRequest')}</button>
            </div>
          ))}
        </div>
      ))}
    </section>
  );
}

// ------------------------------------------------------------------ audit log

function Audit() {
  const t = useT();
  const [rows, setRows] = useState(null);
  const [names, setNames] = useState({});
  useEffect(() => {
    (async () => {
      const { data, error } = await supabase
        .from('audit_log')
        .select('id, created_at, actor_profile, actor_role, action, target_profile, details, result')
        .order('created_at', { ascending: false })
        .limit(200);
      if (error) showError(error);
      const list = data || [];
      const ids = [...new Set(list.flatMap((r) => [r.actor_profile, r.target_profile]).filter(Boolean))];
      if (ids.length) {
        const { data: ps } = await supabase.from('profiles').select('id, username').in('id', ids);
        setNames(Object.fromEntries((ps || []).map((p) => [p.id, p.username])));
      }
      setRows(list);
    })();
  }, []);
  const who = (id) => (id ? (names[id] ? `@${names[id]}` : t('adm_deletedProfile')) : '—');
  return (
    <section className="card">
      <h3>{t('adm_tab_audit')}</h3>
      <p className="muted small">{t('adm_auditHelp')}</p>
      {rows === null && <p className="muted small">{t('loading')}</p>}
      {rows?.length === 0 && <p className="muted small">{t('adm_auditEmpty')}</p>}
      <div className="audit">
        {rows?.map((r) => (
          <div key={r.id} className="audit-row small">
            <span className="muted">{t.ago(r.created_at)}</span>
            <span><strong>{who(r.actor_profile)}</strong>{r.actor_role ? ` (${t(`role_${r.actor_role}`)})` : ''}</span>
            <code>{r.action}</code>
            <span>{r.target_profile ? who(r.target_profile) : ''}</span>
            <span className="muted">{Object.keys(r.details || {}).length ? JSON.stringify(r.details) : ''}</span>
          </div>
        ))}
      </div>
    </section>
  );
}
