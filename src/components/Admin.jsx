import { callFirst } from '../lib/callFirst.js';
import ListLoading from './ListLoading.jsx';
import { AnnouncementBar } from './AnnouncementBar.jsx';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { Avatar, NameBadges, BadgeList } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { openView } from '../lib/viewAs.js';
import { spent } from '../lib/spent.js';
import { PersonNumbers, usePersonStats } from './PersonNumbers.jsx';
import { LINK_KINDS, deleteIds, deleteLeftoverIds, openIds } from '../lib/verification.js';
import { AuditFilter, Investigate, OwnerCheck, OwnerEditGroup, TopPeople, auditFold, auditGroup } from './OwnerTools.jsx';
import { AppealsAdmin } from './AppealsAdmin.jsx';
import { InsightsPanel, ProblemsAdmin, StaffWork } from './Insights.jsx';
import { canUndo } from '../lib/insights.js';
import { VideosAdmin } from './VideosAdmin.jsx';
import { BotsAdmin } from './BotsAdmin.jsx';
import { CoinsAdmin } from './CoinsAdmin.jsx';
import { BadgeManager, BadgeTools, ReachTool, RestrictTools } from './StaffTools.jsx';
import { FromPorchPreview, NoticeTool } from './FromPorch.jsx';

// The staff dashboard. Every list and action here is a database function that
// checks the person's staff role itself, so hiding a tab is only for tidiness:
// someone without permission gets an error from the database, not the data.
// Private chats are never shown here, only messages someone reported.

const TABS = [
  ['overview', 'stats.view', 'home'],
  ['users', 'users.view', 'people'],
  ['reports', 'reports.view', 'shield'],
  ['appeals', 'appeals', 'undo'],
  ['content', 'content.remove', 'page'],
  ['groups', 'content.remove', 'friends'],
  ['verification', 'verification.review', 'verified'],
  ['bots', 'bots.review', 'bot'],
  ['announce', 'announce', 'bell'],
  ['badges', 'badges.manage', 'award'],
  ['staff', 'roles.view', 'crown'],
  ['problems', 'problems.handle', 'markUnread'],
  ['videos', 'videos', 'play'],
  ['coins', 'videos', 'coins'],
  ['rules', 'stats.view', 'settings'],
  ['audit', 'audit.view', 'eye'],
];

// A filter or search that is still set after visiting a profile and pressing Back.
function useKept(key, initial) {
  const name = `porch-admin-${key}`;
  const [value, setValue] = useState(() => {
    try { const v = sessionStorage.getItem(name); return v === null ? initial : JSON.parse(v); } catch { return initial; }
  });
  const set = useCallback((v) => {
    setValue(v);
    try { sessionStorage.setItem(name, JSON.stringify(v)); } catch { /* blocked */ }
  }, [name]);
  return [value, set];
}

async function rpc(fn, args, fallback) {
  const { data, error } = await supabase.rpc(fn, args);
  if (error) {
    showError(error, /Could not find the function|schema cache/.test(error.message) ? fallback : null);
    return { ok: false };
  }
  return { ok: true, data };
}

export default function Admin({ tab: wanted }) {
  const t = useT();
  const { can, staff, version } = useApp();
  // Announcements: the banner is the owner's; messages to everyone are for admins too.
  const allowed = (perm) => (perm === 'announce' ? can('platform.config') || can('announce.send') : perm === 'appeals' ? can('users.restrict') || can('users.suspend') || can('users.ban') : perm === 'videos' ? staff.role === 'owner' : can(perm));
  const tabs = TABS.filter(([, perm]) => allowed(perm));
  // The open tab lives in the address (#/admin/verification), so Back from a
  // profile opened here returns to the same tab, at the same place.
  const tab = tabs.some(([key]) => key === wanted) ? wanted : (tabs[0]?.[0] || 'overview');
  const setTab = useCallback((key) => { window.location.hash = `#/admin/${key}`; }, []);
  // Profile id open in the side panel. Kept for this browser tab, so it is still
  // open after visiting that person's profile and pressing Back.
  const [person, setPersonState] = useState(() => sessionStorage.getItem('porch-admin-person'));
  const setPerson = useCallback((id) => {
    setPersonState(id);
    try { if (id) sessionStorage.setItem('porch-admin-person', id); else sessionStorage.removeItem('porch-admin-person'); } catch { /* blocked */ }
  }, []);
  const [counts, setCounts] = useState({});

  // Little numbers on the menu: what is waiting for someone.
  useEffect(() => {
    (async () => {
      const { data } = await supabase.rpc('staff_waiting');
      if (data) setCounts(data);
    })();
  }, [version, tab]);

  return (
    <div className="admin">
      <aside className="admin-nav">
        <div className="admin-brand">
          <strong>{t('adm_title')}</strong>
          <span className="pill">{t(`role_${staff.role}`)}</span>
        </div>
        <nav>
          {tabs.map(([key, , icon]) => (
            <button key={key} className={tab === key ? 'on' : ''} onClick={() => setTab(key)}>
              <Icon name={icon} size={18} />
              <span>{t(`adm_tab_${key}`)}</span>
              {counts[key] > 0 && <span className="admin-count">{counts[key]}</span>}
            </button>
          ))}
        </nav>
        <p className="muted small admin-privacy"><Icon name="lock" size={13} /> {t('adm_privacyShort')}</p>
      </aside>
      <main className="admin-main">
        {tab === 'overview' && <OwnerParts key="overview" words={['ins_now', 'ins_who']} second={<InsightsPanel />}><Overview go={setTab} counts={counts} openPerson={setPerson} /></OwnerParts>}
        {tab === 'users' && <Users openPerson={setPerson} />}
        {tab === 'reports' && <Reports openPerson={setPerson} />}
        {tab === 'content' && <Content openPerson={setPerson} />}
        {tab === 'groups' && <Groups />}
        {tab === 'verification' && <Verification />}
        {tab === 'bots' && <><Head title={t('adm_tab_bots')} /><BotsAdmin onRules={can('platform.config') ? () => setTab('rules') : null} /></>}
        {tab === 'announce' && <Announcement />}
        {tab === 'badges' && <BadgeManager />}
        {tab === 'staff' && <OwnerParts key="staff" words={['work_team', 'work_did']} second={<StaffWork Log={Audit} />}><Staff openPerson={setPerson} /></OwnerParts>}
        {tab === 'appeals' && <><Head title={t('adm_tab_appeals')} /><AppealsAdmin /></>}
        {tab === 'problems' && <><Head title={t('adm_tab_problems')} /><ProblemsAdmin /></>}
        {tab === 'videos' && <><Head title={t('adm_tab_videos')} /><VideosAdmin /></>}
        {tab === 'coins' && <><Head title={t('adm_tab_coins')} /><CoinsAdmin /></>}
        {tab === 'rules' && <Rules />}
        {tab === 'audit' && <Audit />}
      </main>
      {person && <PersonPanel id={person} onClose={() => setPerson(null)} />}
    </div>
  );
}

function Head({ title, sub, children }) {
  return (
    <div className="admin-head">
      <div>
        <h2>{title}</h2>
        {sub && <p className="muted small">{sub}</p>}
      </div>
      {children && <div className="row wrap">{children}</div>}
    </div>
  );
}

// A tab with a second part only the owner sees.
function OwnerParts({ words, second, children }) {
  const t = useT();
  const { staff } = useApp();
  const [part, setPart] = useKept(`part-${words[0]}`, 0);
  if (staff.role !== 'owner') return children;
  return <><Seg value={part} options={words.map((w, i) => [i, t(w)])} onChange={setPart} />{part ? second : children}</>;
}

function Seg({ value, options, onChange }) {
  return (
    <div className="segmented">
      {options.map(([v, label]) => (
        <button key={v} type="button" className={value === v ? 'on' : ''} onClick={() => onChange(v)}>{label}</button>
      ))}
    </div>
  );
}

function PersonLine({ p, onOpen, children }) {
  return (
    <button className="admin-person" onClick={() => onOpen?.(p.id)}>
      <Avatar profile={p} size={40} />
      <span className="grow">
        <strong>{p.display_name}</strong> <span className="muted small">@{p.username}</span>
        {children}
      </span>
      <Icon name="chevron" size={16} />
    </button>
  );
}

// ------------------------------------------------------------------ overview

