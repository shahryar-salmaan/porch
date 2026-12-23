import { useEffect, useState } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { toast } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { useRows } from '../../lib/apps/store.js';
import { birthdaysOn, happensOn, noteEmpty, taskOrder } from '../../lib/apps/planner.js';
import { addDays, clock, dayLabel, isoDay, showDay } from '../../lib/apps/dates.js';
import { money, monthSums } from '../../lib/apps/wallet.js';
import * as S from '../../lib/apps/streaks.js';
import { cityNow, nextPrayer, readCity, readShafi, wallClock } from '../../lib/apps/prayer.js';
import { Icon } from '../Icons.jsx';
import Notes from './Notes.jsx';
import { Calendar, Tasks, tick, useBirthdays } from './Planner.jsx';
import Prayer, { untilText, useMinute } from './Prayer.jsx';
import Streaks from './Streaks.jsx';
import Wallet from './Wallet.jsx';

const APPS = [['notes', 'note', '#f5b700'], ['tasks', 'circleCheck', '#2f80ed'], ['calendar', 'calendar', '#e5484d'], ['wallet', 'wallet', '#1fa35b'],
  ['prayer', 'prayer', '#0e8c8c'], ['streaks', 'flame', '#f2711c'], ['coins', 'coins', '#d99a00'], ['shop', 'shop', '#e0457b']];
const PAGES = { notes: Notes, tasks: Tasks, calendar: Calendar, wallet: Wallet, prayer: Prayer, streaks: Streaks };
const looks = Object.fromEntries(APPS.map(([k, icon, tint]) => [k, { icon, tint }]));

/** The mini apps (#/apps and #/apps/notes...), sharing everything with the Android app. */
export default function Apps({ app, sub }) {
  const Page = PAGES[app];
  if (Page && !(viewAs && app === 'streaks')) return <Page sub={sub} />;
  return viewAs ? <TheirApps /> : <Home />;
}

function Tiles({ line, waiting = [] }) {
  const t = useT();
  return (
    <div className="app-tiles">
      {APPS.map(([k, icon, tint]) => (
        <a key={k} className="app-tile" style={{ '--tint': tint }} href={k === 'coins' || k === 'shop' ? `#/${k}` : `#/apps/${k}`} onClick={(e) => { if (viewAs && k === 'streaks') { e.preventDefault(); toast(t('ma_viewStreaks')); } }}>
          <span className="row"><i><Icon name={icon} size={22} /></i><strong>{t(`ma_${k}`)}</strong></span>
          <span className={`small ${waiting.includes(k) ? '' : 'muted'}`}>{line(k)}</span>
        </a>
      ))}
    </div>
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
  useEffect(() => { supabase.rpc('my_coins').then(({ data }) => setCoins(data?.balance ?? null), () => {}); supabase.rpc('mini_cleanup').then(() => {}, () => {}); }, []);

  const today = isoDay(new Date(now));
  const city = readCity(), there = cityNow(city.zone, now), next = nextPrayer(there, city, readShafi());
  const day = [
    { id: 'prayer', app: 'prayer', title: next.name, detail: `${clock(wallClock(next.start))} · ${untilText(next.start - there.wall, t)}` },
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
    if (k === 'shop') return t('shopLine');
    // no names: someone glancing at the screen shouldn't learn what you're quitting
    if (k === 'streaks') return live.length ? t('ma_bestNow', { n: S.short(Math.max(...live.map((s) => S.current(s, logs.rows, now))), t) }) : t('ma_streaksLine');
    return coins ? t('ma_haveCoins', { n: coins }) : t('ma_coinsLine');
  }
  return (
    <>
      <h2 className="ma-top">{t('ma_apps')}</h2>
      <section className="card day-card">
        <a className="row between" href="#/apps/calendar"><h3>{showDay(today, { weekday: 'long' }, t.lang)}</h3><span className="muted">{showDay(today, { day: 'numeric', month: 'long' }, t.lang)}</span></a>
        {day.slice(0, 6).map((l) => (
          <div key={l.id} className={`ma-row ${l.task?.done ? 'done' : ''}`}>
            {l.task ? <button type="button" className="ma-tick" role="checkbox" aria-checked={l.task.done} aria-label={l.title} onClick={() => { setTicked((x) => [...x, l.id]); tick(l.task); }}><Icon name={l.task.done ? 'circleCheck' : 'circle'} size={24} /></button>
              : <span className="ma-tick" style={{ color: looks[l.app].tint }}><Icon name={looks[l.app].icon} size={22} /></span>}
            <a className="ma-open" href={`#/apps/${l.app}`}><span className="t">{l.title}</span></a>
            <span className={`small ${l.late ? 'late' : 'muted'}`}>{l.detail}</span>
          </div>
        ))}
        {day.length > 6 ? <a className="muted small ma-quiet" href={`#/apps/${day[6].app}`}>{t('ma_moreToday', { n: day.length - 6 })}</a>
          : day.length === 1 && tasks.ready && events.ready && <a className="muted small ma-quiet" href="#/apps/tasks">{t('ma_nothingPlanned')}</a>}
      </section>
      <Tiles line={line} />
      <p className="muted small">{t('ma_sameOnPhone')}</p>
    </>
  );
}
