import { useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { POWER_DAYS, POWER_GROUPS, powersFor, turnPower } from '../lib/staffPowers.js';
import { Icon } from './Icons.jsx';
import { Sheet } from './apps/Shared.jsx';

/** The owner's choices for one person on the team, in groups: a switch for a whole group, each power by itself when opened. */
export function StaffPowers({ person, onClose, onSaved }) {
  const t = useT();
  const [on, setOn] = useState(() => new Set(person.permissions));
  const [days, setDays] = useState(person.most_days ?? 30);
  const [open, setOpen] = useState(null);
  const [busy, setBusy] = useState(false);
  const usual = new Set(person.usual);
  const same = (list) => on.size === list.length && list.every((x) => on.has(x));
  async function save() {
    setBusy(true);
    const { error } = await supabase.rpc('set_staff_powers', { p_profile: person.profile_id, p_powers: same(person.usual) ? null : [...on], p_most_days: days });
    setBusy(false);
    if (error) return showError(error);
    toast(t('adm_powersSaved'));
    onSaved();
  }
  return (
    <Sheet title={person.display_name} onClose={onClose} className="powers-sheet">
      <p className="muted small">{t(`job_${person.role}`)}. {t('adm_powersNote')}</p>
      <div className="power-groups">
        {POWER_GROUPS.map(([group, icon, all]) => {
          const keys = powersFor(all, person.role); const given = keys.filter((k) => on.has(k)); const isOpen = open === group;
          return (
            <section key={group} className="power-group">
              <div className="power-head">
                <button type="button" aria-expanded={isOpen} onClick={() => setOpen(isOpen ? null : group)}>
                  <Icon name={icon} size={20} />
                  <span><strong>{t(`powers_${group}`)}</strong><small>{!given.length ? t('powers_none') : given.length === keys.length ? t('powers_all') : given.map((k) => t(`power_${k}`)).join(', ')}</small></span>
                  <Icon name="chevron" size={18} className={isOpen ? 'turned' : ''} />
                </button>
                <input type="checkbox" className="switch" aria-label={t(`powers_${group}`)} checked={given.length > 0} disabled={busy}
                  onChange={(e) => setOn(keys.reduce((now, k) => turnPower(now, k, e.target.checked), on))} />
              </div>
              {isOpen && keys.map((k) => {
                const hint = t(`power_${k}_hint`);
                return (
                  <label key={k} className="set-row">
                    <span className="grow"><strong>{t(`power_${k}`)}</strong>
                      <small>{[hint === `power_${k}_hint` ? '' : hint, on.has(k) === usual.has(k) ? '' : t(on.has(k) ? 'powers_given' : 'powers_taken')].filter(Boolean).join('. ')}</small></span>
                    <input type="checkbox" className="switch" checked={on.has(k)} disabled={busy} onChange={(e) => setOn(turnPower(on, k, e.target.checked))} />
                  </label>
                );
              })}
              {isOpen && group === 'people' && (on.has('users.restrict') || on.has('users.suspend')) && (
                <div className="power-days">
                  <strong>{t('powers_longest')}</strong>
                  <small className="muted">{days === 30 ? t('powers_longestUsual') : t(days === 1 ? 'powers_upTo1' : 'powers_upTo', { n: days })}</small>
                  <div className="chip-row">{POWER_DAYS.map((d) => <button key={d} type="button" className={`chip ${days === d ? 'on' : ''}`} aria-pressed={days === d} disabled={busy} onClick={() => setDays(d)}>{d}</button>)}</div>
                </div>
              )}
            </section>
          );
        })}
      </div>
      <div className="power-foot">
        <button type="button" className="btn" disabled={busy || (same(person.usual) && days === 30)} onClick={() => { setOn(new Set(person.usual)); setDays(30); }}>{t('adm_powersUsual')}</button>
        <button type="button" className="btn primary" disabled={busy || (same(person.permissions) && days === (person.most_days ?? 30))} onClick={save}>{t('save')}</button>
      </div>
    </Sheet>
  );
}