function Overview({ go, counts, openPerson }) {
  const t = useT();
  const { version, can } = useApp();
  const [s, setS] = useState(null);
  const [days, setDays] = useState(null);
  const [usage, setUsage] = useState([]);
  const [recent, setRecent] = useState([]);
  const [active, setActive] = useState(null);
  const [people, setPeople] = useState([]);
  const owner = can('platform.config');
  // How many people are here now, and for the owner who (migration 105). Read again every 30 seconds while the page is open.
  useEffect(() => {
    const load = () => {
      if (document.hidden) return;
      supabase.rpc('admin_active').then(({ data, error }) => { if (!error) setActive(data); }, () => {});
      if (owner) supabase.rpc('owner_active_people').then(({ data, error }) => { if (!error) setPeople(data || []); }, () => {});
    };
    load();
    const timer = setInterval(load, 30000);
    return () => clearInterval(timer);
  }, [owner]);
  useEffect(() => {
    rpc('admin_overview').then((r) => r.ok && setS(r.data));
    supabase.rpc('admin_activity', { p_days: 14 }).then(({ data, error }) => setDays(error ? [] : data));
    supabase.rpc('admin_usage', { p_days: 14 }).then(({ data, error }) => setUsage(error ? [] : data || []));
    if (can('users.view')) supabase.rpc('admin_users', { p_query: '', p_filter: 'people', p_limit: 6, p_offset: 0 }).then(({ data }) => setRecent(data || []));
  }, [version, can]);
  if (!s) return <ListLoading />;

  const waiting = [
    ['reports', counts.reports, 'adm_wait_reports', 'shield'],
    ['appeals', counts.appeals, 'adm_wait_appeals', 'undo'],
    ['problems', counts.problems, 'adm_wait_problems', 'markUnread'],
    ['verification', counts.verification, 'adm_wait_verification', 'verified'],
    ['bots', counts.bots, 'adm_wait_bots', 'bot'],
  ].filter(([key, n]) => TABS.find(([k, p]) => k === key && p !== 'announce' && (can(p) || k === 'appeals' && n > 0)));
  const tiles = [
    ['accounts', s.accounts, `+${s.new_accounts_7d} ${t('adm_this_week')}`, 'people'],
    ['active_7d', s.active_7d, null, 'people'],
    ['posts', s.posts, `+${s.posts_7d} ${t('adm_this_week')}`, 'page'],
    ['comments', s.comments, null, 'comment'],
    ['groups', s.groups, null, 'friends'],
    ['pages', s.pages, null, 'globe'],
    ['bots', s.bots, null, 'bot'],
    ['banned', s.banned, null, 'ban'],
  ];

  return (
    <>
      <Head title={t('adm_tab_overview')} sub={t('adm_overviewSub')} />
      {can('users.view') && <button type="button" className="admin-search as-button" onClick={() => go('users')}><Icon name="search" size={18} /> {t('adm_findPerson')}</button>}
      {waiting.length > 0 && waiting.every(([, n]) => !n) && <p className="card admin-calm"><Icon name="check" size={18} /> {t('adm_allCalm')}</p>}
      <div className="admin-waiting">
        {waiting.filter(([, n]) => n > 0).map(([key, n, label, icon]) => (
          <button key={key} className="admin-wait hot" onClick={() => go(key)}>
            <Icon name={icon} size={20} />
            <span className="grow">{t(label)}</span>
            <strong>{n}</strong>
            <Icon name="chevron" size={16} />
          </button>
        ))}
      </div>
      {days?.length > 1 && (
        <section className="card admin-today">
          <h3>{t('adm_todaySoFar')}</h3>
          <div className="pn-row four">
            {['signups', 'posts', 'comments', 'messages'].map((k) => (
              <div key={k}><strong>{Number(days[days.length - 1][k] || 0).toLocaleString()}</strong><span className="small">{t(`adm_chart_${k}`)}</span>
                <span className="muted small">{t('adm_yesterdayN', { n: Number(days[days.length - 2][k] || 0).toLocaleString() })}</span></div>
            ))}
          </div>
        </section>
      )}
      {active && <p className="muted small admin-active"><strong>{active.now}</strong> {t('adm_stat_active_now')} · {t('adm_activeMore', { hour: active.hour, day: active.day })}</p>}
      {people.length > 0 && <ActivePeople people={people} onOpen={openPerson} />}
      {owner && <TopPeople onOpen={openPerson} chart={(rows) => <BarChart title={t('adm_chart_time')} rows={rows} field="minutes" words={(n) => spent(n * 60)} />} />}
      {days === null ? null : days.length === 0 ? (
        <p className="muted small">{t('needUpdate010')}</p>
      ) : (
        <div className="chart-grid">
          <BarChart title={t('adm_chart_signups')} rows={days} field="signups" />
          <BarChart title={t('adm_chart_posts')} rows={days} field="posts" />
          <BarChart title={t('adm_chart_comments')} rows={days} field="comments" />
          <BarChart title={t('adm_chart_messages')} rows={days} field="messages" />
          {usage.length > 0 && <BarChart title={t('adm_chart_active')} rows={usage} field="active" />}
          {usage.length > 0 && <BarChart title={t('adm_chart_minutes')} rows={usage} field="avg_minutes" />}
          {usage.length > 0 && <BarChart title={t('adm_chart_seen')} rows={usage} field="posts_seen" />}
        </div>
      )}
      <section className="stat-grid">
        {tiles.map(([key, value, sub, icon]) => (
          <div key={key} className="card stat">
            <span className="stat-icon"><Icon name={icon} size={18} /></span>
            <span className="stat-value">{Number(value || 0).toLocaleString()}</span>
            <span className="stat-label">{t(`adm_stat_${key}`)}</span>
            {sub && <span className="muted small">{sub}</span>}
          </div>
        ))}
      </section>
      {recent.length > 0 && (
        <section className="card">
          <h3>{t('adm_newest')}</h3>
          {recent.map((u) => (
            <PersonLine key={u.id} p={u} onOpen={openPerson}>
              <span className="muted small"> · {t.ago(u.created_at)}</span>
            </PersonLine>
          ))}
        </section>
      )}
    </>
  );
}

// Owner only: who has Porch open, then who had it open in the last hour.
function ActivePeople({ people, onOpen }) {
  const t = useT();
  const [all, setAll] = useState(false);
  return (
    <section className="card">
      <h3>{t('adm_stat_active_now')}</h3>
      {(all ? people : people.slice(0, 6)).map((p) => (
        <PersonLine key={p.id} p={p} onOpen={onOpen}>
          <span className="muted small"> · {p.here ? t('adm_activeHere') : t.ago(p.seen_at)}{p.today >= 60 ? ` · ${t('adm_timeToday', { time: spent(p.today) })}` : ''}{p.hidden ? ` · ${t('adm_hidesStatus')}` : ''}</span>
        </PersonLine>
      ))}
      {people.length > 6 && <button className="btn small" onClick={() => setAll(!all)}>{all ? t('adm_showFewer') : t('adm_showAll', { n: people.length })}</button>}
    </section>
  );
}

// One measure over the last days: thin bars, rounded tops, a tooltip on hover,
// and the same numbers as a table for screen readers and anyone who prefers it.
function BarChart({ title, rows, field, words = (n) => Number(n).toLocaleString() }) {
  const t = useT();
  const [hover, setHover] = useState(null);
  const max = Math.max(1, ...rows.map((r) => Number(r[field])));
  const total = rows.reduce((a, r) => a + Number(r[field]), 0);
  const W = 280, H = 92, gap = 2, bw = (W - gap * (rows.length - 1)) / rows.length;
  const day = (d) => new Date(`${d}T00:00:00`).toLocaleDateString([], { day: 'numeric', month: 'short' });
  return (
    <figure className="card chart">
      <figcaption>
        <span className="muted small">{title}</span>
        <strong>{words(total)}</strong>
        <span className="muted small">{t('adm_last14')}</span>
      </figcaption>
      <div className="chart-plot" onMouseLeave={() => setHover(null)}>
        <svg viewBox={`0 0 ${W} ${H}`} preserveAspectRatio="none" role="img" aria-label={`${title}: ${total}`}>
          <line x1="0" x2={W} y1={H - 0.5} y2={H - 0.5} className="chart-base" />
          {rows.map((r, i) => {
            const v = Number(r[field]);
            const h = v === 0 ? 0 : Math.max(3, (v / max) * (H - 6));
            const x = i * (bw + gap);
            const rad = Math.min(4, bw / 2, h);
            return (
              <g key={r.day} onMouseEnter={() => setHover(i)}>
                <rect x={x} y="0" width={bw + gap} height={H} fill="transparent" />
                {h > 0 && (
                  <path className={`chart-bar ${hover === i ? 'on' : ''}`}
                    d={`M${x},${H} V${H - h + rad} Q${x},${H - h} ${x + rad},${H - h} H${x + bw - rad} Q${x + bw},${H - h} ${x + bw},${H - h + rad} V${H} Z`} />
                )}
              </g>
            );
          })}
        </svg>
        {hover !== null && (
          <div className="chart-tip" style={{ left: `${((hover + 0.5) / rows.length) * 100}%` }}>
            <strong>{Number(rows[hover][field]).toLocaleString()}</strong> {day(rows[hover].day)}
          </div>
        )}
      </div>
      <div className="chart-axis muted"><span>{day(rows[0].day)}</span><span>{t('today')}</span></div>
      <details className="chart-table small">
        <summary>{t('adm_showTable')}</summary>
        <table><tbody>{rows.map((r) => <tr key={r.day}><td>{day(r.day)}</td><td>{Number(r[field])}</td></tr>)}</tbody></table>
      </details>
    </figure>
  );
}

// ------------------------------------------------------------------ people

const USERS_PAGE = 100;

