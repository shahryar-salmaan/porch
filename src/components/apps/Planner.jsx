import { useCallback, useEffect, useRef, useState, useMemo } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, toastAction } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { balance, cardsDue, moneyDays } from '../../lib/apps/wallet.js';
import { EVENT_COLORS, REPEATS, TASK_GROUPS, birthdaysOn, eventColor, happensOn, holiday, parseQuick, sameDayIn, taskGroup, taskOrder, ticked } from '../../lib/apps/planner.js';
import { addDays, clock, dayLabel, isoDay, isoTime, monthGrid, showDay } from '../../lib/apps/dates.js';
import { startsHere } from '../../lib/apps/start.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Chips, Empty, MonthBar, Sheet, Waiting } from './Shared.jsx';

export const TASK_BLUE = '#2f80ed', BIRTHDAY_PINK = '#e5489f';
const HOLIDAY_GREEN = '#1fa35b';
const MONEY_AMBER = '#d9a300';
const FLAG = ['', '#f5a623', '#e5484d'];
/** Ticks a task, with a way back. A repeating one says when it comes again. */
export function tick(task, t) {
  const rows = ticked(task, isoDay(), new Date().toISOString(), newId);
  rows.forEach((r) => save('mini_tasks', r));
  if (viewAs || task.done || !t) return;
  toastAction(rows[1] ? t('ma_doneNext', { day: dayLabel(rows[1].due_on, t) }) : t('ma_doneOne'), t('undo'), () => { save('mini_tasks', task); if (rows[1]) save('mini_tasks', { ...rows[1], deleted: true }); });
}
const removeTask = (task, t) => { save('mini_tasks', { ...task, deleted: true }); toastAction(t('ma_taskDeleted'), t('undo'), () => save('mini_tasks', { ...task, deleted: false })); };

/** Friends' birthdays for the next year; only what each friend lets you see. */
export function useBirthdays() {
  const [list, setList] = useState([]);
  useEffect(() => { supabase.rpc('friend_birthdays', { p_days: 366 }).then(({ data }) => setList(data || []), () => {}); }, []);
  return list;
}

export function Tasks() {
  const t = useT();
  const { me } = useApp();
  const tasks = useRows('mini_tasks', me.id);
  const [filter, setFilter] = useState('all');
  const [list, setList] = useState(null);
  const [showDone, setShowDone] = useState(false);
  const [editing, setEditing] = useState(null);
  const today = isoDay();
  const lists = [...new Set(tasks.rows.map((x) => x.list).filter(Boolean))].sort();
  const mine = tasks.rows.filter((x) => !list || x.list === list);
  const open = mine.filter((x) => !x.done && (filter === 'all' || (x.due_on && (filter === 'today' ? x.due_on <= today : x.due_on > today))));
  const done = filter === 'all' ? mine.filter((x) => x.done).sort((a, b) => ((a.done_at || '') < (b.done_at || '') ? 1 : -1)) : [];
  const close = useCallback(() => setEditing(null), []);
  const dueNow = mine.filter((x) => !x.done && x.due_on && x.due_on <= today).length;
  const doneNow = mine.filter((x) => x.done && x.done_at && isoDay(new Date(x.done_at)) === today).length;
  async function clearDone() { if (await ask(t('ma_clearDone', { n: done.length }), { confirm: t('delete') })) done.forEach((x) => save('mini_tasks', { ...x, deleted: true })); }
  return (
    <>
      <AppHead title={t('ma_tasks')}><a className="icon-btn" href="#/apps/calendar" aria-label={t('ma_calendar')} title={t('ma_calendar')}><Icon name="calendar" size={22} /></a></AppHead>
      {!viewAs && tasks.ready && <QuickAdd list={list || ''} />}
      <div className="chip-row ma-chips">
        {['all', 'today', 'upcoming'].map((k) => <button key={k} type="button" className={`chip ${filter === k ? 'on' : ''}`} onClick={() => setFilter(k)}>{t(`ma_${k}`)}</button>)}
        {lists.map((l) => <button key={`l-${l}`} type="button" className={`chip ${list === l ? 'on' : ''}`} onClick={() => setList(list === l ? null : l)}>{l}</button>)}
      </div>
      <Waiting of={[tasks]} />
      {dueNow + doneNow > 0 && (
        <div className="ma-today">
          <span className="ma-ring" style={{ '--part': `${(doneNow * 100) / (dueNow + doneNow)}%` }} />
          <span><strong>{dueNow ? t('ma_doneToday', { a: doneNow, b: dueNow + doneNow }) : t('ma_allToday')}</strong><span className="muted small">{dueNow ? t('ma_toGo', { n: dueNow }) : t('ma_wellDone')}</span></span>
        </div>
      )}
      {tasks.ready && open.length === 0 && done.length === 0 && <Empty icon="circleCheck" tint={TASK_BLUE} title={t(filter === 'all' && !list ? 'ma_tasksEmpty' : 'ma_nothingHere')}>{!viewAs && t('ma_tasksHelp')}</Empty>}
      {TASK_GROUPS.map((g) => {
        const rows = open.filter((x) => taskGroup(x.due_on, today) === g).sort(taskOrder);
        return rows.length > 0 && (
          <section key={g}>
            <h4 className={`ma-label ${g === 'overdue' ? 'late' : ''}`}>{t(`ma_g_${g}`)} · {t.num(rows.length)}{g === 'overdue' && !viewAs && <button type="button" className="link small" onClick={() => rows.forEach((x) => save('mini_tasks', { ...x, due_on: today }))}>{t('ma_moveToday')}</button>}</h4>
            {rows.map((x) => <TaskRow key={x.id} task={x} onOpen={() => setEditing(x)} />)}
          </section>
        );
      })}
      {done.length > 0 && <button type="button" className="link ma-more" onClick={() => setShowDone(!showDone)}>{t(showDone ? 'ma_hideDone' : 'ma_showDone', { n: done.length })}</button>}
      {showDone && !viewAs && done.length > 0 && <button type="button" className="link ma-more" onClick={clearDone}>{t('ma_deleteDone')}</button>}
      {showDone && done.slice(0, 200).map((x) => <TaskRow key={x.id} task={x} onOpen={() => setEditing(x)} />)}
      {editing && <TaskSheet start={editing} lists={lists} onClose={close} />}
    </>
  );
}

