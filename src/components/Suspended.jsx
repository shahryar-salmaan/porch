import { useEffect, useState } from 'react';
import { Icon } from './Icons.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { toast } from '../lib/feedback.jsx';
import { friendlyError } from '../lib/util.js';
import { limitTitle } from '../lib/limits.js';

// One calm line at the top for a ban, a suspension or a limit. Why, what still works and the appeal open with a click.
export function SuspendedLine({ item, onChanged }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (!open) return undefined;
    const esc = (e) => e.key === 'Escape' && setOpen(false);
    window.addEventListener('keydown', esc);
    return () => window.removeEventListener('keydown', esc);
  }, [open]);
  const title = limitTitle(item);
  const until = item.until && new Date(item.until).toLocaleString(t.lang, { day: 'numeric', month: 'long', year: 'numeric', hour: 'numeric', minute: '2-digit' });
  return (
    <>
      <button type="button" className="suspended-line" onClick={() => setOpen(true)}>
        <Icon name="ban" size={20} />
        <span className="grow"><strong>{title}</strong><span>{until ? t('suspendedUntil', { date: until }) : t('suspendedSeeWhy')}</span></span>
        <Icon name="chevron" size={18} />
      </button>
      {open && (
        <div className="modal-backdrop" onClick={() => setOpen(false)}>
          <div className="modal card suspended-card" role="dialog" aria-modal="true" aria-label={title} onClick={(e) => e.stopPropagation()}>
            <h2>{title}</h2>
            <dl>
              {until && <><dt>{t('suspendedUntilWord')}</dt><dd>{until}. {t('suspendedEnds')}</dd></>}
              <dt>{t('suspendedWhy')}</dt><dd>{item.why?.trim() || t('suspendedNoReason')}</dd>
              <dt>{t('suspendedWorks')}</dt><dd>{t(item.kind === 'limit' ? 'limitWorksText' : 'suspendedWorksText')}</dd>
            </dl>
            <Appeal item={item} onChanged={onChanged} />
            <button type="button" className="btn" onClick={() => setOpen(false)}>{t('close')}</button>
          </div>
        </div>
      )}
    </>
  );
}

function Appeal({ item, onChanged }) {
  const t = useT();
  const [writing, setWriting] = useState(false);
  const [body, setBody] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const a = item.appeal;
  if (a) {
    return (
      <div className="appeal-box">
        <strong>{t(a.status === 'open' ? 'appeal_waiting' : 'appeal_stays')}</strong>
        <p>{a.status === 'open' ? t('appeal_waitingText') : a.answer}</p>
        <p className="muted small">{t('appeal_youWrote', { words: a.body })}</p>
      </div>
    );
  }
  if (!writing) {
    return (
      <div className="appeal-box">
        <strong>{t('appeal_mistake')}</strong>
        <p>{t('appeal_how')}</p>
        <button type="button" className="btn small primary" onClick={() => setWriting(true)}>{t('appeal')}</button>
      </div>
    );
  }
  async function send(e) {
    e.preventDefault();
    setBusy(true); setError('');
    const { error: failed } = await supabase.rpc('send_appeal', { p_profile: item.profile, p_body: body.trim() });
    setBusy(false);
    if (failed) return setError(friendlyError(failed));
    toast(t('appeal_sent'));
    onChanged();
  }
  return (
    <form className="appeal-box form" onSubmit={send}>
      <label><strong>{t('appeal_why')}</strong><textarea rows={4} maxLength={1000} value={body} autoFocus onChange={(e) => setBody(e.target.value)} placeholder={t('appeal_hint')} /></label>
      {error && <p className="error small">{error}</p>}
      <button className="btn small primary" disabled={busy || body.trim().length < 10}>{t('appeal_send')}</button>
    </form>
  );
}