function Users({ openPerson }) {
  const t = useT();
  const { can } = useApp();
  const [q, setQ] = useKept('users-q', '');
  const [filter, setFilter] = useKept('users-filter', 'all');
  const [rows, setRows] = useState(null);
  const [more, setMore] = useState(false);
  const load = useCallback(async () => {
    const r = await rpc('admin_users', { p_query: q.trim(), p_filter: filter, p_limit: USERS_PAGE, p_offset: 0 });
    setRows(r.ok ? r.data : []);
    setMore(r.ok && r.data.length === USERS_PAGE);
  }, [q, filter]);
  // The next page of people (the list used to stop at the first 100).
  async function loadMore() {
    const r = await rpc('admin_users', { p_query: q.trim(), p_filter: filter, p_limit: USERS_PAGE, p_offset: rows?.length || 0 });
    if (!r.ok) return;
    setRows((old) => [...(old || []), ...r.data.filter((u) => !(old || []).some((o) => o.id === u.id))]);
    setMore(r.data.length === USERS_PAGE);
  }
  useEffect(() => {
    const id = setTimeout(load, 300);
    return () => clearTimeout(id);
  }, [load]);

  return (
    <>
      <Head title={t('adm_tab_users')} sub={t('adm_usersSub')} />
      <div className="admin-search">
        <Icon name="search" size={18} />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={t(can('users.email') ? 'adm_searchUsersEmail' : 'adm_searchUsers')} />
      </div>
      <div className="chip-row">
        {['all', 'people', 'new', 'reported', 'suspended', 'banned', 'staff', 'pages', 'bots'].map((f) => (
          <button key={f} className={`chip ${filter === f ? 'on' : ''}`} onClick={() => setFilter(f)}>{t(`adm_filter_${f}`)}</button>
        ))}
      </div>
      <section className="card admin-list">
        {rows === null && <ListLoading />}
        {rows?.length === 0 && <p className="muted small">{t('adm_noUsers')}</p>}
        {rows?.map((u) => (
          <PersonLine key={u.id} p={u} onOpen={openPerson}>
            <span className="admin-tags">
              {u.role && <span className="pill">{t(`role_${u.role}`)}</span>}
              {u.is_page && <span className="pill">{t('adm_page')}</span>}
              {u.is_bot && <span className="pill">{t('adm_bot')}</span>}
              {!u.is_main && !u.is_page && !u.is_bot && <span className="pill">{t('adm_altProfile')}</span>}
              {u.ban_state !== 'none' && <span className="pill danger">{t(`adm_state_${u.ban_state}`)}</span>}
              {u.report_count > 0 && <span className="pill danger">{t('adm_reportsN', { n: u.report_count })}</span>}
            </span>
            <span className="muted small block">
              {u.email && <>{u.email} · </>}
              {t('adm_joined', { date: t.date(u.created_at) })}
              {u.last_sign_in_at && <> · {t('adm_lastSeen', { when: t.ago(u.last_sign_in_at) })}</>}
              {' · '}{t('adm_postsN', { n: u.post_count })}
            </span>
          </PersonLine>
        ))}
        {more && <button className="btn small" onClick={loadMore}>{t('showMore')}</button>}
      </section>
    </>
  );
}

