import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { Avatar, NameBadges, LoadFailed } from './Bits.jsx';
import { ExploreTabs } from './People.jsx';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';

const CATEGORIES = ['Business', 'Shop', 'Restaurant', 'Brand', 'Creator', 'Artist', 'Musician', 'Public figure',
  'Community', 'Education', 'News and media', 'Sports', 'Gaming', 'Cause', 'Other'];

export function PagesList() {
  const { me, version, switchProfile, banned } = useApp();
  const t = useT();
  const [mine, setMine] = useState(null);
  const [all, setAll] = useState(null);
  const [failed, setFailed] = useState(null);
  const [attempt, setAttempt] = useState(0);
  const [query, setQuery] = useState('');
  const [creating, setCreating] = useState(false);
  const [form, setForm] = useState({ name: '', username: '', category: 'Business' });

  const loadMine = useCallback(() => supabase.rpc('my_pages').then(({ data, error }) => {
    setFailed(error || null);
    if (!error) setMine(data || []);
  }), []);
  useEffect(() => {
    loadMine();
  }, [loadMine, version, attempt]);

  useEffect(() => {
    const q = query.trim().replace(/[%,()]/g, '');
    let req = supabase.from('profiles').select('id, username, display_name, avatar_url, page_category, verified, is_page').eq('is_page', true).order('display_name').limit(40);
    if (q) req = req.ilike('display_name', `%${q}%`);
    const timer = setTimeout(() => req.then(({ data, error }) => { if (!error) setAll(data || []); }), 250);
    return () => clearTimeout(timer);
  }, [query, version, attempt]);

  async function create(e) {
    e.preventDefault();
    const { data: id, error } = await supabase.rpc('create_page', {
      p_username: form.username.trim().toLowerCase(), p_name: form.name, p_category: form.category,
    });
    if (error) {
      const code = ['limit', 'bad_username', 'taken'].find((c) => error.message.includes(c));
      return showError(error, code ? t(`page_err_${code}`) : null);
    }
    if ((await ask(t('pageCreatedSwitch')))) return switchProfile(id);
    setCreating(false);
    setForm({ name: '', username: '', category: 'Business' });
    loadMine();
  }

  const mineIds = new Set((mine || []).map((p) => p.id));

  return (
    <>
      <ExploreTabs active="pages" />
      <div className="row between section-title">
        <h3>{t('pagesYouManage')}</h3>
        {!banned && <button className="btn small primary" onClick={() => setCreating(!creating)}>{t('newPage')}</button>}
      </div>
      {creating && (
        <form className="card form" onSubmit={create}>
          <label>{t('pageName')}<input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required maxLength={40} /></label>
          <label>
            {t('username')}
            <input value={form.username} onChange={(e) => setForm({ ...form, username: cleanUsername(e.target.value) })} required maxLength={20} pattern={USERNAME_PATTERN} title={t('usernameRule')} autoCapitalize="none" />
            <UsernameHint value={form.username} />
          </label>
          <label>
            {t('pageCategory')}
            <select value={form.category} onChange={(e) => setForm({ ...form, category: e.target.value })}>
              {CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </label>
          <p className="small muted">{t('pageHint')}</p>
          <button className="btn primary">{t('createPage')}</button>
        </form>
      )}
      {!mine && failed && <LoadFailed error={failed} onRetry={() => setAttempt((n) => n + 1)} />}
      {mine?.length === 0 && <p className="muted small">{t('noPagesYet')}</p>}
      {mine?.map((p) => (
        <div key={p.id} className="card person">
          <Avatar profile={{ ...p, id: null }} size={44} />
          <div className="grow">
            <a href={`#/u/${encodeURIComponent(p.username)}`}><strong>{p.display_name}</strong></a>
            <div className="small muted">{p.page_category} · {t(p.role === 'owner' ? 'pageOwner' : 'pageAdmin')}</div>
          </div>
          {me.id === p.id ? <span className="pill">{t('inUse')}</span> : <button className="btn small primary" onClick={() => switchProfile(p.id)}>{t('use')}</button>}
        </div>
      ))}

      <h3 className="section-title">{t('discoverPages')}</h3>
      <input placeholder={t('searchPages')} value={query} onChange={(e) => setQuery(e.target.value)} />
      {all?.length === 0 && query.trim() && <p className="muted small">{t('noMatch')}</p>}
      {(all || []).filter((p) => !mineIds.has(p.id)).map((p) => (
        <a key={p.id} className="card person" href={`#/u/${encodeURIComponent(p.username)}`}>
          <Avatar profile={{ ...p, id: null }} size={44} />
          <div className="grow">
            <strong>{p.display_name}</strong> <NameBadges profile={p} />
            <div className="small muted">{p.page_category}</div>
          </div>
        </a>
      ))}
    </>
  );
}

// On a page's own profile (while using it): who runs it.
export function PageAdmins({ page }) {
  const t = useT();
  const [admins, setAdmins] = useState([]);
  const [username, setUsername] = useState('');
  const [myRole, setMyRole] = useState(null);

  const load = useCallback(async () => {
    const [{ data }, { data: mine }] = await Promise.all([
      supabase.rpc('page_admin_list', { p_page: page.id }),
      supabase.rpc('my_pages'),
    ]);
    setAdmins(data || []);
    setMyRole((mine || []).find((p) => p.id === page.id)?.role || null);
  }, [page.id]);

  useEffect(() => {
    load();
  }, [load]);

  async function add(e) {
    e.preventDefault();
    const { data: p } = await supabase.from('profiles').select('id').eq('username', username.trim().toLowerCase()).maybeSingle();
    if (!p) return toast(t('noUser'));
    const { error } = await supabase.rpc('add_page_admin', { p_page: page.id, p_profile: p.id });
    if (error) return showError(error, /friends/.test(error.message) ? t('adminMustBeFriend') : null);
    setUsername('');
    load();
  }

  async function remove(row) {
    if (!(await ask(t('confirmRemoveAdmin')))) return;
    const { error } = await supabase.rpc('remove_page_admin', { p_page: page.id, p_admin_row: row.id });
    if (error) showError(error);
    load();
  }

  async function deletePage() {
    if (window.prompt(t('confirmDeletePage', { username: page.username })) !== page.username) return;
    const { error } = await supabase.rpc('delete_page', { p_page: page.id });
    if (error) return showError(error);
    window.location.hash = '#/pages';
    window.location.reload();
  }

  return (
    <section className="card">
      <h3>{t('pageAdminsTitle')}</h3>
      {admins.map((a) => (
        <div key={a.id} className="person">
          <span className="grow">
            {a.username ? `${a.display_name} (@${a.username})` : t('deletedUser')}
            <span className="pill small-pill">{t(a.role === 'owner' ? 'pageOwner' : 'pageAdmin')}</span>
          </span>
          {a.role !== 'owner' && myRole === 'owner' && <button className="btn small danger" onClick={() => remove(a)}>{t('remove')}</button>}
        </div>
      ))}
      {myRole === 'owner' && (
        <>
          <form className="row wrap" onSubmit={add}>
            <input placeholder={t('addAdminByUsername')} value={username} onChange={(e) => setUsername(e.target.value)} />
            <button className="btn small">{t('addAdmin')}</button>
          </form>
          <p className="small muted">{t('pageAdminHint')}</p>
          <button className="btn small danger" onClick={deletePage}>{t('deletePage')}</button>
        </>
      )}
    </section>
  );
}
