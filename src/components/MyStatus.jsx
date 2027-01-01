import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { viewAs } from '../lib/viewAs.js';
import { morning, setMyStatus, untilText, useQuietUntil } from '../lib/myStatus.js';
import { Sheet } from './apps/Shared.jsx';

const LOOK = { auto: '#31c653', dnd: '#ff453a', away: '#f5a623', invisible: '#8e8e93' };
const shown = (s) => (LOOK[s] ? s : 'auto');

/** Online, Do not disturb (for a while or until you turn it off), Idle or Invisible. */
export function StatusChoices() {
  const t = useT();
  const { me, refreshMe } = useApp();
  const until = useQuietUntil(), now = shown(me.status);
  const [busy, setBusy] = useState(false);
  async function set(status, end) {
    if (busy) return;
    setBusy(true);
    const error = await setMyStatus(supabase, status, end);
    if (error) showError(error); else await refreshMe();
    setBusy(false);
  }
  return (
    <div className="ms-list" role="radiogroup" aria-label={t('yourStatus')}>
      {Object.keys(LOOK).map((k) => (
        <div key={k}>
          <button type="button" role="radio" aria-checked={now === k} className="ms-row" onClick={() => set(k)}>
            <i style={{ '--dot': LOOK[k] }} /><span><strong>{t(`ms_${k}`)}</strong><span className="muted small">{t(`ms_${k}_hint`)}</span></span><b className={now === k ? 'on' : ''} />
          </button>
          {k === 'dnd' && now === 'dnd' && <div className="ms-times">
            <button type="button" className={`chip ${until ? '' : 'on'}`} onClick={() => set('dnd')}>{t('ms_always')}</button>
            {[1, 3].map((n) => <button key={n} type="button" className="chip" onClick={() => set('dnd', Date.now() + n * 36e5)}>{t(`ms_h${n}`)}</button>)}
            <button type="button" className="chip" onClick={() => set('dnd', morning())}>{t('ms_morning')}</button>
            {until && <p className="small">{t('ms_ends', { until: untilText(until, t) })}</p>}
          </div>}
        </div>
      ))}
    </div>
  );
}

export function StatusSheet({ onClose }) {
  const t = useT();
  return <Sheet title={t('yourStatus')} onClose={onClose}><StatusChoices /></Sheet>;
}

/** The status in the menu under your picture. */
export function StatusRow({ onOpen, className = 'menu-icon-row menu-sep' }) {
  const t = useT();
  const { me } = useApp();
  if (me.is_page || viewAs) return null;
  return <button type="button" className={className} onClick={onOpen}><i className="ms-dot" style={{ '--dot': LOOK[shown(me.status)] }} /> {t(`ms_${shown(me.status)}`)}</button>;
}

/** Above the chats while "Do not disturb" is on, so nobody forgets it. */
export function QuietLine() {
  const t = useT();
  const { me, refreshMe } = useApp();
  const until = useQuietUntil();
  const [open, setOpen] = useState(false);
  const [off, setOff] = useState(false); // gone at once, back if the server says no
  useEffect(() => setOff(false), [me.status]);
  if (me.status !== 'dnd' || off || viewAs) return null;
  return (
    <div className="ms-quiet">
      <button type="button" onClick={() => setOpen(true)}><i className="ms-dot" style={{ '--dot': LOOK.dnd }} /> <strong>{t('ms_dnd')} {untilText(until, t)}</strong></button>
      <button type="button" className="btn" onClick={async () => { setOff(true); const error = await setMyStatus(supabase, 'auto'); if (error) { setOff(false); showError(error); } else refreshMe(); }}>{t('ms_off')}</button>
      {open && <StatusSheet onClose={() => setOpen(false)} />}
    </div>
  );
}
