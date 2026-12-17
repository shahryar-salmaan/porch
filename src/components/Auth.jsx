import { useState } from 'react';
import { supabase, siteUrl } from '../supabase.js';
import { APP } from '../config.js';
import { friendlyError } from '../lib/util.js';
import { useT } from '../lib/i18n.jsx';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';

export default function Auth() {
  const t = useT();
  const [mode, setMode] = useState('signin'); // signin | signup | reset
  const [form, setForm] = useState({ email: '', password: '', invite: '', username: '', name: '' });
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const switchTo = (m) => {
    setMode(m);
    setError('');
    setNotice('');
  };

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    setNotice('');
    try {
      if (mode === 'signin') {
        const { error: err } = await supabase.auth.signInWithPassword({
          email: form.email.trim(),
          password: form.password,
        });
        if (err) throw err;
      } else if (mode === 'signup') {
        const username = form.username.trim().toLowerCase();
        const invite = form.invite.trim().toUpperCase();
        const { data: problem, error: rpcErr } = await supabase.rpc('check_signup', {
          p_code: invite,
          p_username: username,
        });
        if (rpcErr) throw rpcErr;
        if (problem) throw new Error(t(`err_${problem}`));
        if (form.password.length < 8) throw new Error(t('pwShort'));

        const { data, error: err } = await supabase.auth.signUp({
          email: form.email.trim(),
          password: form.password,
          options: {
            data: { invite_code: invite, username, display_name: form.name.trim() || username },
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
      setError(friendlyError(err));
    } finally {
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
              {t('inviteCode')}
              <input value={form.invite} onChange={set('invite')} required autoCapitalize="characters" />
            </label>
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

        {mode !== 'reset' && (
          <label>
            {t('password')}
            <input
              type="password"
              value={form.password}
              onChange={set('password')}
              required
              minLength={mode === 'signup' ? 8 : undefined}
              autoComplete={mode === 'signup' ? 'new-password' : 'current-password'}
            />
          </label>
        )}

        {mode === 'signup' && <p className="small muted">{t('inviteOnly')}</p>}

        {error && <p className="error">{error}</p>}
        {notice && <p className="notice">{notice}</p>}

        <button className="btn primary wide" disabled={busy}>
          {busy ? t('pleaseWait') : mode === 'signin' ? t('signIn') : mode === 'signup' ? t('createAccount') : t('sendReset')}
        </button>

        <div className="auth-links">
          {mode !== 'signin' && <button type="button" className="link" onClick={() => switchTo('signin')}>{t('haveAccount')}</button>}
          {mode !== 'signup' && <button type="button" className="link" onClick={() => switchTo('signup')}>{t('haveInvite')}</button>}
          {mode === 'signin' && <button type="button" className="link" onClick={() => switchTo('reset')}>{t('forgot')}</button>}
        </div>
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
    if (err) setError(err.message);
    else onDone();
  }

  return (
    <div className="center-page">
      <form className="card narrow auth" onSubmit={submit}>
        <h2>{t('newPassword')}</h2>
        <label>
          {t('newPasswordLabel')}
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password" />
        </label>
        {error && <p className="error">{error}</p>}
        <button className="btn primary wide" disabled={busy}>{t('savePassword')}</button>
      </form>
    </div>
  );
}
