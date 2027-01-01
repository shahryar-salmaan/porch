import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { initialsOf } from '../lib/initials.js';
import { Icon } from './Icons.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { groupLink } from '../lib/publicPage.js';
import { useT } from '../lib/i18n.jsx';
import { uploadPhoto, friendlyError } from '../lib/util.js';
import { PhotoCrop } from './PhotoCrop.jsx';
import { Avatar, NameBadges, LoadFailed } from './Bits.jsx';
import { Composer, PostList } from './Feed.jsx';
import { ExploreTabs } from './People.jsx';
import { ask, showError, toast, askText } from '../lib/feedback.jsx';

const slugify = (s) => s.toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 40);

// ---------------------------------------------------------------- list

export function GroupsList() {
  const { version, me } = useApp();
  const t = useT();
  const [mine, setMine] = useState(null);
  const [all, setAll] = useState(null);
  const [failed, setFailed] = useState(null);
  const [attempt, setAttempt] = useState(0);
  const [query, setQuery] = useState('');
  const [creating, setCreating] = useState(false);

  useEffect(() => {
    supabase.rpc('my_communities').then(({ data, error }) => { setFailed(error || null); if (!error) setMine(data || []); });
  }, [version, me.id, attempt]);

  useEffect(() => {
    const q = query.trim().replace(/[%,()]/g, '');
    let req = supabase.from('communities').select('id, slug, name, description, privacy, cover_url').order('created_at', { ascending: false }).limit(40);
    if (q) req = req.ilike('name', `%${q}%`);
    const timer = setTimeout(() => req.then(({ data, error }) => { if (!error) setAll(data || []); }), 250);
    return () => clearTimeout(timer);
  }, [query, version, attempt]);

  const mineIds = new Set((mine || []).map((g) => g.id));

  return (
    <>
      <ExploreTabs active="groups" />
      <div className="row between section-title">
        <h3>{t('yourGroups')}</h3>
        {!me.is_page && <button className="btn small primary" onClick={() => setCreating(!creating)}>{t('newGroupCommunity')}</button>}
      </div>
      {creating && <NewCommunity />}
      {!mine && failed && <LoadFailed error={failed} onRetry={() => setAttempt((n) => n + 1)} />}
      {mine?.length === 0 && <p className="muted small">{t('noGroupsYet')}</p>}
      {mine?.map((g) => <GroupRow key={g.id} g={g} extra={g.status === 'requested' ? t('requested') : g.role !== 'member' ? t(`role_${g.role}`) : null} />)}

      <h3 className="section-title">{t('discoverGroups')}</h3>
      <input placeholder={t('searchGroups')} value={query} onChange={(e) => setQuery(e.target.value)} />
      <div className="group-grid">
        {(all || []).filter((g) => !mineIds.has(g.id)).map((g) => <GroupRow key={g.id} g={g} />)}
      </div>
      {all?.length === 0 && query.trim() && <p className="muted small">{t('noMatch')}</p>}
    </>
  );
}

function GroupRow({ g, extra }) {
  const t = useT();
  return (
    <a className="card group-row" href={`#/g/${g.slug}`}>
      <span className="group-thumb" style={g.cover_url ? { backgroundImage: `url(${g.cover_url})` } : undefined}>
        {!g.cover_url && initialsOf(g.name, 1)}
      </span>
      <span className="grow">
        <strong>{g.name}</strong>
        <span className="small muted block group-meta">
          {g.privacy === 'private' ? <><Icon name="lock" size={14} /> {t('privateGroup')}</> : <><Icon name="globe" size={14} /> {t('publicGroup')}</>}
          {g.members !== undefined ? ` · ${t('membersCount', { n: Number(g.members) })}` : ''}
        </span>
        {g.description && <span className="small muted block ellipsis">{g.description}</span>}
      </span>
      {extra && <span className="pill small-pill">{extra}</span>}
    </a>
  );
}

