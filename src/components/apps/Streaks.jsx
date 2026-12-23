import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, toast } from '../../lib/feedback.jsx';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { clock, isoDay, isoTime, monthGrid, showDay } from '../../lib/apps/dates.js';
import * as S from '../../lib/apps/streaks.js';
import { money } from '../../lib/apps/wallet.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Chips, MonthBar, Sheet, Waiting } from './Shared.jsx';

// Common things people quit (the name is saved, and can be changed).
const IDEAS = [['🚭', 'Smoking'], ['🍺', 'Alcohol'], ['💊', 'Drugs'], ['🙈', 'Adult content'], ['📱', 'Social media'], ['🎰', 'Gambling'], ['🎮', 'Gaming'], ['🍬', 'Sugar'], ['🍔', 'Junk food'], ['☕', 'Caffeine'], ['💸', 'Impulse buying']];
const EMOJI = ['🚭', '🍺', '💊', '🙈', '📱', '🎰', '🎮', '🍬', '🍔', '☕', '💸', '🌿', '💪', '🌱', '⭐', '🔥'];
const MOODS = ['😞', '😕', '😐', '🙂', '😄'];
const DAY = 86400000;
const two = (n) => String(n).padStart(2, '0');
const local = (iso) => { const d = new Date(iso); return `${isoDay(d)}T${isoTime(d)}`; };

/** A private counter for people quitting something. Only you ever see it, the owner's view included. */
export default function Streaks({ sub }) {
  const t = useT();
  const { me } = useApp();
  const streaks = useRows('mini_streaks', me.id), logs = useRows('mini_streak_logs', me.id);
  const [now, setNow] = useState(Date.now);
  useEffect(() => { const timer = setInterval(() => setNow(Date.now()), 1000); return () => clearInterval(timer); }, []);
  const [editing, setEditing] = useState(null);
  const [checking, setChecking] = useState(null);
  const [help, setHelp] = useState(false);
  const close = useCallback(() => { setEditing(null); setChecking(null); setHelp(false); }, []);
  const ready = streaks.ready && logs.ready;
  const open = sub && streaks.rows.find((s) => s.id === sub);
  const start = (name = '', emoji = '') => setEditing({ id: newId(), name, emoji, started_at: new Date().toISOString(), reason: '', goal_days: null, daily_cost: null, reminder_time: null, color: '', archived: false, position: streaks.rows.length });
  return (
    <>
      {!ready ? <><AppHead title={t('ma_streaks')} /><Waiting of={[streaks, logs]} /></>
        : open ? <Detail s={open} logs={logs.rows} now={now} onEdit={() => setEditing(open)} onCheck={() => setChecking(open)} onHelp={() => setHelp(true)} />
          : <List streaks={streaks.rows} logs={logs.rows} now={now} onNew={start} onCheck={setChecking} onHelp={() => setHelp(true)} />}
      {editing && <Edit start={editing} isNew={!streaks.rows.some((s) => s.id === editing.id)} logs={logs.rows} onClose={close} />}
      {checking && <CheckIn s={checking} onClose={close} />}
      {help && <Help streaks={streaks.rows.filter((s) => !s.archived && s.reason)} onClose={close} />}
    </>
  );
}

function Ring({ value, size, stroke, children }) {
  const r = (size - stroke) / 2, around = 2 * Math.PI * r;
  return (
    <span className="ring" style={{ width: size, height: size }}>
      <svg width={size} height={size} aria-hidden="true"><circle cx={size / 2} cy={size / 2} r={r} strokeWidth={stroke} /><circle className="on" cx={size / 2} cy={size / 2} r={r} strokeWidth={stroke} strokeDasharray={around} strokeDashoffset={around * (1 - value)} /></svg>
      <span>{children}</span>
    </span>
  );
}

