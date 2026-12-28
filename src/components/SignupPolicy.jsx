import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { OwnerCheck } from './OwnerTools.jsx';

export default function SignupPolicy() {
  const t = useT();
  const [status, setStatus] = useState(null);
  const [pending, setPending] = useState(null);
  const [busy, setBusy] = useState(true);
  async function run(action) {
    setBusy(true); setPending(null);
    try {
      const { data, error } = await supabase.functions.invoke('signup-policy', { body: { action } });
      if (error || typeof data?.required !== 'boolean' || typeof data?.branded !== 'boolean') throw Error();
      setStatus(data);
    } catch { setStatus(null); }
    finally { setBusy(false); }
  }
  useEffect(() => { run('read'); }, []);
  return <section className="card form">
    <h3>{t('signupTitle')}</h3>
    <p className="small muted">{t('signupQuota')}</p>
    {busy ? <p role="status">{t('pleaseWait')}</p> : !status ? <>
      <p role="alert">{t('signupProblem')}</p>
      <button className="btn" onClick={() => run('read')}>{t('tryAgain')}</button>
    </> : <>
      <strong aria-live="polite">{t(status.required ? 'signupOn' : 'signupOff')}</strong>
      {pending ? <>
        <OwnerCheck help={{ brand: 'signupBrandHelp', require: 'signupRequireHelp', skip: 'signupSkipHelp' }[pending]}
          onVerified={() => run(pending)} />
        <button className="link" onClick={() => setPending(null)}>{t('cancel')}</button>
      </> : <>
        <button className="btn" role="switch" aria-checked={status.required} aria-label={t('signupTitle')}
          disabled={!status.required && !status.branded} onClick={() => setPending(status.required ? 'skip' : 'require')}>
          {t(status.required ? 'signupSkip' : 'signupRequire')}
        </button>
        {status.branded ? <p className="small muted">{t('signupBranded')}</p> :
          <button className="btn" onClick={() => setPending('brand')}>{t('signupBrand')}</button>}
      </>}
    </>}
  </section>;
}
