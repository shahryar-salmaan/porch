// Staff-only controls. The buttons only show for staff with the right power,
// but the real check is in the database (has_perm in each function), so
// hiding a button here is just for tidiness, not for security.
import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast, ask } from '../lib/feedback.jsx';
import { loadBadgeCatalog } from '../lib/util.js';
import { BADGE_ICONS } from '../config.js';
import { Icon } from './Icons.jsx';
import { BadgeArt } from './Bits.jsx';
import { Sheet } from './apps/Shared.jsx';
import { limitedThings } from '../lib/limits.js';

// Stop someone sending messages, comments or posts, for some days or until lifted: a row that says what is
// stopped now, and a sheet to change it. The same as the Android app's (Limits.kt), saved in the same place.
export function RestrictTools({ profile, onChanged }) {
  const t = useT();
  const [now, setNow] = useState(undefined); // undefined: not known yet
  const [open, setOpen] = useState(false);
  const load = useCallback(async () => {
    const { data, error } = await supabase.from('restrictions').select('*').eq('profile_id', profile.id).maybeSingle();
    if (error) return showError(error);
    setNow(data && (!data.until || new Date(data.until) > new Date()) ? data : null);
  }, [profile.id]);
  useEffect(() => { load(); }, [load]);
  const close = useCallback(() => setOpen(false), []);
  return (
    <div className="staff-block">
      <div className="set-list limit-row">
        <button type="button" className="set-row" disabled={now === undefined} onClick={() => setOpen(true)}>
          <Icon name="clock" size={22} />
          <span className="grow">
            <strong>{t('limit_title')}</strong>
            <small className={now ? 'limit-on' : ''}>
              {now ? t('limit_now', { what: limitedThings({ messages: now.no_messages, comments: now.no_comments, posts: now.no_posts }) }) : t('limit_hint')}
            </small>
          </span>
          <Icon name="right" size={18} />
        </button>
      </div>
      {open && <LimitSheet profile={profile} now={now} onClose={close} onSaved={() => { close(); load(); onChanged?.(); }} />}
    </div>
  );
}

function LimitSheet({ profile, now, onClose, onSaved }) {
  const t = useT();
  const { staff } = useApp();
  const [what, setWhat] = useState({ messages: !!now?.no_messages, comments: !!now?.no_comments, posts: !!now?.no_posts });
  const [days, setDays] = useState(7); // 0: until lifted
  const [why, setWhy] = useState(now?.told || '');
  const [busy, setBusy] = useState(false);
  const any = what.messages || what.comments || what.posts;
  const ready = any ? why.trim() || staff?.role === 'owner' : !!now;

  async function save() {
    setBusy(true);
    const { error } = await supabase.rpc('limit_person', {
      p_profile: profile.id, p_messages: what.messages, p_comments: what.comments, p_posts: what.posts,
      p_days: days || null, p_reason: why.trim(),
    });
    setBusy(false);
    if (error) return showError(error);
    toast(t(any ? 'limit_done' : 'limit_lifted'));
    onSaved();
  }

  const row = (key, icon, hint) => (
    <label className="set-row">
      <Icon name={icon} size={22} />
      <span className="grow"><strong>{t(`limit_${key}`)}</strong>{hint && <small>{hint}</small>}</span>
      <input type="checkbox" className="switch" checked={what[key]} disabled={busy} onChange={(e) => setWhat({ ...what, [key]: e.target.checked })} />
    </label>
  );
  return (
    <Sheet title={t('limit_who', { name: profile.display_name })} onClose={onClose} className="limit-sheet">
      <p className="muted small">{t('limit_note')}</p>
      <div className="set-list">
        {row('messages', 'markUnread', t('limit_messagesHint'))}
        {row('comments', 'comment')}
        {row('posts', 'edit', t('limit_postsHint'))}
      </div>
      {now && <p className="muted small">{now.until ? t('limit_until', { date: t.date(now.until) }) : t('limit_untilLifted')}</p>}
      {any && (
        <>
          <div className="chip-row wrap-chips" role="group" aria-label={t('limit_howLong')}>
            {[1, 3, 7, 30, 0].map((d) => (
              <button key={d} type="button" className={`chip ${days === d ? 'on' : ''}`} aria-pressed={days === d} disabled={busy} onClick={() => setDays(d)}>{t(`limit_days${d}`)}</button>
            ))}
          </div>
          <textarea className="input" rows={3} maxLength={300} disabled={busy} value={why} onChange={(e) => setWhy(e.target.value)}
            placeholder={t(staff?.role === 'owner' ? 'limit_whyOwner' : 'limit_why')} aria-label={t('limit_why')} />
        </>
      )}
      <button type="button" className="btn primary" disabled={busy || !ready} onClick={save}>{t(any ? 'limit_go' : now ? 'limit_lift' : 'limit_choose')}</button>
    </Sheet>
  );
}

