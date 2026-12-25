import { useEffect, useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { clock, showDay } from '../../lib/apps/dates.js';
import { METHODS, MOST_MINE, NONE, PRAYERS, avoidTimes, chosenMethod, cityNow, currentWaqt, methodOf, nextPrayer, readCity, readMine, readShafi, savePrayer, timesOf, wallClock, waqts } from '../../lib/apps/prayer.js';
import { allCities, guessCity, searchCities } from '../../lib/apps/cities.js';
import { showError } from '../../lib/feedback.jsx';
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
  const [picking, setPicking] = useState(false);
  const [, refresh] = useState(0);
  const shafi = readShafi(city), method = chosenMethod() || methodOf(city.country);
  useEffect(() => { guessCity().then((found) => found && setCity(readCity()), () => {}); }, []);
  const now = cityNow(city.zone, useMinute());
  const times = timesOf(now.day, city, shafi);
  const parts = waqts(now.day, city, shafi), avoid = avoidTimes(now.day, city, shafi);
  const current = currentWaqt(now, city, shafi), next = nextPrayer(now, city, shafi);
  const bad = avoid.find((a) => now.wall >= a.start && now.wall < a.end);
  return (
    <>
      <AppHead title={t('ma_prayer')} />
      <section className="prayer-card">
        <button type="button" className="prayer-city" aria-expanded={picking} onClick={() => setPicking(!picking)}>{t('ma_cityChange', { name: city.name })}</button>
        <div>{t('ma_next', { name: next.name })}</div>
        <div className="prayer-big">{show(next.start)}</div>
        <div>{untilText(next.start - now.wall, t)}</div>
        {current && <strong>{t('ma_nowWaqt', { name: current.name, time: show(current.end) })}</strong>}
        {bad && <strong className="prayer-bad">{t('ma_avoidNow', { name: t(`ma_${bad.name}`), time: show(bad.end) })}</strong>}
        <div className="prayer-foot"><span>{t('ma_sehri', { time: clock(hm(times[0])) })}</span><span>{t('ma_iftar', { time: clock(hm(times[4])) })}</span><span>{showDay(now.day, { weekday: 'long', day: 'numeric', month: 'long' }, t.lang)}</span></div>
      </section>
      {picking && <CityPicker city={city} onPick={(c) => { savePrayer('place', JSON.stringify(c)); savePrayer('mine', null); setCity(c); setPicking(false); }} />}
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
      <label className="radio card"><input type="checkbox" className="ma-check" checked={shafi} onChange={(e) => { savePrayer('shafi', e.target.checked ? '1' : '0'); refresh((n) => n + 1); }} /><span><strong>{t('ma_shafi')}</strong><br /><span className="muted small">{t('ma_shafiHelp')}</span></span></label>
      <label className="card ma-form prayer-method"><strong>{t('ma_method')}</strong>
        <select value={chosenMethod()?.key || ''} onChange={(e) => { savePrayer('method', e.target.value || null); savePrayer('mine', null); refresh((n) => n + 1); }}>
          <option value="">{t('ma_methodAuto', { name: methodOf(city.country).label })}</option>
          {METHODS.map((m) => <option key={m.key} value={m.key}>{m.label}</option>)}
        </select>
        <span className="muted small">{t('ma_methodNow', { fajr: method.fajr, isha: method.ishaMinutes ? t('ma_ishaMinutes', { n: method.ishaMinutes }) : `${method.isha}°` })}</span>
      </label>
      <MatchMosque times={times} onChange={() => refresh((n) => n + 1)} />
      <p className="muted small">{t('ma_prayerHelp')}</p>
    </>
  );
}

/** A mosque's own times are often a few minutes off the calculated ones: here you make them the same. */
function MatchMosque({ times, onChange }) {
  const t = useT();
  const mine = readMine();
  const save = (m) => { savePrayer('mine', m.some(Boolean) ? m.join(',') : null); onChange(); };
  const add = (i, by) => save(mine.map((n, j) => (j === i ? n + by : n)));
  return (
    <details className="card prayer-mine">
      <summary><strong>{t('ma_mine')}</strong><span className="muted small">{PRAYERS.map((p, i) => mine[i] && `${p} ${mine[i] > 0 ? '+' : ''}${mine[i]}`).filter(Boolean).join(', ') || t('ma_mineNone')}</span></summary>
      <p className="muted small">{t('ma_mineHelp')}</p>
      {PRAYERS.map((p, i) => (
        <div key={p} className="row">
          <span className="grow">{p}</span><strong>{clock(hm(times[i]))}</strong>
          <button type="button" className="btn small" aria-label={t('ma_earlier', { name: p })} disabled={mine[i] <= -MOST_MINE} onClick={() => add(i, -1)}>−</button>
          <span className="n">{mine[i] > 0 ? '+' : ''}{mine[i]}</span>
          <button type="button" className="btn small" aria-label={t('ma_later', { name: p })} disabled={mine[i] >= MOST_MINE} onClick={() => add(i, 1)}>+</button>
        </div>
      ))}
      {mine.some(Boolean) && <button type="button" className="btn small" onClick={() => save(NONE)}>{t('ma_mineReset')}</button>}
    </details>
  );
}

/** Any city in the world: search, or open the country. */
function CityPicker({ city, onPick }) {
  const t = useT();
  const [all, setAll] = useState([]);
  const [typed, setTyped] = useState('');
  const [land, setLand] = useState(null);
  useEffect(() => { allCities().then(setAll, showError); }, []);
  const home = all.find((c) => c.code === city.country), open = land || (typed ? null : home);
  const row = (c, small) => (
    <button key={`${c.name}${c.lat}${c.lng}`} type="button" className={c.name === city.name && c.country === city.country ? 'on' : ''} onClick={() => onPick(c)}>
      <span>{c.name}</span>{small && <span className="muted small">{small}</span>}
    </button>
  );
  const found = typed ? searchCities(all, typed) : [];
  return (
    <section className="card city-picker">
      <input type="search" autoFocus value={typed} maxLength={40} placeholder={t('ma_citySearch')} aria-label={t('ma_citySearch')} onChange={(e) => { setTyped(e.target.value); setLand(null); }} />
      <div className="city-list">
        {typed ? found.map((f) => row(f.city, f.country)) : open && (
          <>
            <h4>{open.name}</h4>
            {(land ? open.places : open.places.slice(0, 6)).map((p) => row(p.city))}
            {land ? <button type="button" onClick={() => setLand(null)}>← {t('ma_allCountries')}</button>
              : open.places.length > 6 && <button type="button" onClick={() => setLand(open)}>{t('ma_allIn', { name: open.name })} ›</button>}
          </>
        )}
        {typed && all.length > 0 && !found.length && <p className="muted small">{t('ma_noCity')}</p>}
        {!typed && !land && all.length > 0 && <><h4>{t('ma_allCountries')}</h4>{all.map((c) => <button key={c.code} type="button" onClick={() => setLand(c)}><span>{c.name}</span><span className="muted">›</span></button>)}</>}
      </div>
      <p className="muted small">{t('ma_cityFrom')}</p>
    </section>
  );
}
