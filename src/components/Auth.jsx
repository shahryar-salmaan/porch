import { callFirst } from '../lib/callFirst.js';
import { useEffect, useState } from 'react';
import { accounts, recoverWithCode, supabase, siteUrl } from '../supabase.js';
import { MOST_ACCOUNTS, expectLink } from '../lib/accounts.js';
import { SavedAccounts } from './SavedAccounts.jsx';
import { APP } from '../config.js';
import { GenderSelect } from './ReportProblem.jsx';
import { friendlyError } from '../lib/util.js';
import { useT } from '../lib/i18n.jsx';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';
import PasswordInput from './PasswordInput.jsx';
import { AuthGetApp } from './Download.jsx';
import { usernamesFrom } from '../lib/welcome.js';
import { isAndroid } from '../lib/getApp.js';
import { TERMS_VERSION } from '../config.js';

// [adding]: somebody is signed in (their profile) and adds another account beside it.
export default function Auth({ adding = null, accountId = null, start = 'signin' }) {
  const t = useT();
  const full = adding && accounts.others(accountId).length + 1 >= MOST_ACCOUNTS;
  const [byCode, setByCode] = useState(false);
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const clearRecovery = () => { setCode(''); setNewPassword(''); setConfirmation(''); };
  const [mode, setMode] = useState(start); // signin | signup | reset
  const [form, setForm] = useState({ email: '', password: '', username: '', name: '', gender: '', terms: true }); // Terms box starts ticked (owner's choice); unticking blocks sign-up
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  // Offered from the name until somebody types one of their own.
  const [ownUsername, setOwnUsername] = useState(false);
  useEffect(() => {
    if (mode !== 'signup' || ownUsername) return undefined;
    let stale = false;
    const timer = setTimeout(async () => {
      let free = '';
      for (const u of usernamesFrom(form.name)) {
        const { data } = await supabase.rpc('username_status', { p_username: u });
        if (stale) return;
        if (data === 'ok') { free = u; break; }
      }
      setForm((old) => ({ ...old, username: free }));
    }, 500);
    return () => { stale = true; clearTimeout(timer); };
  }, [form.name, mode, ownUsername]);

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const switchTo = (m) => {
    clearRecovery(); setByCode(false); setMode(m);
    setError('');
    setNotice('');
  };

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    setNotice('');
    try {
      if (mode === 'reset' && byCode) {
        if (newPassword.length < 8) return setError(t('pwShort'));
        if (newPassword !== confirmation) return setError(t('recoveryMismatch'));
        await recoverWithCode(form.email.trim(), code.trim(), newPassword);
        switchTo('signin');
        setForm(old => ({ ...old, password: '' }));
        setNotice(t('recoveryDone'));
      } else if (mode === 'signin' && adding) {
        if (!(await callFirst())) return undefined;
        await accounts.add(form.email.trim(), form.password, adding);
      } else if (mode === 'signin') {
        const { error: err } = await supabase.auth.signInWithPassword({
          email: form.email.trim(),
          password: form.password,
        });
        if (err) throw err;
      } else if (mode === 'signup') {
        const username = form.username.trim().toLowerCase();
        const { data: status, error: rpcErr } = await supabase.rpc('username_status', { p_username: username });
        if (rpcErr) throw rpcErr;
        if (status === 'taken') throw new Error(t('err_taken'));
        if (status !== 'ok') throw new Error(t('err_bad_username'));
        if (form.password.length < 8) throw new Error(t('pwShort'));
        if (!form.adult) throw new Error(t('mustBeAdult'));
        if (!form.terms) throw new Error(t('mustAcceptTerms'));

        if (adding && !(await callFirst())) return undefined;
        const client = adding ? accounts.beside() : supabase; // never replaces the sign-in in use
        const { data, error: err } = await client.auth.signUp({
          email: form.email.trim(),
          password: form.password,
          options: {
            data: { username, display_name: form.name.trim() || username, ...(form.gender && { gender: form.gender }), terms_accepted_at: new Date().toISOString(), terms_version: TERMS_VERSION },
            emailRedirectTo: siteUrl,
          },
        });
        if (err) throw err;
        if (adding && data.session) await accounts.adopt(client, data.session, adding);
        else if (adding) { expectLink(localStorage, accountId, adding); setNotice(t('acc_checkEmail', { name: adding.display_name })); }
        else if (!data.session) setNotice(t('checkEmail'));
      } else {
        const { error: err } = await supabase.auth.resetPasswordForEmail(form.email.trim(), {
          redirectTo: siteUrl,
        });
        if (err) throw err;
        setNotice(t('resetSent'));
      }
    } catch (err) {
      setError(byCode ? t('recoveryFailed') : friendlyError(err));
    } finally {
      setBusy(false);
    }
  }

  if (full) return (
    <div className="center-page">
      <div className="card narrow auth">
        <h2>{t('acc_addTitle')}</h2>
        <p>{t('acc_full')}</p>
        <a className="btn primary wide" href="#/settings/profile">{t('manageProfiles')}</a>
        <div className="auth-links"><a className="link" href="#/">{t('cancel')}</a></div>
      </div>
    </div>
  );
  return (
    <div className="center-page">
      <form className="card narrow auth" onSubmit={submit}>
        {adding && (
          <div className="auth-adding">
            <div className="row between">
              <h2>{t('acc_addTitle')}</h2>
              <a className="btn small" href="#/">{t('cancel')}</a>
            </div>
            <p className="small muted">{t('acc_addHint', { name: adding.display_name })}</p>
          </div>
        )}
        {!adding && <div className="brand-big">
          <img src="/icon.svg" alt="" width="48" height="48" />
          <div>
            <h1>{APP.name}</h1>
            <p className="muted">{t('tagline')}</p>
          </div>
        </div>}

        {!adding && isAndroid() && <AuthGetApp />}
        {!adding && mode === 'signin' && <SavedAccounts />}

        {mode === 'signup' && (
          <>
            <label>
              {t('yourName')}
              <input value={form.name} onChange={set('name')} required maxLength={40} />
            </label>
            <label>
              {t('username')}
              <input
                value={form.username}
                onChange={(e) => { const username = cleanUsername(e.target.value); setOwnUsername(username !== ''); setForm({ ...form, username }); }}
                required
                maxLength={20}
                pattern={USERNAME_PATTERN}
                title={t('usernameRule')}
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
              />
              <UsernameHint value={form.username} />
            </label>
          </>
        )}

        <label>
          {t('email')}
          <input type="email" value={form.email} onChange={set('email')} required autoComplete="email" />
        </label>

        {mode === 'reset' && <>
          <p className="small muted">{t('recoveryHelp')}</p>
          <button type="button" className="link" disabled={busy} onClick={() => {
            clearRecovery(); setByCode(!byCode); setError(''); setNotice('');
          }}>{t(byCode ? 'useEmail' : 'haveCode')}</button>
          {byCode && <>
            <label>{t('recoveryCode')}<input autoComplete="one-time-code" inputMode="numeric" required
              value={code} onChange={e => setCode(e.target.value.trim())} /></label>
            <label>{t('newPasswordLabel')}<PasswordInput autoComplete="new-password" value={newPassword} onChange={e => setNewPassword(e.target.value)} /></label>
            <label>{t('repeatNew')}<PasswordInput autoComplete="new-password" value={confirmation} onChange={e => setConfirmation(e.target.value)} /></label>
          </>}
        </>}
        {mode !== 'reset' && (
          <label>
            {t('password')}
            <PasswordInput
              value={form.password}
              onChange={set('password')}
              required
              minLength={mode === 'signup' ? 8 : undefined}
              autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
            />
          </label>
        )}

        {mode === 'signup' && (
          <label>
            {t('gender_optional')}
            <GenderSelect className="whole" value={form.gender} onChange={(gender) => setForm({ ...form, gender })} />
            <span className="small muted">{t('gender_signUp')}</span>
          </label>
        )}
        {mode === 'signup' && (
          <label className="check">
            <input type="checkbox" checked={!!form.adult} onChange={(e) => setForm({ ...form, adult: e.target.checked })} />
            {t('adultCheck')}
          </label>
        )}
        {mode === 'signup' && (
          <label className="check">
            <input type="checkbox" checked={!!form.terms} onChange={(e) => setForm({ ...form, terms: e.target.checked })} />
            <span>
              {t('termsCheckA')} <a href="#/terms" target="_blank" rel="noreferrer">{t('termsTitle')}</a> {t('termsCheckB')}{' '}
              <a href="#/privacy" target="_blank" rel="noreferrer">{t('privacyTitle')}</a>
            </span>
          </label>
        )}

        {error && <p className="error">{error}</p>}
        {notice && <p className="notice">{notice}</p>}

        <button className="btn primary wide" disabled={busy}>
          {busy ? t('pleaseWait') : mode === 'signin' ? t('signIn') : mode === 'signup' ? t('createAccount') : byCode ? t('savePassword') : t('sendReset')}
        </button>

        <div className="auth-links">
          {mode !== 'signin' && <button type="button" className="link" onClick={() => switchTo('signin')}>{t('haveAccount')}</button>}
          {mode !== 'signup' && <button type="button" className="btn wide" onClick={() => switchTo('signup')}>{t('createAccountLink')}</button>}
          {mode === 'signin' && <button type="button" className="link" onClick={() => switchTo('reset')}>{t('forgot')}</button>}
        </div>
      </form>
      <p className="auth-legal small muted"><a href="#/terms">{t('termsTitle')}</a> · <a href="#/privacy">{t('privacyTitle')}</a></p>
      {!adding && !isAndroid() && <AuthGetApp />}
    </div>
  );
}

export function NewPassword({ onDone }) {
  const t = useT();
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  async function submit(e) {
    e.preventDefault();
    if (password.length < 8) return setError(t('pwShort'));
    setBusy(true);
    const { error: err } = await supabase.auth.updateUser({ password });
    setBusy(false);
    if (err) setError(friendlyError(err));
    else onDone();
  }

  return (
    <div className="center-page">
      <form className="card narrow auth" onSubmit={submit}>
        <h2>{t('newPassword')}</h2>
        <label>
          {t('newPasswordLabel')}
          <PasswordInput value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password" />
        </label>
        {error && <p className="error">{error}</p>}
        <button className="btn primary wide" disabled={busy}>{t('savePassword')}</button>
      </form>
    </div>
  );
}