// Everything about one person, and everything staff can do about them.
function PersonPanel({ id, onClose }) {
  const t = useT();
  const { can, staff, me } = useApp();
  const [d, setD] = useState(null);
  const [posts, setPosts] = useState([]);
  const [linked, setLinked] = useState(null);
  const stats = usePersonStats(id, staff.role === 'owner');
  // Only a different person loads again (or an action that calls load): the parent's onClose is
  // a new function on each of its renders, so it is read through a ref, not a dependency.
  const closeRef = useRef(onClose);
  closeRef.current = onClose;
  const load = useCallback(async () => {
    const r = await rpc('admin_user_detail', { p_profile: id }, t('needUpdate010'));
    if (!r.ok) return closeRef.current();
    setD(r.data);
    if (can('content.remove')) supabase.rpc('admin_posts', { p_query: '', p_author: id, p_limit: 10, p_offset: 0 }).then(({ data }) => setPosts(data || []));
  }, [id, can, t]);
  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    const esc = (e) => e.key === 'Escape' && !document.querySelector('.sheet-backdrop') && onClose();
    window.addEventListener('keydown', esc);
    return () => window.removeEventListener('keydown', esc);
  }, [onClose]);

  if (!d) return <div className="admin-panel-backdrop" onClick={onClose}><aside className="admin-panel"><ListLoading /></aside></div>;
  const isSelf = d.id === me.id;

  async function suspend() {
    const days = await askText(t('adm_suspendDays', { name: d.display_name }), { placeholder: '7', required: true });
    if (days === null) return;
    const n = Math.min(30, Math.max(1, parseInt(days, 10) || 7));
    const reason = await askText(t('adm_reasonPrompt'), { required: true });
    if (reason === null) return;
    if ((await rpc('suspend_profile_owner', { p_profile: d.id, p_reason: reason, p_days: n })).ok) { toast(t('adm_done')); load(); }
  }
  async function ban() {
    const reason = await askText(t('adm_banPrompt', { name: d.display_name }), { danger: true, required: true, confirm: t('ban') });
    if (reason === null) return;
    if ((await rpc('ban_profile_owner', { p_profile: d.id, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }
  // Spam clean-up: everything this account posted, from all its profiles, in one step.
  async function removeAll() {
    const reason = await askText(t('adm_removeAllPrompt', { name: d.display_name }), { danger: true, required: true, confirm: t('adm_removeAll') });
    if (reason === null) return;
    const r = await rpc('admin_remove_account_content', { p_profile: d.id, p_reason: reason }, t('needUpdate054'));
    if (r.ok) { toast(t('adm_removedAll', { posts: r.data?.posts || 0, comments: r.data?.comments || 0, messages: r.data?.messages || 0 })); load(); }
  }
  async function unban() {
    if (!(await ask(t('adm_unbanConfirm', { name: d.display_name }), { danger: false }))) return;
    if ((await rpc('unban_profile_owner', { p_profile: d.id })).ok) { toast(t('adm_done')); load(); }
  }
  // the ID badge without a request: the owner only, for people
  const noId = (k) => k === 'identity' && d.verified !== k && (staff.role !== 'owner' || d.is_bot || d.is_page);
  async function verify(kind) {
    if (kind === 'identity' && d.verified !== 'identity' && !(await ask(t('adm_idByHand', { name: d.display_name }), { danger: false, confirm: t('adm_idGive') }))) return;
    if ((await rpc('set_verified', { p_profile: d.id, p_kind: kind || null })).ok) { toast(t('saved')); load(); }
  }
  async function role(newRole) {
    const text = newRole ? t('adm_roleConfirm', { name: d.display_name, role: t(`role_${newRole}`) }) : t('adm_roleRemoveConfirm', { name: d.display_name });
    if (!(await ask(text, { danger: !newRole }))) return;
    if ((await rpc('set_staff_role', { p_profile: d.id, p_role: newRole || null })).ok) { toast(t('adm_done')); load(); }
  }
  async function removePost(p) {
    const reason = await askText(t('adm_removePostAsk'), { placeholder: t('adm_reasonShown'), danger: true, confirm: t('adm_remove') });
    if (reason === null) return;
    if ((await rpc('mod_remove_post', { p_post: p.id, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }
  async function showLinked() {
    const r = await rpc('linked_profiles', { p: d.id });
    if (r.ok) setLinked(r.data);
  }
  const assignable = ROLES.filter((r) => r !== 'owner').filter((r) => r !== 'admin' || can('roles.manage_admins'));

  return (
    <div className="admin-panel-backdrop" onClick={onClose}>
      <aside className="admin-panel" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={d.display_name}>
        <div className="admin-panel-cover" style={d.cover_url ? { backgroundImage: `url(${d.cover_url})` } : undefined}>
          <button className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        <div className="admin-panel-body">
          <div className="admin-panel-id">
            <Avatar profile={d} size={76} />
            <div>
              <h3>{d.display_name}</h3>
              <a className="muted small" href={`#/u/${encodeURIComponent(d.username)}`} onClick={onClose}>@{d.username} · {t('viewProfile')}</a>
            </div>
          </div>
          <div className="admin-tags">
            {d.role && <span className="pill">{t(`role_${d.role}`)}</span>}
            {d.verified && <span className="pill">{t(`verified_${d.verified}`)}</span>}
            {d.is_page && <span className="pill">{t('adm_page')}</span>}
            {d.is_bot && <span className="pill">{t('adm_bot')}</span>}
            {d.ban_state && d.ban_state !== 'none' && <span className="pill danger">{t(`adm_state_${d.ban_state}`)}{d.ban_until ? ` · ${t('adm_until', { date: t.date(d.ban_until) })}` : ''}</span>}
            {d.restriction && <span className="pill danger">{t('adm_restricted')}</span>}
          </div>
          {d.bio && <p className="small">{d.bio}</p>}
          <BadgeList badges={d.badges} />

          {stats && <PersonNumbers s={stats} />}
          <div className="admin-mini-stats">
            {[['posts', d.posts], ['comments', d.comments], ['friends', d.friends], ['followers', d.followers],
              ['reports_against', d.reports_against], ['reports_made', d.reports_made]].map(([k, v]) => (
              <div key={k}><strong>{Number(v || 0).toLocaleString()}</strong><span className="muted small">{t(`adm_ps_${k}`)}</span></div>
            ))}
          </div>
          <p className="muted small">
            {d.email && <>{d.email} · </>}
            {t('adm_joined', { date: t.date(d.created_at) })}
            {d.last_sign_in_at && <> · {t('adm_lastSeen', { when: t.ago(d.last_sign_in_at) })}</>}
            {d.ban_reason && d.ban_state !== 'none' && <> · “{d.ban_reason}”</>}
          </p>

          {!isSelf && (can('users.suspend') || can('users.ban')) && (
            <div className="staff-block">
              <h4><Icon name="ban" size={16} /> {t('adm_account')}</h4>
              <div className="row wrap">
                {!d.ban_state || d.ban_state === 'none' ? (
                  <>
                    {can('users.suspend') && <button className="btn small" onClick={suspend}>{t('adm_suspend')}</button>}
                    {can('users.ban') && <button className="btn small danger" onClick={ban}>{t('ban')}</button>}
                  </>
                ) : (
                  <button className="btn small" onClick={unban}>{t('unban')}</button>
                )}
                {can('users.ban') && can('content.remove') && (
                  <button className="btn small danger" onClick={removeAll}>{t('adm_removeAll')}</button>
                )}
              </div>
            </div>
          )}
          {!isSelf && can('users.restrict') && <RestrictTools profile={d} onChanged={load} />}
          {!isSelf && can('notice.send') && <NoticeTool profile={d} />}
          {can('content.boost') && (
            <div className="staff-block">
              <h4><Icon name="zap" size={16} /> {t('adm_reach')}</h4>
              <ReachTool profile={d} onChanged={load} />
            </div>
          )}
          {can('verification.review') && (
            <div className="staff-block">
              <h4><Icon name="verified" size={16} /> {t('adm_verification')}</h4>
              <div className="segmented wrap">
                {['', ...LINK_KINDS.filter((k) => k !== 'government' || staff.role === 'owner' || d.verified === k), 'official', ...((staff.role === 'owner' && d.role) || d.verified === 'staff' ? ['staff'] : []), ...(d.verified === 'person' ? ['person'] : []), 'identity'].map((k) => (
                  <button key={k || 'none'} disabled={noId(k)} title={noId(k) ? t('adm_idAskThem') : undefined} className={(d.verified || '') === k ? 'on' : ''} onClick={() => verify(k)}>
                    {k ? t(`verified_${k}`) : t('adm_notVerified')}
                  </button>
                ))}
              </div>
            </div>
          )}
          {can('badges.manage') && <BadgeTools profile={d} badges={d.badges || []} onChanged={load} />}
          {!isSelf && can('roles.manage') && d.role !== 'owner' && (d.role !== 'admin' || can('roles.manage_admins')) && !d.is_bot && !d.is_page && (
            <div className="staff-block">
              <h4><Icon name="crown" size={16} /> {t('adm_staffRole')}</h4>
              <div className="segmented wrap">
                <button className={!d.role ? 'on' : ''} onClick={() => d.role && role(null)}>{t('adm_noRole')}</button>
                {assignable.map((r) => <button key={r} className={d.role === r ? 'on' : ''} onClick={() => d.role !== r && role(r)}>{t(`role_${r}`)}</button>)}
              </div>
            </div>
          )}
          {(staff.role === 'owner' || staff.role === 'admin') && (
            <div className="staff-block">
              <h4><Icon name="link" size={16} /> {t('adm_linked')}</h4>
              {linked === null ? (
                <button className="btn small" onClick={showLinked}>{t('adm_showLinked')}</button>
              ) : (
                <ul className="small">{linked.map((l) => <li key={l.id}><a href={`#/u/${l.username}`} onClick={onClose}>@{l.username}</a> {l.is_main ? `(${t('adm_mainProfile')})` : ''}</li>)}</ul>
              )}
            </div>
          )}
          {staff.role === 'owner' && !isSelf && !d.is_bot && !d.is_page && <PasswordHelp key={d.id} profile={d} />}
          {staff.role === 'owner' && !isSelf && !d.is_bot && !d.is_page && <ViewAsStart profile={d} />}
          {staff.role === 'owner' && !isSelf && <Investigate profile={d} />}
          {posts.length > 0 && (
            <div className="staff-block">
              <h4><Icon name="page" size={16} /> {t('adm_recentPublicPosts')}</h4>
              {posts.map((p) => (
                <div key={p.id} className="admin-post">
                  <a href={`#/p/${p.id}`} onClick={onClose} className="grow">
                    <span className="clamp2">{p.body || t('photo')}</span>
                    <span className="muted small">{t.ago(p.created_at)} · ❤ {p.likes} · 💬 {p.comments}{p.reports > 0 ? ` · ⚑ ${p.reports}` : ''}</span>
                  </a>
                  <button className="icon-btn" onClick={() => removePost(p)} aria-label={t('adm_remove')}><Icon name="trash" size={18} /></button>
                </div>
              ))}
            </div>
          )}
        </div>
      </aside>
    </div>
  );
}

// Only the owner can start an audited read-only preview. Use the same fresh
// authenticator check as the existing Investigate tool, never swap credentials.
function ViewAsStart({ profile }) {
  const t = useT();
  const [checking, setChecking] = useState(false);

  async function start() {
    const reason = await askText(t('viewAsReason', { name: profile.display_name }), {
      required: true, placeholder: t('viewAsReasonHint'),
    });
    if (reason === null) return;
    if (reason.trim().length < 10) return toast(t('viewAsReasonShort'), 'error');
    if (!(await callFirst())) return;
    const res = await rpc('owner_view_as_start', {
      p_profile: profile.id, p_reason: reason,
    }, t('viewAsNeedMigration'));
    if (res.ok && res.data?.session_id) {
      openView({ session: res.data.session_id, account: res.data.account_id, profile: profile.id, name: profile.display_name });
    }
  }

  return (
    <div className="staff-block">
      <h4><Icon name="eye" size={16} /> {t('viewAsTitle')}</h4>
      <p className="muted small">{t('viewAsExplain')}</p>
      {!checking ? (
        <button className="btn small" type="button" onClick={() => setChecking(true)}>{t('viewAsStart')}</button>
      ) : <OwnerCheck onVerified={start} help="viewAsVerifyHelp" />}
    </div>
  );
}

// ------------------------------------------------------------------ reports

function Reports({ openPerson }) {
  const t = useT();
  const { version, can, staff } = useApp();
  const [open, setOpen] = useKept('reports-open', true);
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('mod_reports', { p_open: open, p_limit: 100 });
    setRows(r.ok ? r.data : []);
  }, [open]);
  useEffect(() => { load(); }, [load, version]);

  async function resolve(r, action) {
    const note = await askText(t(action === 'remove' ? 'adm_removeConfirm' : 'adm_dismissConfirm'), {
      placeholder: t(action === 'remove' ? 'adm_reasonShown' : 'adm_notePlaceholder'), danger: action === 'remove', confirm: t(action === 'remove' ? 'adm_remove' : 'dismiss'),
    });
    if (note === null) return;
    if ((await rpc('resolve_report', { p_report: r.id, p_action: action, p_note: note })).ok) { toast(t('adm_done')); load(); }
  }

  // the owner only: what the report kept goes for good, and the picture of what was removed
  async function forget(r) {
    if (!(await ask(t('adm_reportDeleteAsk'), { confirm: t('delete') }))) return;
    if ((await rpc('delete_report', { p_report: r.id })).ok) { toast(t('adm_reportDeleted')); setRows((list) => list.filter((x) => x.id !== r.id)); }
  }

  return (
    <>
      <Head title={t('adm_tab_reports')} sub={t('adm_privacyNote')}>
        <Seg value={open} onChange={setOpen} options={[[true, t('adm_open')], [false, t('adm_resolved')]]} />
      </Head>
      {rows === null && <ListLoading />}
      {rows?.length === 0 && <div className="card admin-empty"><Icon name="checkCircle" size={28} /><p>{t('nothingToReview')}</p></div>}
      {rows?.map((r) => (
        <section key={r.id} className="card report">
          <p className="small muted">
            <span className="pill">{t(`adm_kind_${r.kind}`)}</span>
            {r.category && <span className="pill">{t(`rcat_${r.category}`)}</span>}
            {t('reportedBy', { user: r.reporter_username || '?', time: t.ago(r.created_at) })}
            {r.reason ? ` · “${r.reason}”` : ''}
          </p>
          <blockquote>
            {r.author_username && (
              <p>
                <button className="link-btn" onClick={() => r.author_id && openPerson(r.author_id)}><strong>{r.author_name}</strong></button>{' '}
                <span className="muted small">@{r.author_username}</span>
                {r.author_open_reports > 1 && <span className="pill danger">{t('adm_moreReports', { n: r.author_open_reports })}</span>}
              </p>
            )}
            {r.reported_body && <p>{r.reported_body}</p>}
            {r.reported_image && <img className="post-img" src={r.reported_image} alt="" />}
            {!r.still_exists && <p className="muted small">{t('adm_alreadyGone')}</p>}
            {r.kind === 'post' && r.still_exists && <a className="small" href={`#/p/${r.post_id}`}>{t('adm_openPost')}</a>}
          </blockquote>
          {open && can('reports.resolve') && (
            <div className="row">
              {r.still_exists && can('content.remove') && (
                <button className="btn small danger" onClick={() => resolve(r, 'remove')}><Icon name="trash" size={15} /> {t('adm_removeAndClose')}</button>
              )}
              <button className="btn small" onClick={() => resolve(r, 'dismiss')}>{t('dismiss')}</button>
            </div>
          )}
          {!open && r.resolution && <p className="muted small">{t('adm_resolution', { what: r.resolution, when: t.ago(r.resolved_at) })}</p>}
          {!open && staff.role === 'owner' && (
            <div className="row"><button className="btn small danger" onClick={() => forget(r)}><Icon name="trash" size={15} /> {t('adm_reportDelete')}</button></div>
          )}
        </section>
      ))}
    </>
  );
}

// ------------------------------------------------------------------ content

function Content({ openPerson }) {
  const t = useT();
  const { can } = useApp();
  const [kind, setKind] = useKept('content-kind', 'posts');
  const [q, setQ] = useKept('content-q', '');
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc(kind === 'posts' ? 'admin_posts' : 'admin_comments', { p_query: q.trim(), p_author: null, p_limit: 50, p_offset: 0 }, t('needUpdate010'));
    let list = r.ok ? r.data : [];
    if (kind !== 'posts' && list.length) {
      // the photos of comments (update 128)
      const { data } = await supabase.from('comments').select('id, image_url').in('id', list.map((c) => c.id)).not('image_url', 'is', null);
      const photo = Object.fromEntries((data || []).map((c) => [c.id, c.image_url]));
      list = list.map((c) => ({ ...c, image_url: photo[c.id] || null }));
    }
    setRows(list);
  }, [kind, q, t]);
  useEffect(() => {
    const id = setTimeout(load, 300);
    return () => clearTimeout(id);
  }, [load]);

  async function remove(item) {
    const reason = await askText(t(kind === 'posts' ? 'adm_removePostAsk' : 'adm_removeCommentAsk'), { placeholder: t('adm_reasonShown'), danger: true, confirm: t('adm_remove') });
    if (reason === null) return;
    const ok = kind === 'posts'
      ? (await rpc('mod_remove_post', { p_post: item.id, p_reason: reason })).ok
      : (await rpc('mod_remove_comment', { p_comment: item.id, p_reason: reason })).ok;
    if (ok) { toast(t('adm_done')); setRows((list) => list.filter((x) => x.id !== item.id)); }
  }
  async function boost(item, v) {
    if ((await rpc('set_post_boost', { p_post: item.id, p_boost: v })).ok) {
      toast(t('saved'));
      setRows((list) => list.map((x) => (x.id === item.id ? { ...x, boost: v } : x)));
    }
  }

  return (
    <>
      <Head title={t('adm_tab_content')} sub={t('adm_contentSub')}>
        <Seg value={kind} onChange={(k) => { setRows(null); setKind(k); }} options={[['posts', t('adm_posts')], ['comments', t('adm_comments')]]} />
      </Head>
      <div className="admin-search">
        <Icon name="search" size={18} />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('adm_searchContent')} />
      </div>
      <section className="card admin-list">
        {rows === null && <ListLoading />}
        {rows?.length === 0 && <p className="muted small">{t('adm_nothingFound')}</p>}
        {rows?.map((p) => (
          <div key={p.id} className="admin-item">
            <button className="avatar-btn" onClick={() => openPerson(p.author_id)}>
              <Avatar profile={{ display_name: p.author_name, avatar_url: p.author_avatar }} size={36} />
            </button>
            <div className="grow">
              <div className="small">
                <button className="link-btn" onClick={() => openPerson(p.author_id)}><strong>{p.author_name}</strong></button>
                <span className="muted"> @{p.author_username} · {t.ago(p.created_at)}{p.community_name ? ` · ${p.community_name}` : ''}</span>
              </div>
              <a className="admin-item-body" href={`#/p/${kind === 'posts' ? p.id : p.post_id}`}>
                {p.body && <span className="clamp3">{p.body}</span>}
                {p.image_url && <img src={p.image_url} alt="" loading="lazy" />}
              </a>
              {kind === 'posts' && (
                <div className="muted small row wrap">
                  <span>❤ {p.likes}</span><span>💬 {p.comments}</span>
                  {p.reports > 0 && <span className="error">⚑ {t('adm_reportsN', { n: p.reports })}</span>}
                  {can('content.boost') && (
                    <label className="staff-inline">{t('adm_boost')}{' '}
                      <select value={String(p.boost)} onChange={(e) => boost(p, Number(e.target.value))}>
                        {[0, 0.1, 0.5, 1, 2, 3].map((v) => <option key={v} value={String(v)}>{t(`reach_${String(v).replace('.', '')}`)}</option>)}
                        {![0, 0.1, 0.5, 1, 2, 3].includes(p.boost) && <option value={String(p.boost)}>{p.boost}</option>}
                      </select>
                    </label>
                  )}
                </div>
              )}
            </div>
            <button className="icon-btn" onClick={() => remove(p)} aria-label={t('adm_remove')} title={t('adm_remove')}><Icon name="trash" size={18} /></button>
          </div>
        ))}
      </section>
    </>
  );
}

// ------------------------------------------------------------------ groups

function Groups() {
  const t = useT();
  const { staff } = useApp();
  const [q, setQ] = useKept('groups-q', '');
  const [rows, setRows] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('admin_groups', { p_query: q.trim(), p_limit: 100 }, t('needUpdate010'));
    setRows(r.ok ? r.data : []);
  }, [q, t]);
  useEffect(() => {
    const id = setTimeout(load, 300);
    return () => clearTimeout(id);
  }, [load]);
  const canDelete = staff.role === 'owner' || staff.role === 'admin';
  const [editing, setEditing] = useState(null);

  async function remove(g) {
    const reason = await askText(t('adm_deleteGroupAsk', { name: g.name }), { placeholder: t('adm_notePlaceholder'), danger: true, confirm: t('delete') });
    if (reason === null) return;
    if ((await rpc('admin_delete_group', { p_group: g.id, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }

  return (
    <>
      <Head title={t('adm_tab_groups')} sub={t('adm_groupsSub')} />
      <div className="admin-search">
        <Icon name="search" size={18} />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('adm_searchGroups')} />
      </div>
      <section className="card admin-list">
        {rows === null && <ListLoading />}
        {rows?.length === 0 && <p className="muted small">{t('adm_nothingFound')}</p>}
        {rows?.map((g) => (editing === g.id ? <OwnerEditGroup key={g.id} group={g} onDone={(saved) => { setEditing(null); if (saved) load(); }} /> :
          <div key={g.id} className="admin-item">
            <span className="group-thumb" style={g.cover_url ? { backgroundImage: `url(${g.cover_url})` } : undefined}>{!g.cover_url && g.name[0]}</span>
            <a className="grow" href={`#/g/${g.slug}`}>
              <strong>{g.name}</strong> {g.privacy === 'private' && <Icon name="lock" size={13} />}
              <span className="muted small block">
                {t('adm_groupStats', { members: g.members, posts: g.posts })} · {t.ago(g.created_at)}{g.creator_username ? ` · @${g.creator_username}` : ''}
              </span>
            </a>
            {staff.role === 'owner' && <button className="icon-btn" onClick={() => setEditing(g.id)} aria-label={t('edit')} title={t('edit')}><Icon name="pen" size={18} /></button>}
            {canDelete && <button className="icon-btn" onClick={() => remove(g)} aria-label={t('delete')} title={t('delete')}><Icon name="trash" size={18} /></button>}
          </div>
        ))}
      </section>
    </>
  );
}

// ------------------------------------------------------------------ announcement

// The app's rules (limits against spam, sign-ups; migration 066). Staff can look;
// only the owner can change them, and the database checks the range and logs it.
function Rules() {
  const t = useT();
  const { can } = useApp();
  const owner = can('platform.config');
  const [rules, setRules] = useState(null);
  const [draft, setDraft] = useState({});
  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('admin_rules');
    if (error) { setRules([]); return showError(error); }
    setRules(data);
  }, []);
  useEffect(() => { load(); }, [load]);

  async function save(r, value) {
    const { error } = await supabase.rpc('admin_set_rule', { p_key: r.key, p_value: value });
    if (error) return showError(error, /out_of_range/.test(error.message) ? t('adm_ruleRange', { min: r.min_value, max: r.max_value }) : null);
    toast(t('saved'));
    setDraft((d) => ({ ...d, [r.key]: undefined }));
    load();
  }

  const groups = useMemo(() => {
    const m = new Map();
    for (const r of rules || []) { if (!m.has(r.grp)) m.set(r.grp, []); m.get(r.grp).push(r); }
    return [...m.entries()];
  }, [rules]);

  return (
    <>
      <Head title={t('adm_tab_rules')} sub={owner ? t('adm_rulesSub') : t('adm_rulesOwnerOnly')} />
      {rules === null && <ListLoading />}
      {groups.map(([grp, list]) => (
        <section key={grp} className="card form">
          <h3>{grp}</h3>
          {list.map((r) => {
            const onOff = r.min_value === 0 && r.max_value === 1;
            const v = draft[r.key] ?? String(r.value);
            const n = Number(v);
            const ok = v !== '' && Number.isInteger(n) && n >= r.min_value && n <= r.max_value;
            return (
              <div key={r.key} className="rule-row">
                <div className="grow">
                  <strong>{r.label}</strong>
                  {r.help && <span className="muted small block">{r.help}</span>}
                  {r.value !== r.def && <span className="small block">{t('adm_ruleDefault', { n: r.def })}</span>}
                </div>
                {onOff ? (
                  <input type="checkbox" checked={r.value === 1} disabled={!owner} aria-label={r.label}
                    onChange={(e) => save(r, e.target.checked ? 1 : 0)} />
                ) : (
                  <div className="row">
                    <input type="number" min={r.min_value} max={r.max_value} value={v} disabled={!owner} aria-label={r.label}
                      style={{ width: '6em' }} onChange={(e) => setDraft((d) => ({ ...d, [r.key]: e.target.value }))} />
                    {owner && v !== String(r.value) && <button className="btn primary" disabled={!ok} onClick={() => save(r, n)}>{t('save')}</button>}
                  </div>
                )}
              </div>
            );
          })}
        </section>
      ))}
      {owner && rules !== null && <ReservedWords />}
    </>
  );
}

// Usernames nobody can take (155): the owner's list; the database checks every new username against it.
function ReservedWords() {
  const t = useT();
  const [words, setWords] = useState([]);
  const [typed, setTyped] = useState('');
  const [anywhere, setAnywhere] = useState(false);
  const load = useCallback(() => supabase.rpc('reserved_words').then(({ data, error }) => (error ? showError(error) : setWords(data))), []);
  useEffect(() => { load(); }, [load]);
  async function change(word, on, any = false) {
    if (!on && !(await ask(t('rw_offAsk', { word }), { danger: false, confirm: t('rw_off') }))) return;
    const { error } = await supabase.rpc('set_reserved_word', { p_word: word, p_on: on, p_anywhere: any });
    if (error) return showError(error);
    if (on) { setTyped(''); setAnywhere(false); }
    load();
  }
  const used = [...new Set(words.flatMap((w) => w.used_by))];
  const fresh = typed.length >= 2 && !words.some((w) => w.word === typed);
  return (
    <section className="card form">
      <h3>{t('rw_title')}</h3>
      <p className="muted small">{t('rw_sub')}</p>
      {used.length > 0 && <p><strong>{t('rw_used')}:</strong> {used.map((u, n) => <span key={u}>{n > 0 && ', '}<a href={`#/u/${u}`}>@{u}</a></span>)}<span className="muted small block">{t('rw_usedSub')}</span></p>}
      <form className="row" onSubmit={(e) => { e.preventDefault(); if (fresh) change(typed, true, anywhere && typed.length >= 4); }}>
        <input className="grow" value={typed} placeholder={t('rw_find')} aria-label={t('rw_find')} maxLength={20} onChange={(e) => setTyped(e.target.value.toLowerCase().replace(/[^a-z0-9]/g, ''))} />
        {fresh && <button className="btn primary">{t('rw_add')}</button>}
      </form>
      {fresh && typed.length >= 4 && <label className="row"><input type="checkbox" checked={anywhere} onChange={(e) => setAnywhere(e.target.checked)} /> {t('rw_anywhere', { word: typed })}</label>}
      <div className="row wrap">
        {words.filter((w) => w.word.includes(typed)).map((w) => <button key={w.word} type="button" className="chip" onClick={() => change(w.word, false)}>{w.anywhere ? `…${w.word}…` : w.word}</button>)}
      </div>
    </section>
  );
}

function Announcement() {
  const t = useT();
  const { can, staff } = useApp();
  return (
    <>
      <Head title={t('adm_tab_announce')} sub={t('adm_announceTabSub')} />
      {(staff.role === 'owner' || staff.role === 'admin') && <Broadcast />}
      {can('platform.config') && <Banner />}
    </>
  );
}

// A message to everyone: it goes to their notifications and to their phones.
function Broadcast() {
  const t = useT();
  const [form, setForm] = useState({ title: '', body: '', link: '' });
  const [sent, setSent] = useState(null);
  const [busy, setBusy] = useState(false);
  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('admin_broadcasts', { p_limit: 10 });
    setSent(error ? [] : data);
  }, []);
  useEffect(() => { load(); }, [load]);

  async function send() {
    if (!(await ask(t('adm_bcConfirm'), { danger: false, confirm: t('adm_bcSend') }))) return;
    setBusy(true);
    const { data, error } = await supabase.rpc('send_broadcast', { p_title: form.title, p_body: form.body, p_link: form.link });
    setBusy(false);
    if (error) {
      const msg = /broadcast_too_soon/.test(error.message) ? t('adm_bcTooSoon')
        : /Could not find the function|schema cache/.test(error.message) ? t('needUpdate011') : null;
      return showError(error, msg);
    }
    toast(t('adm_bcSent', { n: data }));
    setForm({ title: '', body: '', link: '' });
    load();
  }

  return (
    <section className="card form">
      <h3><Icon name="send" size={18} /> {t('adm_bcTitle')}</h3>
      <p className="muted small">{t('adm_bcHelp')}</p>
      <label>{t('adm_bcHeading')}
        <input value={form.title} maxLength={80} onChange={(e) => setForm({ ...form, title: e.target.value })} placeholder={t('adm_bcHeadingPh')} />
      </label>
      <label>{t('adm_announceText')} <span className="muted small">{form.body.length}/500</span>
        <textarea rows={4} maxLength={500} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} placeholder={t('adm_bcBodyPh')} />
      </label>
      <label>{t('adm_announceLink')}
        <input value={form.link} onChange={(e) => setForm({ ...form, link: e.target.value })} placeholder="https://" />
      </label>
      <FromPorchPreview title={form.title} body={form.body} link={form.link} />
      <div className="row">
        <button className="btn primary" disabled={busy || !form.title.trim() || !form.body.trim()} onClick={send}>
          <Icon name="send" size={15} /> {t('adm_bcSend')}
        </button>
      </div>
      {sent?.length > 0 && (
        <div className="staff-block">
          <h4>{t('adm_bcHistory')}</h4>
          {sent.map((b) => (
            <div key={b.id} className="admin-post">
              <div className="grow">
                <strong className="small">{b.title}</strong>
                <span className="clamp2 small">{b.body}</span>
                <span className="muted small">
                  {t.ago(b.created_at)}{b.sent_by_username ? ` · @${b.sent_by_username}` : ''} · {t('adm_bcStats', { n: b.recipients, read: b.read_count })}
                </span>
              </div>
            </div>
          ))}
        </div>
      )}
    </section>
  );
}