function List({ streaks, logs, now, onNew, onCheck, onHelp }) {
  const t = useT();
  const [old, setOld] = useState(false);
  const live = streaks.filter((s) => !s.archived).sort((a, b) => a.position - b.position || (a.created_at < b.created_at ? -1 : 1));
  const archived = streaks.filter((s) => s.archived);
  return (
    <>
      <AppHead title={t('ma_streaks')}>
        <button type="button" className="btn small" onClick={onHelp}><Icon name="heart" size={16} /> {t('ma_needHelp')}</button>
        {live.length > 0 && <button type="button" className="btn primary" onClick={() => onNew()}><Icon name="plus" size={18} /> {t('ma_newWord')}</button>}
      </AppHead>
      {live.length === 0 && (
        <>
          <section className="streak-hero"><span>🌱</span><h2>{t('ma_everyDay')}</h2><p>{t('ma_streaksHelp')}</p></section>
          <h3>{t('ma_quitWhat')}</h3>
          <div className="chip-row wrap-chips">{IDEAS.map(([e, n]) => <button key={n} type="button" className="chip" onClick={() => onNew(n, e)}>{e} {n}</button>)}<button type="button" className="chip" onClick={() => onNew()}><Icon name="plus" size={15} /> {t('ma_somethingElse')}</button></div>
        </>
      )}
      {live.map((s) => <Card key={s.id} s={s} logs={logs} now={now} onCheck={() => onCheck(s)} />)}
      {archived.length > 0 && <button type="button" className="link" onClick={() => setOld(!old)}>{t(old ? 'ma_hideArchived' : 'ma_showArchived', { n: archived.length })}</button>}
      {old && archived.map((s) => <Card key={s.id} s={s} logs={logs} now={now} />)}
      <p className="muted small center"><Icon name="lock" size={13} className="inline" /> {t('ma_streaksPrivate')}</p>
    </>
  );
}

function Card({ s, logs, now, onCheck = null }) {
  const t = useT();
  const length = S.current(s, logs, now), days = Math.floor(length / DAY);
  const h = Math.floor(length / 3600000), m = Math.floor(length / 60000) % 60, sec = Math.floor(length / 1000) % 60;
  return (
    <div className="card streak-card">
      <a href={`#/apps/streaks/${s.id}`}>
        <Ring value={S.progress(length)} size={64} stroke={5}>{s.emoji || '🔥'}</Ring>
        <span className="grow"><strong>{s.name}</strong><span className="streak-time"><b>{days ? t.num(days) : `${h}:${two(m)}`}</b> {days ? `${t(days === 1 ? 'ma_day' : 'ma_days')} ${two(h % 24)}:${two(m)}:${two(sec)}` : t('ma_hours')}</span>
          <span className="muted small">{t('ma_nextBest', { n: S.short(S.nextMilestone(days) * DAY, t), best: S.short(S.longest(s, logs, now), t) })}</span></span>
      </a>
      {onCheck && (S.checkedIn(s, logs) ? <span className="streak-ok">✓ {t('ma_today')}</span> : <button type="button" className="btn small" onClick={onCheck}>{t('ma_checkIn')}</button>)}
    </div>
  );
}

