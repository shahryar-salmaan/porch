import { useEffect, useState } from 'react';
import { Icon } from './Icons.jsx';
import { useT } from '../lib/i18n.jsx';

// One calm line at the top. Why, and what still works, open with a click.
export function SuspendedLine({ ban }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (!open) return undefined;
    const esc = (e) => e.key === 'Escape' && setOpen(false);
    window.addEventListener('keydown', esc);
    return () => window.removeEventListener('keydown', esc);
  }, [open]);
  const title = t(ban?.until ? 'suspendedTitle' : 'bannedTitle');
  const until = ban?.until && new Date(ban.until).toLocaleString(t.lang, { day: 'numeric', month: 'long', year: 'numeric', hour: 'numeric', minute: '2-digit' });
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
              <dt>{t('suspendedWhy')}</dt><dd>{ban?.reason?.trim() || t('suspendedNoReason')}</dd>
              <dt>{t('suspendedWorks')}</dt><dd>{t('suspendedWorksText')}</dd>
            </dl>
            <button type="button" className="btn" onClick={() => setOpen(false)}>{t('close')}</button>
          </div>
        </div>
      )}
    </>
  );
}
