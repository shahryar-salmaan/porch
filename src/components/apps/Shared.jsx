import { createPortal } from 'react-dom';
import { useEffect } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { addMonths, monthName } from '../../lib/apps/dates.js';
import { Icon } from '../Icons.jsx';
import { LoadFailed } from '../Bits.jsx';

/** The top of a mini app: back, its name, and its buttons. */
export function AppHead({ title, back = '#/apps', onBack, children }) {
  const t = useT();
  return (
    <div className="ma-head">
      {onBack ? <button type="button" className="icon-btn" onClick={onBack} aria-label={t('back')}><Icon name="arrowBack" size={22} /></button> : <a className="icon-btn" href={back} aria-label={t('back')}><Icon name="arrowBack" size={22} /></a>}
      <h2 className="grow">{title}</h2>
      {children}
    </div>
  );
}

export function Sheet({ title, onClose, children, className = '' }) {
  const t = useT();
  useEffect(() => {
    // Escape on a question over this sheet answers the question, and leaves the sheet open
    const onKey = (e) => { if (e.key === 'Escape' && !document.querySelector('.modal-backdrop')) onClose(); };
    window.addEventListener('keydown', onKey, true);
    return () => window.removeEventListener('keydown', onKey, true);
  }, [onClose]);
  // on the page itself: opened from the top bar's menu it was shut in there
  return createPortal(
    <div className="sheet-backdrop" onClick={onClose}>
      <div className={`sheet card ma-sheet ${className}`} onClick={(e) => e.stopPropagation()} role="dialog" aria-modal="true" aria-label={title}>
        <div className="row">
          <h3 className="grow">{title}</h3>
          <button type="button" className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        {children}
      </div>
    </div>,
    document.body,
  );
}

/** Pick one: [[value, label, icon?]...] */
export function Chips({ options, value, onPick, label }) {
  return (
    <div className="chip-row ma-chips" role="group" aria-label={label}>
      {options.map(([v, text, icon]) => (
        <button key={String(v)} type="button" className={`chip ${value === v ? 'on' : ''}`} aria-pressed={value === v} onClick={() => onPick(v)}>
          {icon && <Icon name={icon} size={16} />} {text}
        </button>
      ))}
    </div>
  );
}

export function MonthBar({ month, onMonth, max }) {
  const t = useT();
  return (
    <div className="ma-month">
      <button type="button" className="icon-btn" aria-label={t('ma_prevMonth')} onClick={() => onMonth(addMonths(month, -1))}><Icon name="left" size={22} /></button>
      <strong>{monthName(month, t.lang)}</strong>
      <button type="button" className="icon-btn" aria-label={t('ma_nextMonth')} disabled={Boolean(max) && month >= max} onClick={() => onMonth(addMonths(month, 1))}><Icon name="right" size={22} /></button>
    </div>
  );
}

export function Empty({ icon, tint, title, children }) {
  return (
    <div className="ma-empty">
      <span style={{ color: tint }}><Icon name={icon} size={56} strokeWidth={1.4} /></span>
      <strong>{title}</strong>
      {children && <p className="muted small">{children}</p>}
    </div>
  );
}

/** Loading, or why it failed; nothing once the rows are here. */
export function Waiting({ of }) {
  const t = useT();
  const bad = of.find((r) => r.error && !r.ready);
  if (bad) return <LoadFailed error={bad.error} onRetry={() => of.forEach((r) => r.error && r.retry())} />;
  return of.every((r) => r.ready) ? null : <p className="muted center">{t('loading')}</p>;
}
