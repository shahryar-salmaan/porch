import { useState } from 'react';
import { recoverWithCode, supabase, siteUrl } from '../supabase.js';
import { APP } from '../config.js';
import { friendlyError } from '../lib/util.js';
import { useT } from '../lib/i18n.jsx';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';
import PasswordInput from './PasswordInput.jsx';
import { TERMS_VERSION } from './Legal.jsx';

export default function Auth() {
  const t = useT();
  const [byCode, setByCode] = useState(false);
  const [code, setCode] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmation, setConfirmation] = useState('');
  const clearRecovery = () => { setCode(''); setNewPassword(''); setConfirmation(''); };
  const [mode, setMode] = useState('signin'); // signin | signup | reset
  const [form, setForm] = useState({ email: '', password: '', username: '', name: '', terms: true }); // Terms box starts ticked (owner's choice); unticking blocks sign-up
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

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

        const { data, error: err } = await supabase.auth.signUp({
          email: form.email.trim(),
          password: form.password,
          options: {
            data: { username, display_name: form.name.trim() || username, terms_accepted_at: new Date().toISOString(), terms_version: TERMS_VERSION },
            emailRedirectTo: siteUrl,
          },
        });
        if (err) throw err;
        if (!data.session) setNotice(t('checkEmail'));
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

  async function continueWithGoogle() {
    setBusy(true);
    setError('');
    setNotice('');
    try {
      const { error: err } = await supabase.auth.signInWithOAuth({
        provider: 'google',
        options: { redirectTo: siteUrl },
      });
      if (err) throw err;
    } catch {
      setError(t('googleSignInFailed'));
      setBusy(false);
    }
  }

  return (
    <div className="center-page">
      <form className="card narrow auth" onSubmit={submit}>
        <div className="brand-big">
          <img src="/icon.svg" alt="" width="48" height="48" />
          <div>
            <h1>{APP.name}</h1>
            <p className="muted">{t('tagline')}</p>
          </div>
        </div>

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

        {mode !== 'reset' && <button type="button" className="btn wide" disabled={busy} onClick={continueWithGoogle}>
          {t('continueWithGoogle')}
        </button>}

        <div className="auth-links">
          {mode !== 'signin' && <button type="button" className="link" onClick={() => switchTo('signin')}>{t('haveAccount')}</button>}
          {mode !== 'signup' && <button type="button" className="link" onClick={() => switchTo('signup')}>{t('createAccountLink')}</button>}
          {mode === 'signin' && <button type="button" className="link" onClick={() => switchTo('reset')}>{t('forgot')}</button>}
        </div>
      </form>
      <p className="auth-legal small muted"><a href="#/terms">{t('termsTitle')}</a> · <a href="#/privacy">{t('privacyTitle')}</a></p>
      <a className="auth-get-app" href="#/download"><img src="/icon.svg" alt="" /> {t('dl_barTitle')}</a>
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
        <button type="button" className="link" disabled={busy} onClick={() => supabase.auth.signOut()}>{t('signOut')}</button>
      </form>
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