function Detail({ s, logs, now, onEdit, onCheck, onHelp }) {
  const t = useT();
  const today = isoDay();
  const [month, setMonth] = useState(today.slice(0, 7));
  const [slipped, setSlipped] = useState(false);
  const length = S.current(s, logs, now), days = Math.floor(length / DAY), next = S.nextMilestone(days);
  const longest = S.longest(s, logs, now), kept = S.saved(s, logs, now), checked = S.checkedIn(s, logs);
  const reached = days >= 1 && (days >= 365 ? days % 365 === 0 : S.MILESTONES.includes(days)) ? days : null;
  const mine = logs.filter((l) => l.streak_id === s.id && (l.note || l.mood || l.kind === 'relapse')).sort((a, b) => (a.happened_at < b.happened_at ? 1 : -1)).slice(0, 60);
  const stats = [['ma_longest', S.short(longest, t)], ['ma_cleanDays', t.num(S.cleanDays(s, logs))], ['ma_relapses', t.num(S.relapseCount(s, logs))], ['ma_inARow', t.num(S.checkInRun(s, logs))],
    ...(kept === null ? [] : [['ma_moneySaved', `৳${money(Math.round(kept))}`]]), ...(s.goal_days ? [['ma_goal', days >= s.goal_days ? t('ma_goalDone') : `${t.num(days)} / ${t.num(s.goal_days)}`]] : [])];
  async function archive() { await save('mini_streaks', { ...s, archived: !s.archived }); if (!s.archived) window.location.hash = '#/apps/streaks'; }
  async function removeLog(l) { if (await ask(t(l.kind === 'relapse' ? 'ma_removeRelapse' : 'ma_removeCheck'), { confirm: t('remove') })) save('mini_streak_logs', { ...l, deleted: true }); }
  const done = useCallback(() => setSlipped(false), []);
  return (
    <>
      <AppHead title={s.name} back="#/apps/streaks">
        <button type="button" className="icon-btn" aria-label={t('ma_needHelp')} title={t('ma_needHelp')} onClick={onHelp}><Icon name="heart" size={21} /></button>
        <button type="button" className="icon-btn" aria-label={t(s.archived ? 'ma_unarchive' : 'ma_archiveIt')} title={t(s.archived ? 'ma_unarchive' : 'ma_archiveIt')} onClick={archive}><Icon name={s.archived ? 'unarchive' : 'archive'} size={21} /></button>
        <button type="button" className="icon-btn" aria-label={t('edit')} title={t('edit')} onClick={onEdit}><Icon name="edit" size={20} /></button>
      </AppHead>
      <div className="streak-big">
        <Ring value={S.progress(length)} size={220} stroke={14}><span>{s.emoji || '🔥'}</span><b>{t.num(days)}</b><span className="muted">{t(days === 1 ? 'ma_dayClean' : 'ma_daysClean')}</span></Ring>
        <div className="streak-clock">{[[Math.floor(length / 3600000) % 24, 'ma_hours'], [Math.floor(length / 60000) % 60, 'ma_min'], [Math.floor(length / 1000) % 60, 'ma_sec']].map(([n, k]) => <span key={k}><b>{two(n)}</b>{t(k)}</span>)}</div>
        <p className="muted">{t('ma_toMilestone', { left: S.long(next * DAY - length, t), n: S.short(next * DAY, t) })}</p>
      </div>
      {reached && <section className="card streak-cheer"><strong>🎉 {S.short(reached * DAY, t)}!</strong><p>{t(reached > 365 ? 'ma_cheer_more' : `ma_cheer_${reached}`)}</p></section>}
      {!s.archived && <div className="ma-two"><button type="button" className="btn primary" disabled={checked} onClick={onCheck}>{t(checked ? 'ma_checked' : 'ma_daily')}</button><button type="button" className="btn" onClick={() => setSlipped(true)}>{t('ma_relapsed')}</button></div>}
      <div className="streak-stats">{stats.map(([k, v]) => <span key={k}><b>{v}</b>{t(k)}</span>)}</div>
      {s.reason && <section className="card streak-why"><strong>{t('ma_whyMine')}</strong><p>{s.reason}</p></section>}
      <h3>{t('ma_milestones')}</h3>
      <div className="streak-miles">{[...S.MILESTONES, ...(days >= 365 ? [730] : [])].map((m) => <span key={m} className={days >= m ? 'on' : ''}>{days >= m ? '🏅' : '🔒'}<b>{m >= 365 ? t('ma_yShort', { n: m / 365 }) : t('ma_dShort', { n: m })}</b></span>)}</div>
      <section className="card">
        <MonthBar month={month} onMonth={setMonth} max={today.slice(0, 7)} />
        <div className="cal small-cal">{monthGrid(month).map((d) => d.startsWith(month) ? <span key={d} className={`cal-d ${S.dayKind(s, logs, d, today)} ${d === today ? 'today' : ''}`}>{t.num(Number(d.slice(8)))}<span className="cal-dots">{S.checkedIn(s, logs, d) && <i />}</span></span> : <span key={d} />)}</div>
        <p className="streak-key small"><i className="clean" /> {t('ma_clean')} <i className="relapse" /> {t('ma_relapse')} <i className="check" /> {t('ma_checkInWord')}</p>
      </section>
      <h3>{t('ma_tries')}</h3>
      {S.attempts(s, logs, now).slice(0, 30).map((a) => <div key={a.from} className="row between ma-try"><span><strong>{S.long(a.length, t)}</strong><br /><span className="muted small">{t.date(a.from)} – {a.ongoing ? t('ma_today') : t.date(a.to)}</span></span>{a.length === longest && longest >= 3600000 && <span className="streak-best">{t('ma_best')}</span>}</div>)}
      {mine.length > 0 && <h3>{t('ma_journal')}</h3>}
      {mine.map((l) => { const d = new Date(l.happened_at); return (
        <div key={l.id} className="ma-row"><span className="wallet-emoji">{l.kind === 'relapse' ? '🌱' : MOODS[l.mood - 1] || '✅'}</span>
          <span className="ma-open"><strong>{t(l.kind === 'relapse' ? 'ma_startedAgain' : 'ma_checkedIn')}{l.urge != null && ` · ${t('ma_urges', { n: l.urge })}`}</strong><span className="muted small">{showDay(isoDay(d), { weekday: 'short', day: 'numeric', month: 'short' }, t.lang)}, {clock(isoTime(d))}</span>{l.note && <span className="note-text">{l.note}</span>}</span>
          <button type="button" className="icon-btn" aria-label={t('remove')} onClick={() => removeLog(l)}><Icon name="trash" size={17} /></button></div>
      ); })}
      {slipped && <Relapse s={s} logs={logs} onClose={done} />}
    </>
  );
}