function QuickAdd({ list }) {
  const t = useT();
  const [text, setText] = useState('');
  const [due, setDue] = useState('');
  const [plain, setPlain] = useState(false);
  const field = useRef(null);
  useEffect(() => { if (startsHere('tasks')) field.current?.focus(); }, []);
  const today = isoDay(), tomorrow = addDays(today, 1);
  const read = plain ? { title: text.trim(), due: null, time: null, priority: 0, repeat: 'none' } : parseQuick(text, today, isoTime());
  const day = due || read.due;
  const bits = [read.due && [dayLabel(day, t), clock(read.time)].filter(Boolean).join(' '), read.repeat !== 'none' && t(`ma_every_${read.repeat}`), read.priority > 0 && t(`ma_priority${read.priority}`)].filter(Boolean);
  function add(e) {
    e.preventDefault();
    if (!text.trim()) return;
    save('mini_tasks', { id: newId(), title: read.title, notes: '', list, due_on: day || null, due_time: read.time, priority: read.priority, repeat: read.repeat, steps: null, done: false, done_at: null });
    setText(''); setPlain(false);
  }
  return (
    <form className={`ma-quick ${text || due ? 'open' : ''}`} onSubmit={add}>
      <div className="row">
        <input className="input grow" maxLength={300} placeholder={t('ma_addTask')} aria-label={t('ma_addTask')} ref={field} value={text} onChange={(e) => setText(e.target.value)} />
        <button className="btn primary" disabled={!text.trim()}><Icon name="plus" size={18} /> {t('ma_add')}</button>
      </div>
      {bits.length > 0 && <div className="ma-read"><Icon name="sparkles" size={16} /> <strong>{bits.join(' · ')}</strong> <button type="button" className="link small" onClick={() => setPlain(true)}>{t('ma_keepWords')}</button></div>}
      <div className="chip-row ma-chips quick-when">
        <span className="muted small">{t('ma_when')}</span>
        <button type="button" className={`chip ${due === today ? 'on' : ''}`} onClick={() => setDue(due === today ? '' : today)}>{t('ma_today')}</button>
        <button type="button" className={`chip ${due === tomorrow ? 'on' : ''}`} onClick={() => setDue(due === tomorrow ? '' : tomorrow)}>{t('ma_tomorrow')}</button>
        <input type="date" className="ma-date" aria-label={t('ma_date')} value={due} onChange={(e) => setDue(e.target.value)} />
      </div>
    </form>
  );
}

