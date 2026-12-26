import { useEffect, useState } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { toast } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { useRows } from '../../lib/apps/store.js';
import { birthdaysOn, happensOn, noteEmpty, placeOf, taskOrder } from '../../lib/apps/planner.js';
import { addDays, clock, dayLabel, isoDay, showDay } from '../../lib/apps/dates.js';
import { money, monthSums } from '../../lib/apps/wallet.js';
import { startIn } from '../../lib/apps/start.js';
import * as S from '../../lib/apps/streaks.js';
import { cityNow, nextPrayer, readCity, readShafi, wallClock, waqts } from '../../lib/apps/prayer.js';
import { Icon } from '../Icons.jsx';
import Games from './Games.jsx';
import Notes from './Notes.jsx';
import { Calendar, Tasks, tick, useBirthdays } from './Planner.jsx';
import { guessCity } from '../../lib/apps/cities.js';
import Prayer, { untilText, useMinute } from './Prayer.jsx';
import Streaks from './Streaks.jsx';
import Wallet from './Wallet.jsx';

const APPS = [['notes', 'note', '#f5b700'], ['tasks', 'circleCheck', '#2f80ed'], ['calendar', 'calendar', '#e5484d'], ['wallet', 'wallet', '#1fa35b'],
  ['prayer', 'prayer', '#0e8c8c'], ['streaks', 'flame', '#f2711c'], ['coins', 'coins', '#d99a00'], ['shop', 'shop', '#e0457b'], ['games', 'gamepad', '#7656cf']];
const PAGES = { games: Games, notes: Notes, tasks: Tasks, calendar: Calendar, wallet: Wallet, prayer: Prayer, streaks: Streaks };
const looks = Object.fromEntries(APPS.map(([k, icon, tint]) => [k, { icon, tint }]));

/** The mini apps (#/apps and #/apps/notes...), sharing everything with the Android app. */
export default function Apps({ app, sub }) {
  const Page = PAGES[app];
  if (Page && !(viewAs && ['games', 'streaks'].includes(app))) return <Page sub={sub} />;
  return viewAs ? <TheirApps /> : <Home />;
}

const BIG = ['notes', 'tasks', 'calendar', 'wallet'];
const hrefOf = (k) => (k === 'coins' || k === 'shop' ? `#/${k}` : `#/apps/${k}`);

/** Four big tiles with a look inside, then the rest as icons. `look` is missing in the owner's read-only view. */
function Tiles({ line, look = {}, short }) {
  const t = useT();
  return (
    <>
      <div className="app-tiles">
        {BIG.map((k) => (
          <a key={k} className="app-tile" style={{ '--tint': looks[k].tint }} href={hrefOf(k)}>
            <span className="row"><i><Icon name={looks[k].icon} size={19} /></i><strong>{t(`ma_${k}`)}</strong></span>
            <span className="app-look">{look[k] || <span className="small muted">{line(k)}</span>}</span>
          </a>
        ))}
      </div>
      <div className="app-dock">
        {APPS.filter(([k]) => !BIG.includes(k) && !(viewAs && k === 'games')).map(([k, icon, tint]) => (
          <a key={k} className="app-tile" style={{ '--tint': tint }} href={hrefOf(k)} aria-label={`${t(`ma_${k}`)}, ${line(k)}`} onClick={(e) => { if (viewAs && k === 'streaks') { e.preventDefault(); toast(t('ma_viewStreaks')); } }}>
            <i><Icon name={icon} size={25} /></i><b>{t(`ma_${k}`)}</b>{short && <span className="small muted">{short[k]}</span>}
          </a>
        ))}
      </div>
    </>
  );
}

// The owner's read-only view: nothing is counted before an app is opened, because opening it is logged.
function TheirApps() {
  const t = useT();
  return <><h2>{t('ma_apps')}</h2><Tiles line={(k) => t(k === 'streaks' ? 'ma_viewPrivate' : k === 'prayer' ? 'ma_viewCity' : k === 'coins' || k === 'shop' ? 'ma_open' : 'ma_viewLogged')} /></>;
}