// The banner at the top of the app (owner only).
function Banner() {
  const t = useT();
  const [form, setForm] = useState({ body: '', link: '', tone: 'info' });
  const [current, setCurrent] = useState(undefined);
  const [busy, setBusy] = useState(false);
  const load = useCallback(async () => {
    const { data, error } = await supabase.from('site_announcement').select('body, link, tone, updated_at').maybeSingle();
    if (error) return setCurrent(null);
    setCurrent(data);
    if (data) setForm({ body: data.body, link: data.link || '', tone: data.tone });
  }, []);
  useEffect(() => { load(); }, [load]);

  async function save(clear) {
    setBusy(true);
    const r = await rpc('set_announcement', { p_body: clear ? '' : form.body, p_link: form.link, p_tone: form.tone }, t('needUpdate010'));
    setBusy(false);
    if (r.ok) { toast(clear ? t('adm_announceCleared') : t('adm_announceLive')); if (clear) setForm({ body: '', link: '', tone: 'info' }); load(); }
  }

  return (
    <>
      <section className="card form">
        <h3><Icon name="bell" size={18} /> {t('adm_bannerTitle')}</h3>
        <p className="muted small">{t('adm_announceSub')}</p>
        <label>{t('adm_announceText')}
          <textarea rows={3} maxLength={300} value={form.body} onChange={(e) => setForm({ ...form, body: e.target.value })} placeholder={t('adm_announcePlaceholder')} />
        </label>
        <label>{t('adm_announceLink')}
          <input value={form.link} onChange={(e) => setForm({ ...form, link: e.target.value })} placeholder="https://" />
        </label>
        <Seg value={form.tone} onChange={(tone) => setForm({ ...form, tone })}
          options={[['info', t('adm_tone_info')], ['warning', t('adm_tone_warning')], ['celebrate', t('adm_tone_celebrate')]]} />
        {form.body.trim() && (
          <>
            <span className="muted small">{t('adm_preview')}</span>
            <AnnouncementBar a={{ body: form.body, link: form.link, tone: form.tone }} />
          </>
        )}
        <div className="row">
          <button className="btn primary" disabled={busy || !form.body.trim()} onClick={() => save(false)}>{t('adm_announcePublish')}</button>
          {current && <button className="btn" disabled={busy} onClick={() => save(true)}>{t('adm_announceClear')}</button>}
        </div>
        {current && <p className="muted small">{t('adm_announceNow', { when: t.ago(current.updated_at) })}</p>}
      </section>
    </>
  );
}