function NewCommunity() {
  const t = useT();
  const [form, setForm] = useState({ name: '', slug: '', description: '', privacy: 'public' });
  const [busy, setBusy] = useState(false);
  const slug = form.slug || slugify(form.name);

  async function create(e) {
    e.preventDefault();
    setBusy(true);
    const { error } = await supabase.rpc('create_community', {
      p_slug: slug, p_name: form.name, p_description: form.description, p_privacy: form.privacy,
    });
    setBusy(false);
    if (error) {
      const msg = /taken|unique/.test(error.message) ? t('groupAddressTaken') : /limit/.test(error.message) ? t('groupLimit') : friendlyError(error);
      return toast(msg);
    }
    window.location.hash = `#/g/${slug}`;
  }

  return (
    <form className="card form" onSubmit={create}>
      <label>{t('groupName')}<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required maxLength={60} /></label>
      <label>
        {t('groupAddress')}
        <input value={slug} onChange={(e) => setForm({ ...form, slug: slugify(e.target.value) })} pattern="[a-z0-9\-]{3,40}" required />
        <span className="small muted">porch.bd/g/{slug || '…'}</span>
      </label>
      <label>{t('groupDescription')}<textarea rows={2} maxLength={500} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></label>
      <div className="segmented">
        <button type="button" className={form.privacy === 'public' ? 'on' : ''} onClick={() => setForm({ ...form, privacy: 'public' })}><Icon name="globe" size={16} /> {t('publicGroup')}</button>
        <button type="button" className={form.privacy === 'private' ? 'on' : ''} onClick={() => setForm({ ...form, privacy: 'private' })}><Icon name="lock" size={16} /> {t('privateGroup')}</button>
      </div>
      <p className="small muted">{form.privacy === 'public' ? t('publicGroupHint') : t('privateGroupHint')}</p>
      <button className="btn primary" disabled={busy || !form.name.trim()}>{t('createGroup')}</button>
    </form>
  );
}

// ---------------------------------------------------------------- one group

