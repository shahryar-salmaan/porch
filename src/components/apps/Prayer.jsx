import { useEffect, useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { clock, showDay } from '../../lib/apps/dates.js';
import { CITIES, PRAYERS, avoidTimes, cityNow, currentWaqt, nextPrayer, readCity, readShafi, savePrayer, timesOf, wallClock, waqts } from '../../lib/apps/prayer.js';
import { AppHead } from './Shared.jsx';

const show = (wall) => clock(wallClock(wall));
const hm = (minutes) => `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`;
export function untilText(minutes, t) {
  const h = Math.floor(minutes / 60), m = minutes % 60;
  return minutes <= 0 ? t('ma_now') : h === 0 ? t('ma_inMin', { m }) : m === 0 ? t('ma_inHour', { h }) : t('ma_inHourMin', { h, m });
}
/** The time now, again at every new minute. */
export function useMinute() {
  const [now, setNow] = useState(Date.now);
  useEffect(() => { const timer = setTimeout(() => setNow(Date.now()), 60050 - (now % 60000)); return () => clearTimeout(timer); }, [now]);
  return now;
}

export default function Prayer() {
  const t = useT();
  const [city, setCity] = useState(readCity);
  const [shafi, setShafi] = useState(readShafi);
  const now = cityNow(city.zone, useMinute());
  const times = timesOf(now.day, city, shafi);
  const parts = waqts(now.day, city, shafi), avoid = avoidTimes(now.day, city, shafi);
  const current = currentWaqt(now, city, shafi), next = nextPrayer(now, city, shafi);
  const bad = avoid.find((a) => now.wall >= a.start && now.wall < a.end);
  return (
    <>
      <AppHead title={t('ma_prayer')} />
      <section className="prayer-card">
        <label className="prayer-city">{t('ma_city')}
          <select value={city.name} onChange={(e) => { const c = CITIES.find((x) => x.name === e.target.value); setCity(c); savePrayer('city', c.name); }}>
            {CITIES.map((c) => <option key={c.name}>{c.name}</option>)}
          </select>
        </label>
        <div>{t('ma_next', { name: next.name })}</div>
        <div className="prayer-big">{show(next.start)}</div>
        <div>{untilText(next.start - now.wall, t)}</div>
        {current && <strong>{t('ma_nowWaqt', { name: current.name, time: show(current.end) })}</strong>}
        {bad && <strong className="prayer-bad">{t('ma_avoidNow', { name: t(`ma_${bad.name}`), time: show(bad.end) })}</strong>}
        <div className="prayer-foot"><span>{t('ma_sehri', { time: clock(hm(times[0])) })}</span><span>{t('ma_iftar', { time: clock(hm(times[4])) })}</span><span>{showDay(now.day, { weekday: 'long', day: 'numeric', month: 'long' }, t.lang)}</span></div>
      </section>
      <section className="card prayer-list">
        {PRAYERS.map((name, i) => {
          const w = parts.find((x) => x.name === name);
          const inside = w && now.wall >= w.start && now.wall < w.end;
          return (
            <div key={name} className={`row ${inside ? 'now' : ''}`}>
              <span className="grow"><strong>{name}</strong>{inside && <em>{t('ma_now')}</em>}<span className="muted small">{w ? `${show(w.start)} – ${show(w.end)}` : t('ma_fajrEnds')}</span></span>
              <strong>{clock(hm(times[i]))}</strong>
            </div>
          );
        })}
      </section>
      <section className="card">
        <h3>{t('ma_avoid')}</h3>
        {avoid.map((a) => <div key={a.name} className="row between"><span>{t(`ma_${a.name}`)}</span><span className="muted">{show(a.start)} – {show(a.end)}</span></div>)}
      </section>
      <label className="radio card"><input type="checkbox" className="ma-check" checked={shafi} onChange={(e) => { setShafi(e.target.checked); savePrayer('shafi', e.target.checked ? '1' : '0'); }} /><span><strong>{t('ma_shafi')}</strong><br /><span className="muted small">{t('ma_shafiHelp')}</span></span></label>
      <p className="muted small">{t('ma_prayerHelp')}</p>
    </>
  );
}