// How much this profile's posts show in For You (0 = never, 1 = normal).
export function ReachTool({ profile, onChanged }) {
  const t = useT();
  const options = [
    [0, 'reach_0'], [0.1, 'reach_01'], [0.5, 'reach_05'], [1, 'reach_1'], [2, 'reach_2'], [3, 'reach_3'],
  ];
  const value = profile.reach ?? 1;
  async function change(v) {
    const { error } = await supabase.rpc('set_profile_reach', { p_profile: profile.id, p_reach: v });
    if (error) return showError(error);
    toast(t('saved'));
    onChanged?.();
  }
  return (
    <label className="staff-inline">
      {t('reachLabel')}{' '}
      <select value={String(value)} onChange={(e) => change(Number(e.target.value))}>
        {options.map(([v, k]) => <option key={v} value={String(v)}>{t(k)}</option>)}
        {!options.some(([v]) => v === value) && <option value={String(value)}>{value}</option>}
      </select>
    </label>
  );
}

// Give or take staff-made badges on this profile.
export function BadgeTools({ profile, badges, onChanged }) {
  const t = useT();
  const [catalog, setCatalog] = useState({});
  useEffect(() => { loadBadgeCatalog(true).then(setCatalog); }, []);
  const [earned, setEarned] = useState(null);
  useEffect(() => {
    let current = true;
    setEarned(null);
    supabase.rpc('earned_badges', { p_profile: profile.id }).then(({ data }) => {
      if (current) setEarned(data);
    });
    return () => { current = false; };
  }, [profile.id, badges]);
  const manual = Object.values(catalog).filter((b) => !b.automatic);
  async function toggle(key, give) {
    const { error } = await supabase.rpc('give_badge', { p_profile: profile.id, p_key: key, p_give: give });
    if (error) return showError(error);
    setEarned(old => give ? [...(old || badges), key] : (old || badges).filter(k => k !== key));
    onChanged?.();
  }
  return (
    <div className="staff-block">
      <h4><Icon name="award" size={16} /> {t('badgesLabel')}</h4>
      {manual.length === 0 && <p className="small muted">{t('noBadges')} · <a href="#/admin/badges">{t('badgeManager')}</a></p>}
      <div className="row wrap">
        {manual.map((b) => {
          const has = (earned || badges).includes(b.key);
          return (
            <button key={b.key} className={`btn small ${has ? 'primary' : ''}`} onClick={() => toggle(b.key, !has)} title={b.description}>
              <BadgeArt name={b.icon} size={18} /> {b.name}{has ? ' ✓' : ''}
            </button>
          );
        })}
      </div>
    </div>
  );
}