function TaskRow({ task, onOpen }) {
  const t = useT();
  const late = !task.done && task.due_on && task.due_on < isoDay();
  const sub = [task.due_on && [dayLabel(task.due_on, t), clock(task.due_time)].filter(Boolean).join(' '), task.repeat && task.repeat !== 'none' && t(`ma_every_${task.repeat}`), task.steps?.length > 0 && t('ma_stepsDone', { a: task.steps.filter((s) => s.d).length, b: task.steps.length }), task.list, task.notes.split('\n')[0]].filter(Boolean).join(' · ');
  return (
    <div className={`ma-row ${task.done ? 'done' : ''}`}>
      <button type="button" className="ma-tick" role="checkbox" aria-checked={task.done} aria-label={task.title} style={{ color: task.done ? TASK_BLUE : FLAG[task.priority] || undefined }} onClick={() => tick(task, t)}>
        <Icon name={task.done ? 'circleCheck' : 'circle'} size={24} />
      </button>
      <button type="button" className="ma-open" onClick={onOpen}>
        <span className="t">{task.title}</span>
        {sub && <span className={`small ${late ? 'late' : 'muted'}`}>{sub}</span>}
      </button>
      {task.priority > 0 && !task.done && <span style={{ color: FLAG[task.priority] }}><Icon name="flag" size={18} label={t(`ma_priority${task.priority}`)} /></span>}
    </div>
  );
}

