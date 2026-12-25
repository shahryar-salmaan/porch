import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { countedFrom, spent } from '../lib/spent.js';
import { Icon } from './Icons.jsx';

// Owner only (the database checks): how much one person uses Porch (migration 131).
// Numbers, never whom they write to: that is in an investigation, with a reason.

export function usePersonStats(id, on = true) {
  const [stats, setStats] = useState(null);
  useEffect(() => {
    if (!on) return;
    let alive = true;
    supabase.rpc('owner_person_stats', { p_profile: id }).then(({ data, error }) => { if (alive && !error) setStats({ id, ...data }); }, () => {});
    return () => { alive = false; };
  }, [id, on]);
  return stats?.id === id ? stats : null;
}

/** On a profile: "Very active · 5h 12m this week". A click opens all the numbers under it. */
export function OwnerGlance({ id }) {
  const t = useT();
  const s = usePersonStats(id);
  const [open, setOpen] = useState(false);
  if (!s?.level) return null;
  return (
    <>
      <button type="button" className="glance" aria-expanded={open} onClick={() => setOpen(!open)}>
        <span className={`level-dot ${s.level}`} /> {t(`lvl_${s.level}`)} · {t('lvl_week', { time: s.week >= 60 ? spent(s.week) : t('lvl_none') })}
        <Icon name="chevron" size={15} className={open ? 'up' : 'down'} />
      </button>
      {open && <PersonNumbers s={s} />}
    </>
  );
}

export function PersonNumbers({ s }) {
  const t = useT();
  const days = s.by_day || [];
  const most = Math.max(1, ...days.map((d) => d.minutes));
  const from = countedFrom(s.since);
  const time = (n) => (n >= 60 ? spent(n) : '0m');
  const number = (value, label, hot) => <div className={hot ? 'hot' : ''}><strong>{value}</strong><span className="muted small">{t(label)}</span></div>;
  return (
    <section className="person-numbers">
      {s.level && (
        <>
          <div className="pn-head">
            <span className={`level-dot ${s.level}`} /><strong className="grow">{t(`lvl_${s.level}`)}</strong>
            <span className="small muted">{s.here ? t('adm_activeHere') : s.seen_at ? t('lvl_last', { when: t.ago(s.seen_at) }) : t('lvl_never')}</span>
          </div>
          <div className="pn-row">{number(time(s.today), 'adm_spanDay')}{number(time(s.week), 'lvl_7')}{number(time(s.month), 'lvl_30')}</div>
          {days.length > 0 && (
            <div className="pn-days" role="img" aria-label={days.map((d) => `${d.day}: ${d.minutes}m`).join(', ')}>
              {days.map((d) => <span key={d.day} title={`${d.day}: ${d.minutes}m`} className={d.minutes ? '' : 'none'} style={{ height: d.minutes ? `${Math.max(10, (d.minutes / most) * 100)}%` : 2 }} />)}
            </div>
          )}
          <p className="small muted">{t('lvl_days', { n: s.days_week })}{s.rank ? ` · ${t('lvl_rank', { n: s.rank })}` : ''}</p>
        </>
      )}
      <p className="small muted pn-last">{t('lvl_last30')}</p>
      <div className="pn-row">
        {number(t.num(s.messages), 'lvl_messages')}{number(t.num(s.posts), 'lvl_posts')}{number(t.num(s.comments), 'lvl_comments')}
        {number(t.num(s.chats), 'lvl_chats')}{number(t.num(s.likes), 'lvl_likes')}{number(t.num(s.reports), 'lvl_reports', s.reports > 0)}
      </div>
      {s.level && from && <p className="small muted">{t('lvl_since', { date: t.date(`${from}T00:00:00`) })}</p>}
    </section>
  );
}