// Admin page: create, change and delete badges.
export function BadgeManager() {
  const t = useT();
  const { can } = useApp();
  const [catalog, setCatalog] = useState({});
  const empty = { key: '', name: '', description: '', icon: 'star' };
  const [form, setForm] = useState(empty);
  const refresh = () => loadBadgeCatalog(true).then(setCatalog);
  useEffect(() => { refresh(); }, []);
  if (!can('badges.manage')) return null;

  async function save(e) {
    e.preventDefault();
    const key = form.key.trim().toLowerCase();
    const { error } = await supabase.rpc('save_badge', {
      p_key: key, p_name: form.name.trim(), p_description: form.description.trim(), p_icon: form.icon,
    });
    if (error) return showError(error);
    toast(t('saved'));
    setForm(empty);
    refresh();
  }
  async function remove(key) {
    if (!(await ask(t('deleteBadgeAsk')))) return;
    const { error } = await supabase.rpc('delete_badge', { p_key: key });
    if (error) return showError(error);
    refresh();
  }
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  return (
    <section className="card form">
      <h3><Icon name="award" size={20} /> {t('badgeManager')}</h3>
      <p className="small muted">{t('badgeManagerHint')}</p>
      {Object.values(catalog).map((b) => (
        <div key={b.key} className="row between badge-row">
          <span className="badge-chip"><BadgeArt name={b.icon} size={18} /> {b.name}</span>
          <span className="small muted grow">{b.description}</span>
          {!b.automatic && (
            <>
              <button className="btn small" onClick={() => setForm({ key: b.key, name: b.name, description: b.description, icon: b.icon })}>
                <Icon name="edit" size={15} />
              </button>
              <button className="btn small danger" onClick={() => remove(b.key)}>{t('deleteBadge')}</button>
            </>
          )}
        </div>
      ))}
      <form onSubmit={save} className="form">
        <label>{t('badgeKey')}<input value={form.key} onChange={set('key')} pattern="[a-z][a-z0-9_]{1,30}" required /></label>
        <label>{t('badgeName')}<input value={form.name} onChange={set('name')} maxLength={40} required /></label>
        <label>{t('badgeDesc')}<input value={form.description} onChange={set('description')} maxLength={160} /></label>
        <div>
          <span className="small">{t('badgeIcon')}</span>
          <div className="row wrap icon-pick">
            {BADGE_ICONS.map((i) => (
              <button type="button" key={i} className={`btn icon-only ${form.icon === i ? 'primary' : ''}`} onClick={() => setForm({ ...form, icon: i })} aria-label={i}>
                <BadgeArt name={i} size={26} />
              </button>
            ))}
          </div>
        </div>
        <div className="row"><button className="btn primary">{t('saveBadge')}</button></div>
      </form>
    </section>
  );
}

// The owner corrects someone's name, username, bio or photos (database update 095). The person is told why.
export function OwnerEditTool({ profile, onChanged }) {
  const t = useT();
  const [form, setForm] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.type === 'checkbox' ? e.target.checked : e.target.value });
  const start = () => setForm({ name: profile.display_name, username: profile.username, bio: profile.bio || '', photo: false, cover: false, reason: '' });
  if (!form) return <button className="btn small" onClick={start}><Icon name="pen" size={16} /> {t('ownerEditProfile')}</button>;
  const changed = (a, b) => (a.trim() === (b || '').trim() ? null : a.trim());
  const name = changed(form.name, profile.display_name);
  const username = changed(form.username, profile.username);
  const bio = changed(form.bio, profile.bio);
  const any = name !== null || username !== null || bio !== null || form.photo || form.cover;
  async function save() {
    setBusy(true);
    const { error } = await supabase.rpc('owner_edit_profile', {
      p_profile: profile.id, p_reason: form.reason.trim().length >= 3 ? form.reason.trim() : 'No reason given', p_name: name, p_username: username, p_bio: bio,
      p_remove_photo: form.photo, p_remove_cover: form.cover,
    });
    setBusy(false);
    if (error) return showError(error);
    toast(t('saved'));
    setForm(null);
    // the page's address has the old username in it
    if (username) window.location.hash = `#/u/${username.toLowerCase()}`;
    onChanged?.();
  }
  return (
    <div className="staff-block">
      <h4><Icon name="pen" size={16} /> {t('ownerEditProfile')}</h4>
      <p className="muted small">{t('ownerEditWhy')}</p>
      <input className="input" maxLength={40} aria-label={t('name')} value={form.name} onChange={set('name')} />
      <input className="input" maxLength={30} aria-label={t('username')} value={form.username} onChange={set('username')} />
      <textarea className="input" rows={3} maxLength={160} aria-label={t('bio')} value={form.bio} onChange={set('bio')} />
      {profile.avatar_url && <label className="radio"><input type="checkbox" checked={form.photo} onChange={set('photo')} /> {t('ownerRemovePhoto')}</label>}
      {profile.cover_url && <label className="radio"><input type="checkbox" checked={form.cover} onChange={set('cover')} /> {t('ownerRemoveCover')}</label>}
      <input className="input" maxLength={300} placeholder={t('ownerEditReason')} value={form.reason} onChange={set('reason')} />
      <div className="row gap">
        <button className="btn small primary" disabled={busy || !any} onClick={save}>{t('save')}</button>
        <button className="btn small ghost" onClick={() => setForm(null)}>{t('cancel')}</button>
      </div>
    </div>
  );
}
