import { useEffect } from 'react';
import { useT } from '../lib/i18n.jsx';
import { toast } from '../lib/feedback.jsx';
import { MOST_PICKED, pickedCan } from '../lib/pickMessages.js';
import { Icon } from './Icons.jsx';

/** Lies over a message while picking, so a click picks it instead of opening its photo or link. The tick stands on its free side. */
export function PickOver({ on, onPick }) {
  const t = useT();
  return (
    <button type="button" className={`msg-pick ${on ? 'on' : ''}`} role="checkbox" aria-checked={on} aria-label={t('pickMessage')} onClick={onPick}>
      <span className="msg-pick-tick">{on && <Icon name="check" size={15} />}</span>
    </button>
  );
}

/** Stands in the message box's place while picking. What can't be done with these messages is pale, and says why. */
export function PickBar({ picked, meId, onStop, onCopy, onForward, onUnsend }) {
  const t = useT();
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') onStop(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onStop]);
  const can = pickedCan(picked, meId);
  const action = (key, icon, label, why, run) => (
    <button type="button" className={`pick-action ${key} ${can[key] ? '' : 'pale'}`} onClick={() => (can[key] ? run() : toast(t(why)))}>
      <Icon name={icon} size={20} /><span>{t(label)}</span>
    </button>
  );
  return (
    <div className="pick-bar">
      <button type="button" className="btn icon-only" onClick={onStop} aria-label={t('pickStop')}><Icon name="close" size={20} /></button>
      <strong className="grow" aria-live="polite">{t('pickCount', { n: picked.length })}</strong>
      {action('copy', 'copy', 'copy', 'pickNoWords', onCopy)}
      {action('forward', 'send', 'forward', 'pickNoForward', onForward)}
      {action('unsend', 'trash', 'pickUnsend', 'pickNoUnsend', onUnsend)}
    </div>
  );
}

export const tooManyPicked = (t) => toast(t('pickMost', { n: MOST_PICKED }));