// ------------------------------------------------------------------ verification

function Verification() {
  const t = useT();
  const [part, setPart] = useKept('verify-part', 'requests');
  return (
    <>
      <Head title={t('adm_tab_verification')} sub={t(part === 'badges' ? 'adm_recheckSub' : 'adm_verifySub')} />
      <div className="segmented">
        <button className={part === 'requests' ? 'on' : ''} onClick={() => setPart('requests')}>{t('verificationRequests')}</button>
        <button className={part === 'badges' ? 'on' : ''} onClick={() => setPart('badges')}>{t('adm_recheck')}</button>
      </div>
      {part === 'badges' ? <Recheck /> : <Requests />}
    </>
  );
}

function Requests() {
  const t = useT();
  const { version, staff, can } = useApp();
  const [rows, setRows] = useState(null);
  const owner = staff.role === 'owner';
  const load = useCallback(async () => {
    const r = await rpc('verification_queue');
    setRows(r.ok ? r.data : []);
  }, []);
  useEffect(() => { load(); }, [load, version]);
  useEffect(() => { if (owner) deleteLeftoverIds().catch(() => {}); }, [owner]);

  async function review(r, approve) {
    let reason = '';
    if (!approve) {
      reason = await askText(t('adm_declineReason'), { danger: true, confirm: t('declineRequest') });
      if (reason === null) return;
    }
    if ((await rpc('review_verification', { p_request: r.id, p_approve: approve, p_reason: reason })).ok) { toast(t('adm_done')); load(); }
  }

  // Talk to them before deciding: opens a chat, like Message on their profile.
  async function message(r) {
    const { data, error } = await supabase.rpc('start_direct_chat', { p_other: r.profile_id });
    if (error) return showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    window.location.hash = `#/c/${data}`;
  }

  return (
    <>
      {rows === null && <ListLoading />}
      {rows?.length === 0 && <div className="card admin-empty"><Icon name="checkCircle" size={28} /><p>{t('nothingToReview')}</p></div>}
      {rows?.map((r) => (
        <section key={r.id} className="card report">
          <div className="row">
            <a href={`#/u/${r.username}`}><Avatar profile={r} size={44} /></a>
            <div className="grow">
              <a href={`#/u/${r.username}`}><strong>{r.display_name}</strong></a> <span className="muted small">@{r.username}</span>
              <div className="muted small">
                {t(`adm_wants_${r.kind}`)} · {t.ago(r.created_at)} · {t('adm_verifyStats', { followers: r.followers, posts: r.posts })}
                {r.previous_declines > 0 && <> · {t('adm_prevDeclines', { n: r.previous_declines })}</>}
              </div>
            </div>
          </div>
          {r.kind === 'person' && <p className="small muted">{t('adm_oldRequest')}</p>}
          {r.note && <blockquote>{r.note}</blockquote>}
          {r.link && <p className="small"><a href={r.link} target="_blank" rel="noreferrer noopener">{r.link}</a></p>}
          {r.is_mine && !owner ? (
            <p className="muted small">{t('adm_ownRequest')}</p>
          ) : r.kind === 'identity' ? (
            owner ? <IdCheck request={r} onDone={load} /> : <p className="muted small">{t('adm_idOwnerOnly')}</p>
          ) : r.kind === 'government' && !owner ? (
            <p className="muted small">{t('adm_govOwnerOnly')}</p>
          ) : (
            <div className="row wrap">
              <button className="btn small primary" onClick={() => review(r, true)}><Icon name="check" size={15} /> {t('adm_approve')}</button>
              {!r.is_mine && !r.is_page && <button className="btn small" onClick={() => message(r)}><Icon name="chat" size={15} /> {t('message')}</button>}
              <button className="btn small" onClick={() => review(r, false)}>{t('declineRequest')}</button>
              {!r.is_mine && can('notice.send') && <NoticeTool badge profile={{ id: r.profile_id, username: r.username }} />}
            </div>
          )}
        </section>
      ))}
    </>
  );
}

