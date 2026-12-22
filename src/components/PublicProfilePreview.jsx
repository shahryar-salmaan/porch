import { useEffect, useState } from 'react';
import Auth from './Auth.jsx';
import { useT } from '../lib/i18n.jsx';

export default function PublicProfilePreview({ username }) {
  const t = useT();
  const [result, setResult] = useState({ state: 'loading' });
  const [signIn, setSignIn] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    const base = import.meta.env.VITE_SUPABASE_URL.replace(/\/$/, '');
    const endpoint = `${base}/functions/v1/public-profile-preview?username=${encodeURIComponent(username)}`;
    fetch(endpoint, { credentials: 'omit', cache: 'no-store', signal: controller.signal })
      .then(async (response) => {
        if (response.status === 404) return { state: 'missing' };
        if (!response.ok) return { state: 'error' };
        return { state: 'ready', profile: await response.json() };
      })
      .then((next) => { if (!controller.signal.aborted) setResult(next); })
      .catch(() => { if (!controller.signal.aborted) setResult({ state: 'error' }); });
    return () => controller.abort();
  }, [username, attempt]);

  if (signIn) return <Auth />;
  const { state, profile } = result;
  return (
    <main className="center-page">
      <article className="card narrow form">
        <p className="muted small">{t('publicPreview')}</p>
        {state === 'loading' && <p role="status">{t('loading')}</p>}
        {state === 'missing' && <h1>{t('publicPreviewMissing')}</h1>}
        {state === 'error' && <>
          <p role="status">{t('loadFailed')}</p>
          <button className="btn" onClick={() => { setResult({ state: 'loading' }); setAttempt((n) => n + 1); }}>
            {t('tryAgain')}
          </button>
        </>}
        {state === 'ready' && <>
          {profile.avatar_url && <img src={profile.avatar_url} alt="" width="72" height="72"
            referrerPolicy="no-referrer" style={{ borderRadius: '50%', objectFit: 'cover' }} />}
          <h1>{profile.display_name}</h1>
          <p className="muted">@{profile.username}</p>
          {profile.bio && <p style={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>{profile.bio}</p>}
        </>}
        <button className="btn primary" onClick={() => setSignIn(true)}>{t('signIn')}</button>
      </article>
    </main>
  );
}
