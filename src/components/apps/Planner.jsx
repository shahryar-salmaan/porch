import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { TASK_GROUPS, birthdaysOn, happensOn, sameDayIn, taskGroup, taskOrder } from '../../lib/apps/planner.js';
import { addDays, clock, dayLabel, isoDay, monthGrid, showDay } from '../../lib/apps/dates.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Chips, Empty, MonthBar, Sheet, Waiting } from './Shared.jsx';

export const TASK_BLUE = '#2f80ed', EVENT_RED = '#e5484d', BIRTHDAY_PINK = '#e5489f';
const FLAG = ['', '#f5a623', '#e5484d'];
export const tick = (task) => save('mini_tasks', { ...task, done: !task.done, done_at: task.done ? null : new Date().toISOString() });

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
  return (
    <>
      <AppHead title={t('ma_tasks')}><a className="icon-btn" href="#/apps/calendar" aria-label={t('ma_calendar')} title={t('ma_calendar')}><Icon name="calendar" size={22} /></a></AppHead>
      {!viewAs && tasks.ready && <QuickAdd list={list || ''} />}
      <div className="chip-row ma-chips">
        {['all', 'today', 'upcoming'].map((k) => <button key={k} type="button" className={`chip ${filter === k ? 'on' : ''}`} onClick={() => setFilter(k)}>{t(`ma_${k}`)}</button>)}
        {lists.map((l) => <button key={`l-${l}`} type="button" className={`chip ${list === l ? 'on' : ''}`} onClick={() => setList(list === l ? null : l)}>{l}</button>)}
      </div>
      <Waiting of={[tasks]} />
      {tasks.ready && open.length === 0 && done.length === 0 && <Empty icon="circleCheck" tint={TASK_BLUE} title={t(filter === 'all' && !list ? 'ma_tasksEmpty' : 'ma_nothingHere')}>{!viewAs && t('ma_tasksHelp')}</Empty>}
      {TASK_GROUPS.map((g) => {
        const rows = open.filter((x) => taskGroup(x.due_on, today) === g).sort(taskOrder);
        return rows.length > 0 && (
          <section key={g}>
            <h4 className={`ma-label ${g === 'overdue' ? 'late' : ''}`}>{t(`ma_g_${g}`)} · {t.num(rows.length)}</h4>
            {rows.map((x) => <TaskRow key={x.id} task={x} onOpen={() => setEditing(x)} />)}
          </section>
        );
      })}
      {done.length > 0 && <button type="button" className="link ma-more" onClick={() => setShowDone(!showDone)}>{t(showDone ? 'ma_hideDone' : 'ma_showDone', { n: done.length })}</button>}
      {showDone && done.slice(0, 200).map((x) => <TaskRow key={x.id} task={x} onOpen={() => setEditing(x)} />)}
      {editing && <TaskSheet start={editing} lists={lists} onClose={close} />}
    </>
  );
}