/** The owner looks at an ID: a code first, then the pictures, then a decision. The pictures are deleted before the decision is saved. */
function IdCheck({ request: r, onDone }) {
  const t = useT();
  const [stage, setStage] = useState('closed');   // closed, code, open
  const [pictures, setPictures] = useState([]);
  const [busy, setBusy] = useState(false);
  const urls = useRef([]);
  useEffect(() => () => urls.current.forEach((u) => URL.revokeObjectURL(u)), []);

  async function open() {
    setBusy(true);
    try {
      const got = await openIds(r.id);
      urls.current.push(...got.map((p) => p.url));
      setPictures(got);
      setStage('open');
    } catch (error) {
      if (/recent_verification_required/.test(error.message)) setStage('code');
      else showError(error);
    }
    setBusy(false);
  }
  async function decide(approve) {
    let reason = '';
    if (!approve) {
      reason = await askText(t('adm_declineReason'), { danger: true, confirm: t('declineRequest') });
      if (reason === null) return;
    } else if (!(await ask(t('adm_idApproveAsk', { name: r.display_name }), { danger: false, confirm: t('adm_giveId') }))) return;
    setBusy(true);
    try {
      await deleteIds(pictures.map((p) => p.path));
      const { error } = await supabase.rpc('review_verification', { p_request: r.id, p_approve: approve, p_reason: reason });
      if (error) throw error;
      toast(t('adm_done'));
      onDone();
    } catch (error) {
      showError(error);
      if (/id_not_deleted|id_not_opened/.test(error.message)) setStage('code');   // the ten minutes are over
    }
    setBusy(false);
  }

  if (stage === 'code') return <OwnerCheck help="adm_idCodeHelp" onVerified={open} />;
  if (stage === 'closed') return (
    <>
      <p className="small muted">{t('adm_idLogged')}</p>
      <button className="btn small primary" disabled={busy} onClick={open}><Icon name="eye" size={15} /> {t('adm_idOpen')}</button>
    </>
  );
  return (
    <>
      <div className="id-look">
        {pictures.map((p, i) => <a key={p.path} href={p.url} target="_blank" rel="noreferrer"><img src={p.url} alt={t(i ? 'idBack' : 'idFront')} /></a>)}
        {pictures.length === 0 && <p className="small error">{t('adm_idMissing')}</p>}
      </div>
      <p className="small muted">{t('adm_idCheckHint', { name: r.display_name })}</p>
      <div className="row wrap">
        <button className="btn small primary" disabled={busy} onClick={() => decide(true)}><Icon name="check" size={15} /> {t('adm_giveId')}</button>
        <button className="btn small" disabled={busy} onClick={() => decide(false)}>{t('declineRequest')}</button>
      </div>
    </>
  );
}

/** Everyone who has a badge: keep it or remove it. Ones not looked at yet come first. */
function Recheck() {
  const t = useT();
  const { staff } = useApp();
  const [rows, setRows] = useState(null);
  const [show, setShow] = useKept('verify-who', 'all');
  const [busy, setBusy] = useState(null);
  const load = useCallback(async () => {
    const r = await rpc('verified_list');
    setRows(r.ok ? r.data : []);
  }, []);
  useEffect(() => { load(); }, [load]);

  async function decide(p, keep) {
    let reason = '';
    if (!keep) {
      reason = await askText(t('adm_recheckReason', { name: p.display_name }), { danger: true, confirm: t('adm_recheckRemove') });
      if (reason === null) return;
    }
    setBusy(p.id);
    if ((await rpc('recheck_verified', { p_profile: p.id, p_keep: keep, p_reason: reason })).ok) {
      setRows((all) => keep ? all.map((x) => (x.id === p.id ? { ...x, checked_at: new Date().toISOString(), old_name: null } : x)) : all.filter((x) => x.id !== p.id));
      toast(t(keep ? 'adm_recheckKept' : 'adm_recheckRemoved'));
    }
    setBusy(null);
  }

  if (rows === null) return <ListLoading />;
  const todo = rows.filter((p) => !p.checked_at);
  const list = show === 'all' ? rows : todo;
  return (
    <>
      <div className="row recheck-top">
        <p className="small muted grow">{t(todo.length ? 'adm_recheckCount' : 'adm_recheckCountAll', { n: todo.length, all: rows.length })}</p>
        {(todo.length > 0 || show !== 'all') && <button className="link small" onClick={() => setShow(show === 'all' ? 'todo' : 'all')}>{t(show === 'all' ? 'adm_recheckTodo' : 'adm_recheckAll')}</button>}
      </div>
      {list.length === 0 && <div className="card admin-empty"><Icon name="checkCircle" size={28} /><p>{t(show === 'all' ? 'adm_recheckNone' : 'adm_recheckDone')}</p></div>}
      {list.map((p) => (
        <section key={p.id} className="card report">
          <div className="row">
            <a href={`#/u/${p.username}`}><Avatar profile={p} size={44} /></a>
            <div className="grow">
              <a href={`#/u/${p.username}`}><strong>{p.display_name}</strong></a> <NameBadges profile={p} /> <span className="muted small">@{p.username}</span>
              <div className="muted small">{p.verified === 'person' ? t('adm_oldBadge') : t(`verified_${p.verified}`)} · {t('adm_verifyStats', { followers: p.followers, posts: p.posts })}</div>
            </div>
          </div>
          {p.old_name && <p className="small error">{t('adm_recheckRenamed', { name: p.old_name })}</p>}
          {p.note && <blockquote>{p.note}</blockquote>}
          {p.link && <p className="small"><a href={p.link} target="_blank" rel="noreferrer noopener">{p.link}</a></p>}
          {!p.note && !p.link && p.verified !== 'identity' && <p className="small muted">{t('adm_recheckNoRequest')}</p>}
          {p.is_mine && staff.role !== 'owner' ? <p className="muted small">{t('adm_ownBadge')}</p> : (
            <div className="row wrap">
              {p.checked_at ? <span className="small muted grow">{t('adm_recheckChecked', { ago: t.ago(p.checked_at) })}</span>
                : <button className="btn small primary" disabled={busy === p.id} onClick={() => decide(p, true)}><Icon name="check" size={15} /> {t('adm_recheckKeep')}</button>}
              <button className="btn small danger" disabled={busy === p.id} onClick={() => decide(p, false)}>{t('adm_recheckRemove')}</button>
            </div>
          )}
        </section>
      ))}
    </>
  );
}

// ------------------------------------------------------------------ staff

const ROLES = ['owner', 'admin', 'safety', 'moderator', 'verifier', 'community', 'bots', 'support'];
// What the owner can give one person or take away (the same list is in the database, migration 146).
const POWERS = ['reports.view', 'reports.resolve', 'content.remove', 'users.restrict', 'notice.send', 'problems.handle', 'users.suspend', 'users.ban', 'verification.review', 'badges.manage', 'content.boost', 'bots.review', 'announce.send'];
// Only with the admin role.
const ADMIN_POWERS = ['users.email', 'audit.view', 'roles.manage'];

function Powers({ person, onSaved }) {
  const t = useT();
  const [on, setOn] = useState(() => new Set(person.permissions));
  const [busy, setBusy] = useState(false);
  const same = (list) => on.size === list.length && list.every((x) => on.has(x));
  const flip = (key) => setOn((old) => { const next = new Set(old); if (!next.delete(key)) next.add(key); return next; });
  async function save() {
    setBusy(true);
    const r = await rpc('set_staff_powers', { p_profile: person.profile_id, p_powers: same(person.usual) ? null : [...on] });
    setBusy(false);
    if (r.ok) { toast(t('adm_powersSaved')); onSaved(); }
  }
  return (
    <div className="staff-powers">
      <p className="muted small">{t('adm_powersNote')}</p>
      {[...POWERS, ...(person.role === 'admin' ? ADMIN_POWERS : [])].map((key) => (
        <label key={key}><input type="checkbox" checked={on.has(key)} disabled={busy} onChange={() => flip(key)} /> {t(`power_${key}`)}</label>
      ))}
      <div className="row wrap">
        <button type="button" className="btn small" disabled={busy || same(person.usual)} onClick={() => setOn(new Set(person.usual))}>{t('adm_powersUsual')}</button>
        <button type="button" className="btn small primary" disabled={busy || same(person.permissions)} onClick={save}>{t('save')}</button>
      </div>
    </div>
  );
}