export function GroupView({ slug }) {
  const { me, version, banned } = useApp();
  const t = useT();
  const [group, setGroup] = useState(undefined);
  const [membership, setMembership] = useState(null); // { role, status } or null
  const [count, setCount] = useState(null); // null until known
  const [tab, setTab] = useState('posts');
  const [failed, setFailed] = useState(null);

  const load = useCallback(async () => {
    // shown once it is known whether you are in: a member saw "Join group" for a moment (1 Jan 2027)
    const [{ data: g, error }, { data: mine, error: unsure }] = await Promise.all([
      supabase.from('communities').select('*').eq('slug', slug).maybeSingle(),
      supabase.rpc('my_communities'),
    ]);
    // a request that failed is not a group that is gone
    setFailed(error || unsure || null);
    if (error || unsure) return;
    const my = (g && mine?.find((x) => x.id === g.id)) || null;
    setMembership(my);
    if (my) setCount(Number(my.members));
    setGroup(g || null);
    if (!g || my) return;
    const { data: c, error: e2 } = await supabase.rpc('community_member_count', { p_id: g.id });
    if (!e2) setCount(Number(c));
  }, [slug, me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  if (group === undefined) return failed ? <LoadFailed error={failed} onRetry={load} /> : <ListLoading />;
  if (group === null) return <p className="muted center">{t('groupGone')}</p>;

  const member = membership?.status === 'member';
  const mod = member && ['admin', 'moderator'].includes(membership.role);
  const admin = member && membership.role === 'admin';
  const canSee = group.privacy === 'public' || member;

  async function share() {
    const url = groupLink(group.slug);
    try {
      if (navigator.share) await navigator.share({ title: group.name, url });
      else { await navigator.clipboard.writeText(url); toast(t('linkCopied')); }
    } catch (e) { if (e?.name !== 'AbortError') toast(url); }
  }

  async function join() {
    // private groups: agree to the rules and answer the group's question first (088)
    let answer = '';
    if (group.privacy === 'private' && (group.join_question || group.rules)) {
      const intro = [group.rules && `${t('groupRules')}:\n${group.rules}`, group.join_question].filter(Boolean).join('\n\n');
      if (group.join_question) {
        answer = await askText(intro, { confirm: t('askToJoin'), placeholder: t('yourAnswer'), required: true });
        if (answer === null) return;
      } else if (!(await ask(intro, { confirm: t('agreeAndAsk'), danger: false }))) return;
    }
    const { data, error } = answer
      ? await supabase.rpc('join_community_with_answer', { p_id: group.id, p_answer: answer })
      : await supabase.rpc('join_community', { p_id: group.id });
    if (error) return showError(error);
    if (data === 'requested') toast(t('requestSent'));
    load();
  }

  async function leave() {
    if (!(await ask(membership?.status === 'requested' ? t('cancelJoinRequest') : t('confirmLeaveGroup')))) return;
    const { error } = await supabase.rpc('leave_community', { p_id: group.id });
    if (error) return showError(error, /someone else admin/.test(error.message) ? t('makeAdminFirst') : null);
    load();
  }

  const tabs = [['posts', t('posts')], ['members', t('membersTab')]];
  if (mod) tabs.push(['requests', t('requestsTab')]);
  if (admin) tabs.push(['settings', t('settings')]);

  return (
    <>
      <div className={`profile-cover ${group.cover_url ? '' : 'empty'}`}>
        {group.cover_url && <img src={group.cover_url} alt="" />}
      </div>
      <div className="card group-head">
        <h2>{group.name}</h2>
        <p className="small muted group-meta">
          {group.privacy === 'private' ? <><Icon name="lock" size={14} /> {t('privateGroup')}</> : <><Icon name="globe" size={14} /> {t('publicGroup')}</>}{count !== null && ` · ${t('membersCount', { n: count })}`}
        </p>
        {group.description && <p className="bio">{group.description}</p>}
        {group.rules && <GroupRules rules={group.rules} />}
        <div className="row wrap">
          {!membership && !banned && !me.is_page && <button className="btn primary" onClick={join}>{group.privacy === 'private' ? t('askToJoin') : t('joinGroup')}</button>}
          {membership?.status === 'requested' && <button className="btn" onClick={leave}>{t('requested')} · {t('cancel')}</button>}
          <button className="btn" onClick={share}><Icon name="send" size={16} /> {t('groupShare')}</button>
          {member && <button className="btn" onClick={leave}>{t('leaveGroup')}</button>}
          {member && membership.role !== 'member' && <span className="pill">{t(`role_${membership.role}`)}</span>}
        </div>
      </div>

      <div className="segmented">
        {tabs.map(([k, label]) => (
          <button key={k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{label}</button>
        ))}
      </div>

      {tab === 'posts' && (
        canSee ? (
          <>
            {member && !banned && <Composer communityId={group.id} />}
            <PostList communityId={group.id} canModerate={mod} />
          </>
        ) : (
          <p className="muted center empty"><Icon name="lock" size={16} /> {t('privateGroupLocked')}</p>
        )
      )}
      {tab === 'members' && (canSee ? <Members group={group} myRole={member ? membership.role : null} onChanged={load} /> : <p className="muted center empty"><Icon name="lock" size={16} /> {t('privateGroupLocked')}</p>)}
      {tab === 'requests' && mod && <Requests group={group} onChanged={load} />}
      {tab === 'settings' && admin && <GroupSettings group={group} onSaved={load} />}
    </>
  );
}

function Members({ group, myRole, onChanged }) {
  const { me, version } = useApp();
  const t = useT();
  const [members, setMembers] = useState(null);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('community_members')
      .select('role, joined_at, profile:profiles(id, username, display_name, avatar_url, verified, is_bot)')
      .eq('community_id', group.id)
      .eq('status', 'member')
      .order('joined_at');
    const order = { admin: 0, moderator: 1, member: 2 };
    setMembers((data || []).filter((m) => m.profile).sort((a, b) => order[a.role] - order[b.role]));
  }, [group.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function call(fn, args) {
    const { error } = await supabase.rpc(fn, args);
    if (error) showError(error);
    load();
    onChanged();
  }

  return (
    <section className="card">
      {members === null && <ListLoading />}
      {members?.map((m) => (
        <div key={m.profile.id} className="person">
          <a href={`#/u/${encodeURIComponent(m.profile.username)}`}><Avatar profile={m.profile} size={36} /></a>
          <div className="grow">
            <a href={`#/u/${encodeURIComponent(m.profile.username)}`}>{m.profile.display_name} <NameBadges profile={m.profile} /></a>
            {m.role !== 'member' && <span className="pill small-pill">{t(`role_${m.role}`)}</span>}
          </div>
          {m.profile.id !== me.id && myRole === 'admin' && (
            <select value={m.role} onChange={(e) => call('set_member_role', { p_id: group.id, p_profile: m.profile.id, p_role: e.target.value })}>
              <option value="member">{t('role_member')}</option>
              <option value="moderator">{t('role_moderator')}</option>
              <option value="admin">{t('role_admin')}</option>
            </select>
          )}
          {m.profile.id !== me.id && (myRole === 'admin' || (myRole === 'moderator' && m.role === 'member')) && (
            <button className="btn small danger" onClick={async () => (await ask(t('confirmRemoveMember'))) && call('remove_member', { p_id: group.id, p_profile: m.profile.id })}>
              {t('remove')}
            </button>
          )}
        </div>
      ))}
    </section>
  );
}

function Requests({ group, onChanged }) {
  const { version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('community_members')
      .select('joined_at, profile:profiles(id, username, display_name, avatar_url, verified)')
      .eq('community_id', group.id)
      .eq('status', 'requested')
      .order('joined_at');
    const { data: ans } = await supabase.from('community_join_answers').select('profile_id, answer').eq('community_id', group.id);
    const byId = Object.fromEntries((ans || []).map((a) => [a.profile_id, a.answer]));
    setItems((data || []).filter((m) => m.profile).map((m) => ({ ...m, answer: byId[m.profile.id] })));
  }, [group.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function decide(p, approve) {
    const { error } = await supabase.rpc('approve_member', { p_id: group.id, p_profile: p.id, p_approve: approve });
    if (error) showError(error);
    load();
    onChanged();
  }

  return (
    <section className="card">
      {items?.length === 0 && <p className="muted small">{t('nothingToReview')}</p>}
      {items?.map((m) => (
        <div key={m.profile.id} className="person">
          <a href={`#/u/${encodeURIComponent(m.profile.username)}`}><Avatar profile={m.profile} size={36} /></a>
          <a className="grow" href={`#/u/${encodeURIComponent(m.profile.username)}`}>
            {m.profile.display_name} <NameBadges profile={m.profile} />
            {m.answer && <span className="small muted block">“{m.answer}”</span>}
          </a>
          <button className="btn small primary" onClick={() => decide(m.profile, true)}>{t('approve')}</button>
          <button className="btn small" onClick={() => decide(m.profile, false)}>{t('declineRequest')}</button>
        </div>
      ))}
    </section>
  );
}

function GroupSettings({ group, onSaved }) {
  const { me } = useApp();
  const t = useT();
  const [form, setForm] = useState({ name: group.name, description: group.description, privacy: group.privacy, rules: group.rules || '', question: group.join_question || '' });
  const [cover, setCover] = useState(null);
  const [cropping, setCropping] = useState(null); // a cover being positioned
  const [busy, setBusy] = useState(false);

  const [coverUrl, setCoverUrl] = useState(null);
  useEffect(() => {
    if (!cover) return setCoverUrl(null);
    const u = URL.createObjectURL(cover);
    setCoverUrl(u);
    return () => URL.revokeObjectURL(u);
  }, [cover]);

  async function save(e) {
    e.preventDefault();
    setBusy(true);
    try {
      const cover_url = cover ? await uploadPhoto(me.id, cover, 1600) : null;
      const { error } = await supabase.rpc('update_community', {
        p_id: group.id, p_name: form.name, p_description: form.description, p_privacy: form.privacy, p_cover_url: cover_url,
      });
      if (error) throw error;
      if (form.rules !== (group.rules || '') || form.question !== (group.join_question || '')) {
        const { error: e2 } = await supabase.rpc('set_group_rules', { p_id: group.id, p_rules: form.rules, p_question: form.question });
        if (e2) throw e2;
      }
      onSaved();
      toast(t('saved'));
    } catch (err) {
      showError(err);
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="card form" onSubmit={save}>
      <label>{t('groupName')}<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} maxLength={60} required /></label>
      <label>{t('groupDescription')}<textarea rows={3} maxLength={500} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></label>
      <label>{t('coverPhoto')}<input type="file" accept="image/*" onChange={(e) => {
        const f = e.target.files?.[0] || null;
        if (f && f.type.startsWith('image/') && f.type !== 'image/gif') { e.target.value = ''; setCropping(f); } else setCover(f);
      }} /></label>
      {coverUrl && <img className="cover-preview" src={coverUrl} alt="" />}
      {cropping && <PhotoCrop cover file={cropping} onCancel={() => setCropping(null)} onDone={(f) => { setCropping(null); setCover(f); }} />}
      <div className="segmented">
        <button type="button" className={form.privacy === 'public' ? 'on' : ''} onClick={() => setForm({ ...form, privacy: 'public' })}><Icon name="globe" size={16} /> {t('publicGroup')}</button>
        <button type="button" className={form.privacy === 'private' ? 'on' : ''} onClick={() => setForm({ ...form, privacy: 'private' })}><Icon name="lock" size={16} /> {t('privateGroup')}</button>
      </div>
      <label>{t('groupRules')}<textarea rows={4} maxLength={2000} placeholder={t('groupRulesHint')} value={form.rules} onChange={(e) => setForm({ ...form, rules: e.target.value })} /></label>
      {form.privacy === 'private' && (
        <label>{t('joinQuestion')}<input maxLength={200} placeholder={t('joinQuestionHint')} value={form.question} onChange={(e) => setForm({ ...form, question: e.target.value })} />
          <span className="small muted">{t('joinQuestionPrivate')}</span></label>
      )}
      <button className="btn primary" disabled={busy}>{busy ? t('saving') : t('save')}</button>
    </form>
  );
}

/** The group's rules, numbered; folded after three. */
function GroupRules({ rules }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  // the list numbers them, so a number someone typed ("1. Be kind") goes
  const lines = rules.split('\n').map((l) => l.trim().replace(/^\d{1,2}[.)]\s+/, '')).filter(Boolean);
  return (
    <div className="group-rules">
      <strong>{t('groupRules')}</strong>
      <ol>{(open ? lines : lines.slice(0, 3)).map((l, i) => <li key={i}>{l}</li>)}</ol>
      {lines.length > 3 && <button type="button" className="link-btn small" onClick={() => setOpen(!open)}>{open ? t('showLess') : t('seeAllRules', { n: lines.length })}</button>}
    </div>
  );
}
