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
import { isAndroid } from '../lib/getApp.js';
import { TERMS_VERSION } from '../config.js';

// [adding]: somebody is signed in (their profile) and adds another account beside it.
export default function Auth({ adding = null, accountId = null }) {
  const t = useT();
  const full = adding && accounts.others(accountId).length + 1 >= MOST_ACCOUNTS;
  const [byCode, setByCode] = useState(false);
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const clearRecovery = () => { setCode(''); setNewPassword(''); setConfirmation(''); };
  const [mode, setMode] = useState('signin'); // signin | signup | reset
  const [form, setForm] = useState({ email: '', password: '', username: '', name: '', gender: '', terms: true }); // Terms box starts ticked (owner's choice); unticking blocks sign-up
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const switchTo = (m) => {
    clearRecovery(); setByCode(false); setMode(m);
    setError('');
    setNotice('');
  };

  const [google, setGoogle] = useState(false);
  const [wait, setWait] = useState(0);
  useEffect(() => {
    if (adding) return;
    const controller = new AbortController();
    fetch(import.meta.env.VITE_SUPABASE_URL + '/auth/v1/settings', {
      headers: { apikey: import.meta.env.VITE_SUPABASE_ANON_KEY }, signal: controller.signal,
    }).then(r => r.ok && r.json()).then(s => setGoogle(s?.external?.google === true)).catch(() => {});
    return () => controller.abort();
  }, [adding]);
  useEffect(() => {
    if (wait <= 0) return;
    const id = setTimeout(() => setWait(wait - 1), 1000);
    return () => clearTimeout(id);
  }, [wait]);

  async function resend() {
    if (busy || wait || !form.email.trim()) return;
    setBusy(true); setError(''); setNotice(''); setWait(60);
    try {
      const client = adding ? accounts.beside() : supabase;
      const { error } = await client.auth.resend({ type: 'signup', email: form.email.trim(), options: { emailRedirectTo: siteUrl } });
      if (error) throw error;
      if (adding) expectLink(localStorage, accountId, adding);
      setCode(''); setNotice(t('signupSent'));
    } catch (err) { setError(friendlyError(err)); }
    finally { setBusy(false); }
  }

  async function continueWithGoogle() {
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const { error: err } = await supabase.auth.signInWithOAuth({
        provider: 'google',
        options: { redirectTo: siteUrl, scopes: 'openid email profile' },
      });
      if (err) throw err;
    } catch {
      setError(t('googleSignInFailed'));
      setBusy(false);
    }
  }

  async function submit(e) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError('');
    setNotice('');
    try {
      if (mode === 'verify') {
        if (adding && !(await callFirst())) return;
        const client = adding ? accounts.beside() : supabase;
        const { data, error } = await client.auth.verifyOtp({ type: 'signup', email: form.email.trim(), token: code });
        if (error || !data.session) return setError(t('signupInvalid'));
        if (adding) await accounts.adopt(client, data.session, adding);
      } else if (mode === 'reset' && byCode) {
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
        else if (!data.session) {
          if (adding) expectLink(localStorage, accountId, adding);
          setForm(old => ({ ...old, password: '' }));
          switchTo('verify'); setWait(60);
        }
      } else {
        const { error: err } = await supabase.auth.resetPasswordForEmail(form.email.trim(), {
          redirectTo: siteUrl,
        });
        if (err) throw err;
        setNotice(t('resetSent'));
      }
    } catch (err) {
      if (mode === 'signin' && err.code === 'email_not_confirmed') {
        switchTo('verify'); setForm(old => ({ ...old, password: '' })); return;
      }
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
        {!adding && google && (mode === 'signin' || mode === 'signup') &&
          <button type="button" className="btn wide" disabled={busy} onClick={continueWithGoogle}>{t('continueWithGoogle')}</button>}
        {mode === 'verify' && <h2>{t('signupVerify')}</h2>}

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
                onChange={(e) => setForm({ ...form, username: cleanUsername(e.target.value) })}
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
        {mode === 'verify' && <>
          <p className="small muted">{t('signupHelp')}</p>
          <label>{t('signupCode')}
            <input inputMode="numeric" autoComplete="one-time-code" required pattern="[0-9]{6,10}"
              style={{ letterSpacing: '0.25em', textAlign: 'center', fontSize: 22 }}
              value={code} onChange={e => setCode(e.target.value.replace(/[^0-9]/g, '').slice(0, 10))} />
          </label>
          <button type="button" className="link" disabled={busy || wait > 0 || !form.email.trim()} onClick={resend}>
            {wait ? t('signupWait', { n: wait }) : t('signupResend')}
          </button>
        </>}
        {mode !== 'reset' && mode !== 'verify' && (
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
          {busy ? t('pleaseWait') : mode === 'verify' ? t('signupVerify') : mode === 'signin' ? t('signIn') : mode === 'signup' ? t('createAccount') : byCode ? t('savePassword') : t('sendReset')}
        </button>

        <div className="auth-links">
          {mode === 'signin' && <button type="button" disabled={busy} className="link" onClick={() => switchTo('verify')}>{t('signupResume')}</button>}
          {mode !== 'signin' && <button type="button" disabled={busy} className="link" onClick={() => switchTo('signin')}>{t('haveAccount')}</button>}
          {mode !== 'signup' && <button type="button" disabled={busy} className="link" onClick={() => switchTo('signup')}>{t('createAccountLink')}</button>}
          {mode === 'signin' && <button type="button" disabled={busy} className="link" onClick={() => switchTo('reset')}>{t('forgot')}</button>}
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

export function FinishGoogleSignup({ onDone }) {
  const t = useT();
  const [name, setName] = useState('');
  const [username, setUsername] = useState('');
  const [adult, setAdult] = useState(false);
  const [terms, setTerms] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function submit(event) {
    event.preventDefault();
    if (busy) return;
    setError('');
    setBusy(true);
    try {
      const { error: err } = await supabase.rpc('finish_google_signup', {
        p_username: username,
        p_display_name: name,
        p_agreed: adult && terms,
        p_terms_version: TERMS_VERSION,
      });
      if (err) throw err;
      await onDone();
    } catch (err) {
      setError(err.message === 'terms_required' ? t('mustAcceptTerms') : friendlyError(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="center-page">
      <form className="card narrow auth" onSubmit={submit}>
        <h2>{t('finishGoogleSignup')}</h2>
        <label>{t('yourName')}
          <input value={name} onChange={e => setName(e.target.value)} required maxLength={40} autoComplete="name" />
        </label>
        <label>{t('username')}
          <input value={username} onChange={e => setUsername(cleanUsername(e.target.value))}
            required maxLength={20} pattern={USERNAME_PATTERN} title={t('usernameRule')}
            autoCapitalize="none" autoCorrect="off" spellCheck={false} />
          <UsernameHint value={username} />
        </label>
        <label className="check">
          <input type="checkbox" checked={adult} onChange={e => setAdult(e.target.checked)} required />
          {t('adultCheck')}
        </label>
        <label className="check">
          <input type="checkbox" checked={terms} onChange={e => setTerms(e.target.checked)} required />
          <span>
            {t('termsCheckA')} <a href="#/terms" target="_blank" rel="noreferrer">{t('termsTitle')}</a> {t('termsCheckB')}{' '}
            <a href="#/privacy" target="_blank" rel="noreferrer">{t('privacyTitle')}</a>
          </span>
        </label>
        {error && <p className="error">{error}</p>}
        <button className="btn primary wide" disabled={busy}>{t(busy ? 'pleaseWait' : 'createAccount')}</button>
        <button type="button" className="link" disabled={busy} onClick={() => supabase.auth.signOut({ scope: 'local' })}>{t('signOut')}</button>
      </form>
    </div>
  );
}
