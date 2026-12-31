import { callFirst } from '../lib/callFirst.js';
import { useCallback, useState } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { StatusRow, StatusSheet } from './MyStatus.jsx';
import { Icon } from './Icons.jsx';
import { friendlyError } from '../lib/util.js';
import { supabase } from '../supabase.js';
import { AccountsSection, SwitchTo, signOutText } from './SavedAccounts.jsx';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { Avatar } from './Bits.jsx';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';
import { ask, showError } from '../lib/feedback.jsx';

const MAX_ALTERNATIVES = 3;

// Settings section: your main profile plus up to 3 alternative profiles.
export function ProfilesSection() {
  const { me, accountId, profiles, switchProfile, refreshMe } = useApp();
  const t = useT();
  const [form, setForm] = useState({ name: '', username: '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const people = profiles.filter((p) => !p.is_page);
  const alternatives = people.filter((p) => !p.is_main).length;

  async function create(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    const { data: id, error: err } = await supabase.rpc('create_profile', {
      p_username: form.username.trim().toLowerCase(),
      p_display_name: form.name.trim(),
    });
    setBusy(false);
    if (err) {
      const code = ['limit', 'bad_username', 'taken'].find((c) => err.message.includes(c));
      return setError(code ? t(code === 'limit' ? 'err_limit' : `err_${code}`) : friendlyError(err));
    }
    setForm({ name: '', username: '' });
    if ((await ask(t('switchNow')))) switchProfile(id);
    else refreshMe();
  }

  async function remove(p) {
    const typed = window.prompt(t('confirmDeleteProfile', { username: p.username }));
    if (typed !== p.username) return;
    const { error: err } = await supabase.rpc('delete_profile', { p: p.id });
    if (err) return showError(err);
    if (p.id === me.id) switchProfile(profiles.find((x) => x.is_main).id);
    else refreshMe();
  }

  return (
    <>
    <section className="card">
      <h3>{t('yourProfiles')}</h3>
      <p className="small muted">{t('profilesHint')}</p>
      {people.map((p) => (
        <div key={p.id} className="person">
          <Avatar profile={p} />
          <div className="grow">
            <strong>{p.display_name}</strong> <span className="muted small">@{p.username}</span>
            <div className="small muted">{p.is_main ? t('mainProfile') : t('altProfile')}</div>
          </div>
          <div className="row">
            {p.id === me.id ? (
              <span className="pill">{t('inUse')}</span>
            ) : (
              <button className="btn small primary" onClick={() => switchProfile(p.id)}>{t('use')}</button>
            )}
            {!p.is_main && (
              <button className="icon-btn" aria-label={t('deleteProfile')} onClick={() => remove(p)}><Icon name="close" size={18} /></button>
            )}
          </div>
        </div>
      ))}

      {alternatives < MAX_ALTERNATIVES ? (
        <form className="new-profile" onSubmit={create}>
          <h4>{t('newProfile', { n: MAX_ALTERNATIVES - alternatives })}</h4>
          <div className="row wrap">
            <input
              placeholder={t('name')}
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              required
              maxLength={40}
            />
            <input
              placeholder={t('username')}
              value={form.username}
              onChange={(e) => setForm({ ...form, username: cleanUsername(e.target.value) })}
              required
              maxLength={20}
              pattern={USERNAME_PATTERN}
              title={t('usernameRule')}
              autoCapitalize="none"
            />
            <button className="btn primary" disabled={busy}>{t('createProfile')}</button>
          </div>
          <UsernameHint value={form.username} />
          {error && <p className="error">{error}</p>}
        </form>
      ) : (
        <p className="small muted">{t('err_limit')}</p>
      )}
    </section>
    <AccountsSection accountId={accountId} me={me} />
    </>
  );
}

// Tapping your picture in the top bar: view profile or switch quickly.
export function ProfileMenu() {
  const { me, accountId } = useApp();
  const t = useT();
  const [open, setOpen] = useState(false);
  const [status, setStatus] = useState(false);
  const ref = useDismiss(open, useCallback(() => setOpen(false), []));

  return (
    <div className="menu-wrap" ref={ref}>
      {status && <StatusSheet onClose={() => setStatus(false)} />}
      <button className="me-link plain" title={t('yourProfile')} onClick={() => setOpen(!open)}>
        <Avatar profile={me} size={34} />
      </button>
      {open && (
        <div className="menu profile-menu">
          <a href={`#/u/${encodeURIComponent(me.username)}`} onClick={() => setOpen(false)}>
            <strong>{me.display_name}</strong>
            <div className="small muted">{t('viewProfile')}</div>
          </a>
          <SwitchTo onDone={() => setOpen(false)} />
          <StatusRow onOpen={() => { setOpen(false); setStatus(true); }} />
          <a href="#/saved" onClick={() => setOpen(false)} className="menu-icon-row menu-sep">
            <Icon name="bookmark" size={18} /> {t('savedPosts')}
          </a>
          <a href="#/settings/profile" onClick={() => setOpen(false)}>{t('manageProfiles')}</a>
          <a href="#/download" onClick={() => setOpen(false)} className="menu-icon-row menu-sep">
            <Icon name="download" size={18} /> {t('getAndroidApp')}
          </a>
          <button className="menu-icon-row" onClick={async () => {
            setOpen(false);
            if (await ask(t(signOutText(accountId)), { danger: false, confirm: t('signOut') }) && await callFirst()) supabase.auth.signOut({ scope: 'local' });
          }}>
            <Icon name="logout" size={18} /> {t('signOut')}
          </button>
        </div>
      )}
    </div>
  );
}