function Home() {
  const t = useT();
  const { me } = useApp();
  const notes = useRows('mini_notes', me.id), tasks = useRows('mini_tasks', me.id), events = useRows('mini_events', me.id), entries = useRows('wallet_entries', me.id);
  const streaks = useRows('mini_streaks', me.id), logs = useRows('mini_streak_logs', me.id), accounts = useRows('wallet_accounts', me.id);
  const birthdays = useBirthdays();
  const [coins, setCoins] = useState(null);
  const [ticked, setTicked] = useState([]); // ticked here: stays, crossed out, so a wrong click can be undone
  const now = useMinute();
  const [, guessed] = useState(false);
  useEffect(() => { guessCity().then((found) => found && guessed(true), () => {}); }, []);
  useEffect(() => { supabase.rpc('my_coins').then(({ data }) => setCoins(data?.balance ?? null), () => {}); supabase.rpc('mini_cleanup').then(() => {}, () => {}); }, []);

  const today = isoDay(new Date(now));
  const city = readCity(), there = cityNow(city.zone, now), next = nextPrayer(there, city, readShafi());
  const day = [
    ...birthdaysOn(birthdays, today).map((b) => ({ id: b.profile_id, app: 'calendar', title: t('ma_birthday', { name: b.display_name }), detail: t('ma_today') })),
    ...events.rows.filter((e) => happensOn(e, today)).sort((a, b) => ((a.start_time || '') < (b.start_time || '') ? -1 : 1)).map((e) => ({ id: e.id, app: 'calendar', title: e.title, detail: clock(e.start_time) || t('ma_allDay') })),
    ...tasks.rows.filter((x) => x.due_on && x.due_on <= today && (!x.done || ticked.includes(x.id))).sort(taskOrder).map((x) => ({ id: x.id, app: 'tasks', title: x.title, task: x, late: !x.done && x.due_on < today, detail: x.due_on < today && !x.done ? t('ma_due', { day: dayLabel(x.due_on, t) }) : clock(x.due_time) || t('ma_today') })),
  ];
  const live = streaks.rows.filter((s) => !s.archived);
  const bdt = new Set(accounts.rows.filter((a) => a.currency === 'BDT').map((a) => a.id));
  function line(k) {
    if (k === 'notes') { const n = notes.rows.filter((x) => !x.archived && !noteEmpty(x)).length; return n ? t(n === 1 ? 'ma_oneNote' : 'ma_nNotes', { n }) : t('ma_notesLine'); }
    if (k === 'tasks') { const n = tasks.rows.filter((x) => !x.done).length; return n ? t('ma_nTodo', { n }) : t('ma_tasksLine'); }
    if (k === 'calendar') { for (let i = 1; i <= 7; i++) { const d = addDays(today, i), e = events.rows.find((x) => happensOn(x, d)); if (e) return `${dayLabel(d, t)}: ${e.title}`; } return t('ma_calendarLine'); }
    if (k === 'wallet') return entries.rows.length ? t('ma_walletMonth', { a: `৳${money(monthSums(entries.rows.filter((e) => bdt.has(e.account_id)), today.slice(0, 7)).spent)}` }) : t('ma_walletLine');
    if (k === 'prayer') return city.name;
    if (k === 'games') return t('gm_play');
    if (k === 'shop') return t('shopLine');
    // no names: someone glancing at the screen shouldn't learn what you're quitting
    if (k === 'streaks') return live.length ? t('ma_bestNow', { n: S.short(Math.max(...live.map((s) => S.current(s, logs.rows, now))), t) }) : t('ma_streaksLine');
    return coins ? t('ma_haveCoins', { n: coins }) : t('ma_coinsLine');
  }
  const written = notes.rows.filter((n) => !n.archived && !noteEmpty(n));
  // names only, never what's written: someone may be looking over your shoulder
  const named = [...written].sort((a, b) => b.pinned - a.pinned || placeOf(b) - placeOf(a)).filter((n) => n.title.trim()).slice(0, 2);
  const open = tasks.rows.filter((x) => !x.done), due = open.filter((x) => x.due_on && x.due_on <= today).length;
  const done = tasks.rows.filter((x) => x.done && x.done_at && isoDay(new Date(x.done_at)) === today).length;
  let coming = null;
  for (let i = 0; i <= 45 && !coming; i++) { const d = addDays(today, i), e = events.rows.filter((x) => happensOn(x, d)).sort((a, b) => ((a.start_time || '') < (b.start_time || '') ? -1 : 1))[0]; if (e) coming = { d, e }; }
  const taka = entries.rows.filter((e) => bdt.has(e.account_id));
  const week = [6, 5, 4, 3, 2, 1, 0].map((n) => { const d = addDays(today, -n); return taka.filter((e) => e.kind === 'expense' && e.happened_on === d).reduce((a, e) => a + Number(e.amount), 0); });
  const top = Math.max(...week);
  const look = {
    notes: named.length > 0 && <>{named.map((n) => <span key={n.id} className="look-line">{n.title}</span>)}{written.length > named.length && <span className="small muted">{t('ma_andMore', { n: written.length - named.length })}</span>}</>,
    tasks: open.length > 0 && <><b className="look-big">{t('ma_nTodo', { n: open.length })}</b>{due > 0 && <span className="look-bar"><i style={{ width: `${(done * 100) / (due + done)}%` }} /></span>}<span className="small muted">{due ? t('ma_nForToday', { n: due }) : t('ma_noneDue')}</span></>,
    calendar: coming && <><span className="look-line two">{coming.e.title}</span><span className="small muted">{[dayLabel(coming.d, t), clock(coming.e.start_time)].filter(Boolean).join(', ')}</span></>,
    wallet: entries.rows.length > 0 && <><b className="look-big">৳{money(monthSums(taka, today.slice(0, 7)).spent)}</b><span className="row between"><span className="small muted">{t('ma_thisMonth')}</span>{top > 0 && <span className="look-week" role="img" aria-label={t('ma_last7')}>{week.map((v, i) => <i key={i} style={{ height: 3 + (19 * v) / top }} />)}</span>}</span></>,
  };
  const short = {
    prayer: city.name, streaks: live.length ? S.short(Math.max(...live.map((s) => S.current(s, logs.rows, now))), t) : t('ma_startOne'),
    coins: coins ? new Intl.NumberFormat('en', { notation: 'compact' }).format(coins).toLowerCase() : t('ma_send'), shop: t('ma_yourStyle'), games: t('gm_play'),
  };
  const five = waqts(there.day, city, readShafi());
  return (
    <>
      <h2 className="ma-top">{t('ma_apps')}</h2>
      <section className="card day-card">
        <a className="row between" href="#/apps/calendar"><h3>{showDay(today, { weekday: 'long' }, t.lang)}</h3><span className="muted">{showDay(today, { day: 'numeric', month: 'long' }, t.lang)}</span></a>
        <a className="prayer-strip" href="#/apps/prayer" style={{ '--tint': looks.prayer.tint }}>
          <span className="row"><Icon name="prayer" size={18} /> <span>{next.name} {untilText(next.start - there.wall, t)}</span></span>
          <span className="five">{five.map((w) => <span key={w.name} className={w.name === next.name ? 'on' : w.start < there.wall ? 'past' : ''}><small>{w.name}</small><b>{clock(wallClock(w.name === next.name ? next.start : w.start)).split(' ')[0]}</b></span>)}</span>
        </a>
        {day.slice(0, 6).map((l) => (
          <div key={l.id} className={`ma-row ${l.task?.done ? 'done' : ''}`}>
            {l.task ? <button type="button" className="ma-tick" role="checkbox" aria-checked={l.task.done} aria-label={l.title} onClick={() => { setTicked((x) => [...x, l.id]); tick(l.task); }}><Icon name={l.task.done ? 'circleCheck' : 'circle'} size={24} /></button>
              : <span className="ma-tick" style={{ color: looks[l.app].tint }}><Icon name={looks[l.app].icon} size={22} /></span>}
            <a className="ma-open" href={`#/apps/${l.app}`}><span className="t">{l.title}</span></a>
            <span className={`small ${l.late ? 'late' : 'muted'}`}>{l.detail}</span>
          </div>
        ))}
        {day.length > 6 ? <a className="muted small ma-quiet" href={`#/apps/${day[6].app}`}>{t('ma_moreToday', { n: day.length - 6 })}</a>
          : day.length === 0 && tasks.ready && events.ready && <p className="muted small">{t('ma_nothingPlanned')}</p>}
      </section>
      <div className="app-new">
        {[['notes', 'note', '#/apps/notes/new'], ['tasks', 'task'], ['calendar', 'event'], ['wallet', 'money']].map(([k, w, to]) => (
          <a key={k} href={to || `#/apps/${k}`} style={{ '--tint': looks[k].tint }} onClick={() => { if (!to) startIn(k); }}><Icon name="plus" size={16} /> {t(`ma_new_${w}`)}</a>
        ))}
      </div>
      <Tiles line={line} look={look} short={short} />
      <p className="muted small">{t('ma_sameOnPhone')}</p>
    </>
  );
}