function QuickAdd({ list }) {
  const t = useT();
  const [text, setText] = useState('');
  const [due, setDue] = useState('');
  const today = isoDay(), tomorrow = addDays(today, 1);
  function add(e) {
    e.preventDefault();
    if (!text.trim()) return;
    save('mini_tasks', { id: newId(), title: text.trim(), notes: '', list, due_on: due || null, due_time: null, priority: 0, done: false, done_at: null });
    setText('');
  }
  return (
    <form className="ma-quick" onSubmit={add}>
      <div className="row">
        <input className="input grow" maxLength={300} placeholder={t('ma_addTask')} aria-label={t('ma_addTask')} value={text} onChange={(e) => setText(e.target.value)} />
        <button className="btn primary" disabled={!text.trim()}><Icon name="plus" size={18} /> {t('ma_add')}</button>
      </div>
      <div className="chip-row ma-chips">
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
  const sub = [task.due_on && [dayLabel(task.due_on, t), clock(task.due_time)].filter(Boolean).join(' '), task.list, task.notes.split('\n')[0]].filter(Boolean).join(' · ');
  return (
    <div className={`ma-row ${task.done ? 'done' : ''}`}>
      <button type="button" className="ma-tick" role="checkbox" aria-checked={task.done} aria-label={task.title} style={{ color: task.done ? TASK_BLUE : FLAG[task.priority] || undefined }} onClick={() => tick(task)}>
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
  const [task, setTask] = useState(start);
  const set = (x) => setTask((s) => ({ ...s, ...x }));
  function done(e) { e.preventDefault(); if (task.title.trim()) { save('mini_tasks', { ...task, title: task.title.trim(), list: task.list.trim() }); onClose(); } }
  async function remove() { if (await ask(t('ma_deleteTask'), { confirm: t('delete') })) { save('mini_tasks', { ...start, deleted: true }); onClose(); } }
  return (
    <Sheet title={t('ma_task')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <input maxLength={300} aria-label={t('ma_task')} value={task.title} onChange={(e) => set({ title: e.target.value })} />
        <textarea rows={3} maxLength={2000} placeholder={t('ma_details')} aria-label={t('ma_details')} value={task.notes} onChange={(e) => set({ notes: e.target.value })} />
        <div className="ma-two">
          <label>{t('ma_date')}<input type="date" value={task.due_on || ''} onChange={(e) => set({ due_on: e.target.value || null, ...(e.target.value ? {} : { due_time: null }) })} /></label>
          <label>{t('ma_time')}<input type="time" disabled={!task.due_on} value={(task.due_time || '').slice(0, 5)} onChange={(e) => set({ due_time: e.target.value || null })} /></label>
        </div>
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

/** A month at a glance: your events, tasks with a date and friends' birthdays, and the chosen day's plan. */
export function Calendar() {
  const t = useT();
  const { me } = useApp();
  const events = useRows('mini_events', me.id), tasks = useRows('mini_tasks', me.id);
  const birthdays = useBirthdays();
  const today = isoDay();
  const [day, setDay] = useState(today);
  const [event, setEvent] = useState(null);
  const [task, setTask] = useState(null);
  const month = day.slice(0, 7);
  const cakes = birthdaysOn(birthdays, day);
  const dayEvents = events.rows.filter((e) => happensOn(e, day)).sort((a, b) => ((a.start_time || '') < (b.start_time || '') ? -1 : 1));
  const dayTasks = tasks.rows.filter((x) => x.due_on === day).sort((a, b) => a.done - b.done || taskOrder(a, b));
  const closeEvent = useCallback(() => setEvent(null), []), closeTask = useCallback(() => setTask(null), []);
  const lists = [...new Set(tasks.rows.map((x) => x.list).filter(Boolean))].sort();
  return (
    <>
      <AppHead title={t('ma_calendar')}>
        <button type="button" className="btn small" onClick={() => setDay(today)}>{t('ma_today')}</button>
        <a className="icon-btn" href="#/apps/tasks" aria-label={t('ma_tasks')} title={t('ma_tasks')}><Icon name="circleCheck" size={22} /></a>
        {!viewAs && events.ready && <button type="button" className="btn primary" onClick={() => setEvent({ id: newId(), title: '', notes: '', starts_on: day, ends_on: null, start_time: null, end_time: null, color: '', repeat: 'none' })}><Icon name="plus" size={18} /> {t('ma_event')}</button>}
      </AppHead>
      <MonthBar month={month} onMonth={(m) => setDay(m === today.slice(0, 7) ? today : sameDayIn(m, day))} />
      <div className="cal">
        {[0, 1, 2, 3, 4, 5, 6].map((i) => <span key={i} className="cal-w">{showDay(addDays('2026-11-29', i), { weekday: 'narrow' }, t.lang)}</span>)}
        {monthGrid(month).map((d) => (
          <button key={d} type="button" className={`cal-d ${d === day ? 'on' : ''} ${d === today ? 'today' : ''} ${d.startsWith(month) ? '' : 'out'}`} aria-pressed={d === day} aria-label={showDay(d, { day: 'numeric', month: 'long' }, t.lang)} onClick={() => setDay(d)}>
            {t.num(Number(d.slice(8)))}
            <span className="cal-dots">
              {events.rows.some((e) => happensOn(e, d)) && <i style={{ background: EVENT_RED }} />}
              {tasks.rows.some((x) => !x.done && x.due_on === d) && <i style={{ background: TASK_BLUE }} />}
              {birthdaysOn(birthdays, d).length > 0 && <i style={{ background: BIRTHDAY_PINK }} />}
            </span>
          </button>
        ))}
      </div>
      <h3 className="cal-title">{showDay(day, { weekday: 'long', day: 'numeric', month: 'long' }, t.lang)}</h3>
      <Waiting of={[events, tasks]} />
      {events.ready && tasks.ready && !cakes.length && !dayEvents.length && !dayTasks.length && <p className="muted">{t('ma_dayEmpty')}</p>}
      {cakes.map((b) => <a key={b.profile_id} className="ma-line" style={{ '--tint': BIRTHDAY_PINK }} href={`#/u/${encodeURIComponent(b.username)}`}><span className="grow"><strong>{t('ma_birthday', { name: b.display_name })}</strong><span className="muted small">{t('ma_friend')}</span></span><Icon name="cake" size={20} /></a>)}
      {dayEvents.map((e) => (
        <button key={e.id} type="button" className="ma-line" style={{ '--tint': EVENT_RED }} onClick={() => setEvent(e)}>
          <span className="grow"><strong>{e.title}</strong><span className="muted small">{[e.start_time ? clock(e.start_time) + (e.end_time ? ` – ${clock(e.end_time)}` : '') : t('ma_allDay'), e.repeat !== 'none' && t(`ma_every_${e.repeat}`)].filter(Boolean).join(' · ')}</span></span>
          <Icon name="calendar" size={20} />
        </button>
      ))}
      {dayTasks.map((x) => <TaskRow key={x.id} task={x} onOpen={() => setTask(x)} />)}
      {event && <EventSheet start={event} isNew={!events.rows.some((e) => e.id === event.id)} onClose={closeEvent} />}
      {task && <TaskSheet start={task} lists={lists} onClose={closeTask} />}
    </>
  );
}

function EventSheet({ start, isNew, onClose }) {
  const t = useT();
  const [e, setE] = useState(start);
  const set = (x) => setE((s) => ({ ...s, ...x }));
  const ok = e.title.trim() && e.starts_on;
  function done(ev) {
    ev.preventDefault();
    if (!ok) return;
    const several = e.ends_on && e.ends_on > e.starts_on;
    const end = e.start_time && e.end_time && (several || e.end_time > e.start_time) ? e.end_time : null;
    save('mini_events', { ...e, title: e.title.trim(), ends_on: several ? e.ends_on : null, end_time: end });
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
        <Chips label={t('ma_repeat')} value={e.repeat} onPick={(repeat) => set({ repeat })} options={['none', 'weekly', 'monthly', 'yearly'].map((r) => [r, t(`ma_r_${r}`)])} />
        <textarea rows={2} maxLength={2000} placeholder={t('ma_details')} aria-label={t('ma_details')} value={e.notes} onChange={(x) => set({ notes: x.target.value })} />
        {!viewAs && <div className="row between">
          {isNew ? <span /> : <button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>}
          <button className="btn primary" disabled={!ok}>{t('save')}</button>
        </div>}
      </form>
    </Sheet>
  );
}