function Staff({ openPerson }) {
  const t = useT();
  const { can, staff } = useApp();
  const [rows, setRows] = useState(null);
  const [username, setUsername] = useState('');
  const [role, setRole] = useState('moderator');
  const [open, setOpen] = useState(null); // whose powers the owner is choosing
  const load = useCallback(async () => {
    const r = await rpc('staff_team');
    setRows(r.ok ? r.data : []);
  }, []);
  useEffect(() => { load(); }, [load]);
  const assignable = ROLES.filter((r) => r !== 'owner' && (r !== 'admin' || can('roles.manage_admins')));

  async function add(e) {
    e.preventDefault();
    const name = username.trim().replace(/^@/, '').toLowerCase();
    const { data: p } = await supabase.from('profiles').select('id, display_name').eq('username', name).maybeSingle();
    if (!p) return toast(t('noUser'), 'error');
    if (!(await ask(t('adm_roleConfirm', { name: p.display_name, role: t(`role_${role}`) }), { danger: false }))) return;
    if ((await rpc('set_staff_role', { p_profile: p.id, p_role: role })).ok) { toast(t('adm_done')); setUsername(''); load(); }
  }

  return (
    <>
      <Head title={t('adm_tab_staff')} sub={t('adm_rolesHelp')} />
      <details className="role-help"><summary>{t('adm_whichRole')}</summary>
      <div className="role-cards">
        {ROLES.map((r) => (
          <div key={r} className="card role-card">
            <strong>{t(`role_${r}`)}</strong>
            <span className="muted small">{t(`role_${r}_help`)}</span>
          </div>
        ))}
      </div>
      </details>
      <section className="card admin-list">
        {rows === null && <ListLoading />}
        {rows?.map((s) => (
          <div key={s.profile_id}>
          <PersonLine p={{ ...s, id: s.profile_id }} onOpen={openPerson}>
            <span className="muted small block">
              {t(`role_${s.role}`)}{s.custom ? ` (${t('adm_powersOwn')})` : ''} · {t.ago(s.granted_at)}{s.granted_by_username ? ` · ${t('adm_grantedBy', { user: s.granted_by_username })}` : ''}
            </span>
          </PersonLine>
          {staff.role === 'owner' && s.role !== 'owner' && (
            <button type="button" className="btn small staff-powers-btn" aria-expanded={open === s.profile_id} onClick={() => setOpen(open === s.profile_id ? null : s.profile_id)}>{t('adm_powers')}</button>
          )}
          {open === s.profile_id && <Powers person={s} onSaved={() => { setOpen(null); load(); }} />}
          </div>
        ))}
      </section>
      {can('roles.manage') && (
        <section className="card">
          <h3>{t('adm_addStaff')}</h3>
          <form className="row wrap" onSubmit={add}>
            <input value={username} onChange={(e) => setUsername(e.target.value)} placeholder={t('adm_usernamePlaceholder')} required style={{ flex: 1, minWidth: 180 }} />
            <select value={role} onChange={(e) => setRole(e.target.value)}>
              {assignable.map((r) => <option key={r} value={r}>{t(`role_${r}`)}</option>)}
            </select>
            <button className="btn primary">{t('adm_addStaff')}</button>
          </form>
          <p className="muted small">{t('adm_tapPerson')}</p>
        </section>
      )}
      {staff.role === 'owner' && <p className="muted small">{t('adm_ownerNote')}</p>}
    </>
  );
}

// ------------------------------------------------------------------ bots

// ------------------------------------------------------------------ audit log

/** An action in plain words ("Banned @name"); a new kind of action without words yet shows its own name. */
function auditWords(t, r, who) {
  const key = `act_${r.action}`;
  let words = t(key, { who: '{who}' });
  if (words === key) words = r.action.startsWith('report.') ? t('act_other', { who: '{who}' }) : r.action.replace(/[._]/g, ' ');
  const [before, after] = words.split('{who}');
  return <span>{before}{after !== undefined && <strong>{who(r.target_profile) || t('adm_someone')}</strong>}{after}</span>;
}

// For the owner: turn a line back, and read a message that was sent as Porch.
function OwnerOnLine({ r, done }) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  const [words, setWords] = useState(null);
  const notice = r.action === 'notice.sent' ? r.details?.notice_id : null;
  async function undo() {
    const what = /^content\.|^report\./.test(r.action) ? 'undo_back' : r.action === 'verification.removed' ? 'undo_badge' : 'undo_before';
    if (!(await ask(t(what), { confirm: t('undo_do') }))) return;
    setBusy(true);
    const ok = await rpc('owner_undo', { p_id: r.id });
    setBusy(false);
    if (ok.ok) { toast(t('undo_done')); done(); }
  }
  return (
    <>
      {notice && words === null && <button className="btn small" onClick={async () => { const x = await rpc('owner_notice_text', { p_notice: notice }); if (x.ok) setWords(x.data || t('undo_noticeGone')); }}>{t('undo_read')}</button>}
      {words !== null && <span className="block prob-words">{words}</span>}
      {canUndo(r) && <button className="btn small" disabled={busy} onClick={undo}>{t('undo_do')}</button>}
    </>
  );
}

function Audit({ actor }) {
  const t = useT();
  const owner = useApp().staff.role === 'owner';
  const [round, setRound] = useState(0);
  const [rows, setRows] = useState(null);
  const [names, setNames] = useState({});
  const [q, setQ] = useKept('audit-q', '');
  const [group, setGroup] = useKept('audit-group', 'all');
  useEffect(() => {
    (async () => {
      let ask = supabase
        .from('audit_log')
        .select('id, created_at, actor_profile, actor_role, action, target_profile, details, result, undone_at');
      if (actor) ask = ask.eq('actor_id', actor);
      const { data, error } = await ask
        .order('created_at', { ascending: false })
        .limit(300);
      if (error) showError(error);
      const list = data || [];
      const ids = [...new Set(list.flatMap((r) => [r.actor_profile, r.target_profile]).filter(Boolean))];
      if (ids.length) {
        const { data: ps } = await supabase.from('profiles').select('id, username').in('id', ids);
        setNames(Object.fromEntries((ps || []).map((p) => [p.id, p.username])));
      }
      setRows(list);
    })();
  }, [actor, round]);
  const who = (id) => (id ? (names[id] ? `@${names[id]}` : t('adm_deletedProfile')) : '');
  const shown = useMemo(() => {
    const s = q.trim().toLowerCase();
    if (!rows) return rows;
    const list = group === 'all' ? rows : rows.filter((r) => auditGroup(r.action) === group);
    return auditFold(!s ? list : list.filter((r) => `${t(`act_${r.action}`)} ${r.action} ${who(r.actor_profile)} ${who(r.target_profile)} ${JSON.stringify(r.details || {})}`.toLowerCase().includes(s)));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [rows, q, group, names]);
  return (
    <>
      {!actor && <Head title={t('adm_tab_audit')} sub={t('adm_auditHelp')} />}
      <div className="admin-search">
        <Icon name="search" size={18} />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('adm_searchAudit')} />
      </div>
      <AuditFilter value={group} onChange={setGroup} rows={rows} />
      <section className="card admin-list">
        {shown === null && <ListLoading />}
        {shown?.length === 0 && <p className="muted small">{t('adm_auditEmpty')}</p>}
        {shown?.map((r) => (
          <div key={r.id} className="audit-item">
            <span className={`audit-dot ${r.result !== 'ok' ? 'bad' : ''}`} />
            <div className="grow small">
              {auditWords(t, r, who)}{r.times > 1 && <span className="muted"> × {r.times}</span>}
              {r.details?.reason?.trim() && <span className="block">“{r.details.reason.trim()}”</span>}
              <span className="muted block">{who(r.actor_profile) || t('adm_system')}{r.actor_role ? ` · ${t(`role_${r.actor_role}`)}` : ''}</span>
              {Object.keys(r.details || {}).length > 0 && (
                <span className="muted block">{Object.entries(r.details).filter(([k, v]) => k !== 'reason' && v !== null && v !== '' && v !== false).map(([k, v]) => `${k}: ${typeof v === 'object' ? JSON.stringify(v) : v}`).join(' · ')}</span>
              )}
              {r.undone_at && <strong className="block">{t('undo_was', { when: t.ago(r.undone_at) })}</strong>}
              {owner && <OwnerOnLine r={r} done={() => setRound((n) => n + 1)} />}
            </div>
            <span className="muted small nowrap">{t.ago(r.created_at)}</span>
          </div>
        ))}
      </section>
    </>
  );
}

// Owner only: a one-time code so someone can set a new password.
function PasswordHelp({ profile }) {
  const t = useT();
  const [stage, setStage] = useState('closed');
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const close = () => { setStage('closed'); setCode(''); };
  useEffect(() => {
    if (!code) return;
    const timer = setTimeout(close, 60000);
    return () => clearTimeout(timer);
  }, [code]);
  async function issue() {
    const reason = await askText(t('resetReason'), { required: true });
    if (reason == null) return;
    if (reason.trim().length < 10 || reason.trim().length > 300) return toast(t('resetReason'), 'error');
    setBusy(true);
    try {
      const { data, error } = await supabase.functions.invoke('account-help', {
        body: { profile_id: profile.id, reason: reason.trim() },
      });
      if (error || !data?.code) throw error;
      setCode(data.code);
    } catch { close(); toast(t('resetUnavailable'), 'error'); }
    finally { setBusy(false); }
  }
  if (stage === 'closed') return <button className="btn small" onClick={() => setStage('verify')}>{t('ownerReset')}</button>;
  return <section className="staff-block">
    <h4>{t('ownerReset')} · @{profile.username}</h4>
    {stage === 'verify' ? <OwnerCheck help="resetCheck" onVerified={() => setStage('ready')} />
      : code ? <div role="dialog" aria-label={t('recoveryCode')}>
        <p>{t('resetWarning')}</p><h2><code>{code}</code></h2>
        <button className="btn" onClick={async () => {
          try { await navigator.clipboard.writeText(code); toast(t('resetCopied')); }
          catch { toast(t('copyManually'), 'error'); }
        }}>{t('copy')}</button>
      </div> : <button className="btn primary" disabled={busy} onClick={issue}>{t('issueCode')}</button>}
    <button className="btn" disabled={busy} onClick={close}>{t('close')}</button>
  </section>;
}