function TaskSheet({ start, lists, onClose }) {
  const t = useT();
  const [task, setTask] = useState({ repeat: 'none', steps: null, ...start });
  const [step, setStep] = useState('');
  const steps = task.steps || [];
  const withStep = () => (step.trim() ? [...steps, { t: step.trim(), d: false }].slice(0, 50) : task.steps);
  const set = (x) => setTask((s) => ({ ...s, ...x }));
  function done(e) { e.preventDefault(); if (task.title.trim()) { save('mini_tasks', { ...task, steps: withStep(), title: task.title.trim(), list: task.list.trim() }); onClose(); } }
  function remove() { removeTask(start, t); onClose(); }
  return (
    <Sheet title={t('ma_task')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <input maxLength={300} aria-label={t('ma_task')} value={task.title} onChange={(e) => set({ title: e.target.value })} />
        <textarea rows={3} maxLength={2000} placeholder={t('ma_details')} aria-label={t('ma_details')} value={task.notes} onChange={(e) => set({ notes: e.target.value })} />
        <div className="ma-two">
          <label>{t('ma_date')}<input type="date" value={task.due_on || ''} onChange={(e) => set({ due_on: e.target.value || null, ...(e.target.value ? {} : { due_time: null, repeat: 'none' }) })} /></label>
          <label>{t('ma_time')}<input type="time" disabled={!task.due_on} value={(task.due_time || '').slice(0, 5)} onChange={(e) => set({ due_time: e.target.value || null })} /></label>
        </div>
        <span className="ma-field">{t('ma_repeat')}</span>
        <Chips label={t('ma_repeat')} value={task.repeat} onPick={(repeat) => set({ repeat, due_on: task.due_on || (repeat === 'none' ? null : isoDay()) })} options={REPEATS.map((r) => [r, t(`ma_r_${r}`)])} />
        <span className="ma-field">{t('ma_steps')}</span>
        {steps.map((s, i) => (
          <div key={i} className={`row ma-step ${s.d ? 'done' : ''}`}>
            <button type="button" className="ma-tick" role="checkbox" aria-checked={s.d} aria-label={s.t} style={{ color: s.d ? TASK_BLUE : undefined }} onClick={() => set({ steps: steps.map((x, k) => (k === i ? { ...x, d: !x.d } : x)) })}><Icon name={s.d ? 'circleCheck' : 'circle'} size={21} /></button>
            <span className="grow t">{s.t}</span>
            <button type="button" className="icon-btn" aria-label={t('remove')} onClick={() => { const left = steps.filter((_, k) => k !== i); set({ steps: left.length ? left : null }); }}><Icon name="close" size={16} /></button>
          </div>
        ))}
        {steps.length < 50 && <input maxLength={200} placeholder={t('ma_addStep')} aria-label={t('ma_addStep')} value={step} onChange={(e) => setStep(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter' && step.trim() && !e.nativeEvent.isComposing) { e.preventDefault(); set({ steps: withStep() }); setStep(''); } }} />}
        <span className="ma-field">{t('ma_priority')}</span>
        <Chips label={t('ma_priority')} value={task.priority} onPick={(priority) => set({ priority })} options={[0, 1, 2].map((n) => [n, t(`ma_prio${n}`)])} />
        <label>{t('ma_list')}<input maxLength={40} list="ma-lists" placeholder={t('ma_listLike')} value={task.list} onChange={(e) => set({ list: e.target.value })} /></label>
        <datalist id="ma-lists">{lists.map((l) => <option key={l} value={l} />)}</datalist>
        {!viewAs && <div className="row between">
          <button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>
          <button className="btn primary" disabled={!task.title.trim()}>{t('save')}</button>
        </div>}
      </form>
    </Sheet>
  );
}

/** Cards to pay, for the Calendar. On the page only when a card has its day, so nobody else loads every entry. */
function CardDays({ accounts, who, onCards }) {
  const { rows, ready } = useRows('wallet_entries', who), today = isoDay();
  useEffect(() => { if (ready) onCards(cardsDue(accounts, Object.fromEntries(accounts.map((a) => [a.id, balance(a, rows)])), rows, today)); }, [accounts, rows, ready, today, onCards]);
  return null;
}

/** A month at a glance: your events, tasks with a date and friends' birthdays, and the chosen day's plan. */
export function Calendar() {
  const t = useT();
  const { me } = useApp();
  const events = useRows('mini_events', me.id), tasks = useRows('mini_tasks', me.id);
  const birthdays = useBirthdays();
  const today = isoDay();
  // bills and debts from the Wallet, on their days; the amounts stay there
  const plans = useRows('wallet_plans', me.id).rows;
  const accounts = useRows('wallet_accounts', me.id).rows, [cards, setCards] = useState([]);
  const money = useMemo(() => moneyDays([...plans, ...cards], addDays(today, 395)), [plans, cards, today]);
  const moneyKind = (p) => t(p.kind === 'lent' ? 'ma_owesYou' : p.kind === 'borrowed' ? 'ma_youOwe' : p.flow === 'income' ? 'ma_incomeDay' : p.card ? 'ma_cardDay' : 'ma_billDay');
  const [day, setDay] = useState(today);
  const [event, setEvent] = useState(null);
  const [task, setTask] = useState(null);
  const month = day.slice(0, 7);
  const cakes = birthdaysOn(birthdays, day);
  const blank = () => setEvent({ id: newId(), title: '', notes: '', starts_on: day, ends_on: null, start_time: null, end_time: null, color: '', repeat: 'none' });
  useEffect(() => { if (events.ready && startsHere('calendar')) blank(); });
  const dayEvents = events.rows.filter((e) => happensOn(e, day)).sort((a, b) => ((a.start_time || '') < (b.start_time || '') ? -1 : 1));
  const dayTasks = tasks.rows.filter((x) => x.due_on === day).sort((a, b) => a.done - b.done || taskOrder(a, b));
  const special = holiday(day);
  const marks = (d) => [...new Set([...events.rows.filter((e) => happensOn(e, d)).map((e) => eventColor(e.color)), tasks.rows.some((x) => !x.done && x.due_on === d) && TASK_BLUE, money[d] && MONEY_AMBER, birthdaysOn(birthdays, d).length > 0 && BIRTHDAY_PINK, holiday(d) && HOLIDAY_GREEN].filter(Boolean))].slice(0, 3);
  const coming = [];
  for (let i = 1; i <= 45 && coming.length < 5; i++) {
    const d = addDays(day, i);
    const names = [holiday(d), ...birthdaysOn(birthdays, d).map((b) => t('ma_birthday', { name: b.display_name })), ...events.rows.filter((e) => happensOn(e, d)).map((e) => e.title), ...tasks.rows.filter((x) => !x.done && x.due_on === d).map((x) => x.title), ...(money[d] || []).map((p) => p.name)].filter(Boolean);
    if (names.length) coming.push([d, names, marks(d)[0]]);
  }
  const closeEvent = useCallback(() => setEvent(null), []), closeTask = useCallback(() => setTask(null), []);
  const lists = [...new Set(tasks.rows.map((x) => x.list).filter(Boolean))].sort();
  return (
    <>
      {accounts.some((a) => a.kind === 'card' && a.due_day && !a.archived) && <CardDays accounts={accounts} who={me.id} onCards={setCards} />}
      <AppHead title={t('ma_calendar')}>
        <button type="button" className="btn small" onClick={() => setDay(today)}>{t('ma_today')}</button>
        <a className="icon-btn" href="#/apps/tasks" aria-label={t('ma_tasks')} title={t('ma_tasks')}><Icon name="circleCheck" size={22} /></a>
        {!viewAs && events.ready && <button type="button" className="btn primary" onClick={blank}><Icon name="plus" size={18} /> {t('ma_event')}</button>}
      </AppHead>
      <MonthBar month={month} onMonth={(m) => setDay(m === today.slice(0, 7) ? today : sameDayIn(m, day))} />
      <div className="cal">
        {[0, 1, 2, 3, 4, 5, 6].map((i) => <span key={i} className="cal-w">{showDay(addDays('2026-11-29', i), { weekday: 'narrow' }, t.lang)}</span>)}
        {monthGrid(month).map((d) => (
          <button key={d} type="button" className={`cal-d ${d === day ? 'on' : ''} ${d === today ? 'today' : ''} ${d.startsWith(month) ? '' : 'out'}`} aria-pressed={d === day} aria-label={showDay(d, { day: 'numeric', month: 'long' }, t.lang)} onClick={() => setDay(d)}>
            {t.num(Number(d.slice(8)))}
            <span className="cal-dots">
              {marks(d).map((c) => <i key={c} style={{ background: c }} />)}
            </span>
          </button>
        ))}
      </div>
      <h3 className="cal-title">{showDay(day, { weekday: 'long', day: 'numeric', month: 'long' }, t.lang)}</h3>
      <Waiting of={[events, tasks]} />
      {events.ready && tasks.ready && !special && !cakes.length && !dayEvents.length && !dayTasks.length && !money[day] && <p className="muted">{t('ma_dayEmpty')}</p>}
      {special && <div className="ma-line" style={{ '--tint': HOLIDAY_GREEN }}><span className="grow"><strong>{special}</strong><span className="muted small">{t('ma_bangladesh')}</span></span><Icon name="flag" size={20} /></div>}
      {cakes.map((b) => <a key={b.profile_id} className="ma-line" style={{ '--tint': BIRTHDAY_PINK }} href={`#/u/${encodeURIComponent(b.username)}`}><span className="grow"><strong>{t('ma_birthday', { name: b.display_name })}</strong><span className="muted small">{t('ma_friend')}</span></span><Icon name="cake" size={20} /></a>)}
      {dayEvents.map((e) => (
        <button key={e.id} type="button" className="ma-line" style={{ '--tint': eventColor(e.color) }} onClick={() => setEvent(e)}>
          <span className="grow"><strong>{e.title}</strong><span className="muted small">{[e.start_time ? clock(e.start_time) + (e.end_time ? ` – ${clock(e.end_time)}` : '') : t('ma_allDay'), e.repeat !== 'none' && t(`ma_every_${e.repeat}`)].filter(Boolean).join(' · ')}</span></span>
          <Icon name="calendar" size={20} />
        </button>
      ))}
      {(money[day] || []).map((p) => <a key={p.id} className="ma-line" style={{ '--tint': MONEY_AMBER }} href="#/apps/wallet"><span className="grow"><strong>{p.name}</strong><span className="muted small">{moneyKind(p)} · {t('ma_wallet')}</span></span><Icon name="wallet" size={20} /></a>)}
      {dayTasks.map((x) => <TaskRow key={x.id} task={x} onOpen={() => setTask(x)} />)}
      {events.ready && tasks.ready && coming.length > 0 && (
        <section>
          <h3 className="cal-title">{t('ma_coming')}</h3>
          {coming.map(([d, names, c]) => <button key={d} type="button" className="ma-line" style={{ '--tint': c }} onClick={() => { setDay(d); window.scrollTo({ top: 0, behavior: 'smooth' }); }}><span className="grow"><strong>{names.join(', ')}</strong><span className="muted small">{dayLabel(d, t)}</span></span></button>)}
        </section>
      )}
      {event && <EventSheet start={event} isNew={!events.rows.some((e) => e.id === event.id)} onClose={closeEvent} />}
      {task && <TaskSheet start={task} lists={lists} onClose={closeTask} />}
    </>
  );
}

function EventSheet({ start, isNew, onClose }) {
  const t = useT();
  const [e, setE] = useState({ remind_min: null, ...start });
  const set = (x) => setE((s) => ({ ...s, ...x }));
  const ok = e.title.trim() && e.starts_on;
  function done(ev) {
    ev.preventDefault();
    if (!ok) return;
    const several = e.ends_on && e.ends_on > e.starts_on;
    const end = e.start_time && e.end_time && (several || e.end_time > e.start_time) ? e.end_time : null;
    save('mini_events', { ...e, title: e.title.trim(), ends_on: several ? e.ends_on : null, end_time: end, remind_min: !e.start_time && ![1440, -1].includes(e.remind_min) ? null : e.remind_min });
    onClose();
  }
  async function remove() { if (await ask(t(start.repeat === 'none' ? 'ma_deleteEvent' : 'ma_deleteRepeat'), { confirm: t('delete') })) { save('mini_events', { ...start, deleted: true }); onClose(); } }
  return (
    <Sheet title={t(isNew ? 'ma_newEvent' : 'ma_event')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <input maxLength={200} autoFocus={isNew} placeholder={t('ma_title')} aria-label={t('ma_title')} value={e.title} onChange={(x) => set({ title: x.target.value })} />
        <div className="ma-two">
          <label>{t('ma_starts')}<input type="date" required value={e.starts_on} onChange={(x) => set({ starts_on: x.target.value })} /></label>
          <label>{t('ma_ends')}<input type="date" min={e.starts_on} value={e.ends_on || ''} onChange={(x) => set({ ends_on: x.target.value || null })} /></label>
          <label>{t('ma_from')}<input type="time" value={(e.start_time || '').slice(0, 5)} onChange={(x) => set({ start_time: x.target.value || null })} /></label>
          <label>{t('ma_to')}<input type="time" disabled={!e.start_time} value={(e.end_time || '').slice(0, 5)} onChange={(x) => set({ end_time: x.target.value || null })} /></label>
        </div>
        <span className="ma-field">{t('ma_repeat')}</span>
        <Chips label={t('ma_repeat')} value={e.repeat} onPick={(repeat) => set({ repeat })} options={REPEATS.map((r) => [r, t(`ma_r_${r}`)])} />
        <span className="ma-field">{t('ma_color')}</span>
        <div className="note-colors">{Object.entries(EVENT_COLORS).map(([k, c]) => <button key={k} type="button" className={`note-dot ${eventColor(e.color) === c ? 'on' : ''}`} style={{ '--nc': c }} aria-label={t(`ma_color_${k || 'red'}`)} title={t(`ma_color_${k || 'red'}`)} aria-pressed={eventColor(e.color) === c} onClick={() => set({ color: k })} />)}</div>
        <span className="ma-field">{t('ma_remind')}</span>
        <Chips label={t('ma_remind')} value={e.remind_min} onPick={(remind_min) => set({ remind_min })} options={[null, 10, 30, 60, 1440, -1].filter((m) => e.start_time || m === null || m === 1440 || m === -1).map((m) => [m, t(m === null ? (e.start_time ? 'ma_before_start' : 'ma_before_morning') : m === -1 ? 'ma_prio0' : `ma_before_${m}`)])} />
        <p className="muted small">{t('ma_phoneReminds')}</p>
        <textarea rows={2} maxLength={2000} placeholder={t('ma_details')} aria-label={t('ma_details')} value={e.notes} onChange={(x) => set({ notes: x.target.value })} />
        {!viewAs && <div className="row between">
          {isNew ? <span /> : <button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>}
          <button className="btn primary" disabled={!ok}>{t('save')}</button>
        </div>}
      </form>
    </Sheet>
  );
}