function CheckIn({ s, onClose }) {
  const t = useT();
  const [mood, setMood] = useState(null);
  const [urge, setUrge] = useState(0);
  const [note, setNote] = useState('');
  function done(e) {
    e.preventDefault();
    onClose();
    save('mini_streak_logs', { id: newId(), streak_id: s.id, kind: 'checkin', happened_at: new Date().toISOString(), mood, urge, note: note.trim() })
      .then((ok) => ok && toast(t(urge >= 7 ? 'ma_hardDay' : 'ma_checkDone')));
  }
  return (
    <Sheet title={t('ma_daily')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <span className="ma-field">{t('ma_feeling')}</span>
        <div className="streak-moods">{MOODS.map((m, i) => <button key={m} type="button" className={mood === i + 1 ? 'on' : ''} aria-pressed={mood === i + 1} aria-label={t('ma_moodOf', { n: i + 1 })} onClick={() => setMood(i + 1)}>{m}</button>)}</div>
        <label>{t('ma_howStrong', { n: urge })}<input type="range" min="0" max="10" value={urge} onChange={(e) => setUrge(Number(e.target.value))} /></label>
        <textarea rows={3} maxLength={1000} placeholder={t('ma_onMind')} aria-label={t('ma_onMind')} value={note} onChange={(e) => setNote(e.target.value)} />
        <button className="btn primary wide">{t('ma_checkIn')}</button>
      </form>
    </Sheet>
  );
}

function Relapse({ s, logs, onClose }) {
  const t = useT();
  const [at, setAt] = useState(() => local(Date.now()));
  const [note, setNote] = useState('');
  async function done(e) {
    e.preventDefault();
    const when = Math.min(new Date(at).getTime(), Date.now());
    const before = S.attempts(s, logs).find((a) => a.from <= when);
    onClose();
    if (await save('mini_streak_logs', { id: newId(), streak_id: s.id, kind: 'relapse', happened_at: new Date(when).toISOString(), mood: null, urge: null, note: note.trim() })) {
      const clean = before ? when - before.from : 0;
      toast(clean >= DAY ? t('ma_after', { long: S.long(clean, t) }) : t('ma_afterShort'));
    }
  }
  return (
    <Sheet title={t('ma_itsOkay')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <p className="muted">{t('ma_slipHelp')}</p>
        <label>{t('ma_whenHappened')}<input type="datetime-local" required max={local(Date.now())} value={at} onChange={(e) => setAt(e.target.value)} /></label>
        <textarea rows={3} maxLength={1000} placeholder={t('ma_whatLed')} aria-label={t('ma_whatLed')} value={note} onChange={(e) => setNote(e.target.value)} />
        <button className="btn primary wide">{t('ma_newTry')}</button>
      </form>
    </Sheet>
  );
}

function Edit({ start, isNew, logs, onClose }) {
  const t = useT();
  const [s, setS] = useState(start);
  const [cost, setCost] = useState(start.daily_cost ? String(Number(start.daily_cost)) : '');
  const [since, setSince] = useState(() => local(start.started_at));
  const set = (x) => setS((v) => ({ ...v, ...x }));
  const ok = s.name.trim() && since;
  function done(e) {
    e.preventDefault();
    if (!ok) return;
    const n = Number(cost);
    // keep the exact second when the time wasn't touched
    const started = since === local(start.started_at) ? start.started_at : new Date(Math.min(new Date(since).getTime(), Date.now())).toISOString();
    save('mini_streaks', { ...s, name: s.name.trim(), reason: s.reason.trim(), started_at: started, daily_cost: n > 0 && n < 1e8 ? Math.round(n * 100) / 100 : null });
    onClose();
  }
  async function remove() {
    if (!(await ask(t('ma_deleteStreak'), { confirm: t('delete') }))) return;
    onClose();
    window.location.hash = '#/apps/streaks';
    const gone = await Promise.all(logs.filter((l) => l.streak_id === start.id).map((l) => save('mini_streak_logs', { ...l, deleted: true })));
    if (gone.every(Boolean)) save('mini_streaks', { ...start, deleted: true });
  }
  return (
    <Sheet title={t(isNew ? 'ma_newStreak' : 'ma_editStreak')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <div className="wallet-picks">{EMOJI.map((e) => <button key={e} type="button" className={s.emoji === e ? 'on' : ''} aria-pressed={s.emoji === e} onClick={() => set({ emoji: e })}>{e}</button>)}</div>
        <input maxLength={60} placeholder={t('ma_quitting')} aria-label={t('ma_quitting')} value={s.name} onChange={(e) => set({ name: e.target.value })} />
        <label>{t('ma_since')}<input type="datetime-local" required max={local(Date.now())} value={since} onChange={(e) => setSince(e.target.value)} /></label>
        <textarea rows={2} maxLength={1000} placeholder={t('ma_whyDoing')} aria-label={t('ma_whyDoing')} value={s.reason} onChange={(e) => set({ reason: e.target.value })} />
        <span className="ma-field">{t('ma_goalOptional')}</span>
        <Chips label={t('ma_goalOptional')} value={s.goal_days} onPick={(goal_days) => set({ goal_days })} options={[null, 7, 30, 90, 365].map((g) => [g, g ? S.short(g * DAY, t) : t('ma_prio0')])} />
        <div className="ma-two">
          <label>{t('ma_cost')}<input inputMode="decimal" value={cost} onChange={(e) => setCost(e.target.value.replace(/[^\d.]/g, '').slice(0, 9))} /></label>
          <label>{t('ma_reminder')}<input type="time" value={(s.reminder_time || '').slice(0, 5)} onChange={(e) => set({ reminder_time: e.target.value || null })} /></label>
        </div>
        <p className="muted small">{t('ma_reminderHelp')}</p>
        <div className="row between">{isNew ? <span /> : <button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>}<button className="btn primary" disabled={!ok}>{t(isNew ? 'ma_startStreak' : 'save')}</button></div>
      </form>
    </Sheet>
  );
}

/** "I need help now": breathe, remember why, reach out. */
function Help({ streaks, onClose }) {
  const t = useT();
  const [tick, setTick] = useState(0); // breathe in 4 s, hold 4 s, out 6 s
  useEffect(() => { const timer = setInterval(() => setTick((n) => (n + 1) % 14), 1000); return () => clearInterval(timer); }, []);
  const phase = tick < 4 ? 'in' : tick < 8 ? 'hold' : 'out';
  return (
    <Sheet title={t('ma_gotThis')} onClose={onClose}>
      <p className="muted center">{t('ma_wave')}</p>
      <div className={`breath ${phase}`}><i /><span><strong>{t(`ma_breathe_${phase}`)}</strong><b>{t.num(phase === 'in' ? 4 - tick : phase === 'hold' ? 8 - tick : 14 - tick)}</b></span></div>
      {streaks.length > 0 && <section className="card streak-why"><strong>{t('ma_rememberWhy')}</strong>{streaks.map((s) => <p key={s.id}>{s.emoji} {s.reason}</p>)}</section>}
      <section className="card"><strong>{t('ma_tryOne')}</strong>{[1, 2, 3, 4, 5, 6].map((n) => <p key={n}>{t(`ma_try${n}`)}</p>)}</section>
      <a className="btn primary wide" href="#/chats" onClick={onClose}><Icon name="chat" size={18} /> {t('ma_talk')}</a>
    </Sheet>
  );
}
