import { useCallback, useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, askText, showError, toast, toastAction } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { noteEmpty, noteMatches, placeBetween, placeOf, relabel, taskFrom, wordsIn } from '../../lib/apps/planner.js';
import { clock, isoDay, isoTime, showDay } from '../../lib/apps/dates.js';
import { Icon } from '../Icons.jsx';
import { LoadFailed } from '../Bits.jsx';
import { AppHead, Empty, Sheet, Waiting } from './Shared.jsx';

const COLORS = ['', 'red', 'orange', 'yellow', 'green', 'teal', 'blue', 'purple', 'pink', 'brown', 'gray'];

/** Notes like on the phone: pinned first, colours, labels, checklists, an archive and search. */
export default function Notes({ sub }) {
  const { me } = useApp();
  const notes = useRows('mini_notes', me.id);
  const [fresh] = useState(newId);
  if (sub) {
    if (!notes.ready) return <><AppHead title="" back="#/apps/notes" /><Waiting of={[notes]} /></>;
    return <Editor key={sub} id={sub === 'new' ? fresh : sub} isNew={sub === 'new'} notes={notes.rows} />;
  }
  return <List notes={notes} />;
}

const remembered = (k, or) => { try { return localStorage.getItem(`porch-notes-${k}`) || or; } catch { return or; } };
const remember = (k, v) => { try { localStorage.setItem(`porch-notes-${k}`, v); } catch { /* private window */ } };
const byNew = (key) => (a, b) => (a[key] < b[key] ? 1 : -1);
const ORDER = { custom: (a, b) => placeOf(b) - placeOf(a), edited: byNew('updated_at'), created: byNew('created_at'), title: (a, b) => (a.title || a.body || '\uffff').localeCompare(b.title || b.body || '\uffff') };

/** The card grows into the note, and shrinks back into its card, where the browser can do that. */
function morph(id, hash) {
  const go = () => { window.location.hash = hash; };
  if (!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches) return go();
  const card = () => document.querySelector(`[data-note="${id}"]`);
  const name = (el) => { if (el) el.style.viewTransitionName = 'open-note'; return el; };
  name(card());
  const done = document.startViewTransition(async () => {
    const changed = new Promise((ok) => { window.addEventListener('hashchange', ok, { once: true }); setTimeout(ok, 300); });
    go();
    await changed;
    await new Promise((ok) => setTimeout(ok, 30)); // the new page is on
    if (hash === '#/apps/notes') name(card());
  });
  return done.finished.catch(() => {}).then(() => { const el = card(); if (el) el.style.viewTransitionName = ''; });
}

function List({ notes }) {
  const t = useT();
  const [query, setQuery] = useState('');
  const [label, setLabel] = useState(null);
  const [place, setPlace] = useState('notes'); // notes, reminders, archive, trash
  const [sort, setSort] = useState(() => remembered('sort', 'custom'));
  const [wide, setWide] = useState(() => remembered('wide', '') === '1');
  const [editing, setEditing] = useState(false);
  const labels = [...new Set(notes.rows.flatMap((n) => n.labels))].sort((a, b) => a.localeCompare(b));
  const own = place === 'notes', now = new Date().toISOString();
  const at = (n) => Date.parse(n.reminder_at), past = (n) => at(n) < Date.now();
  const shown = notes.rows.filter((n) => !noteEmpty(n) && (place === 'reminders' ? n.reminder_at : n.archived === (place === 'archive')) && (!own || !label || n.labels.includes(label)) && noteMatches(n, query))
    .sort(place === 'reminders' ? (a, b) => past(a) - past(b) || at(a) - at(b) : ORDER[sort] || ORDER.custom);
  const pinned = own ? shown.filter((n) => n.pinned) : [], others = own ? shown.filter((n) => !n.pinned) : shown;
  const canMove = own && sort === 'custom' && !query && !viewAs;
  const go = (to) => { setPlace(to); setLabel(null); setQuery(''); };
  return (
    <>
      <AppHead title={t('ma_notes')}>
        {!viewAs && own && <a className="btn primary note-new" href="#/apps/notes/new"><Icon name="plus" size={18} /> <span>{t('ma_newNote')}</span></a>}
      </AppHead>
      <div className="chip-row wrap-chips note-places">
        {[['notes', 'note'], ['reminders', 'bell'], ['archive', 'archive'], ['trash', 'trash']].filter(([k]) => k !== 'trash' || !viewAs).map(([k, icon]) => (
          <button key={k} type="button" className={`chip ${place === k ? 'on' : ''}`} aria-pressed={place === k} onClick={() => go(k)}><Icon name={icon} size={15} /> {t(`ma_${k}`)}</button>
        ))}
      </div>
      {place === 'trash' ? <Trash key={now.slice(0, 10)} /> : (
        <>
          <div className="note-search">
            <Icon name="search" size={18} />
            <input type="search" placeholder={t('ma_searchNotes')} aria-label={t('ma_searchNotes')} value={query} onChange={(e) => setQuery(e.target.value)} />
            <button type="button" className="icon-btn" aria-label={t(wide ? 'ma_grid' : 'ma_rows')} title={t(wide ? 'ma_grid' : 'ma_rows')} onClick={() => { setWide(!wide); remember('wide', wide ? '' : '1'); }}><Icon name={wide ? 'apps' : 'rows'} size={20} /></button>
            {place !== 'reminders' && (
              <label className="icon-btn" title={t('ma_sort')}><Icon name="sort" size={20} />
                <select aria-label={t('ma_sort')} value={sort} onChange={(e) => { setSort(e.target.value); remember('sort', e.target.value); }}>{Object.keys(ORDER).map((k) => <option key={k} value={k}>{t(`ma_sort_${k}`)}</option>)}</select>
              </label>
            )}
          </div>
          {own && labels.length > 0 && (
            <div className="chip-row ma-chips">
              <button type="button" className={`chip ${label ? '' : 'on'}`} onClick={() => setLabel(null)}>{t('ma_all')}</button>
              {labels.map((l) => <button key={l} type="button" className={`chip ${label === l ? 'on' : ''}`} onClick={() => setLabel(label === l ? null : l)}><Icon name="tag" size={14} /> {l}</button>)}
              {!viewAs && <button type="button" className="chip" onClick={() => setEditing(true)}><Icon name="pen" size={14} /> {t('ma_editLabels')}</button>}
            </div>
          )}
          <Waiting of={[notes]} />
          {notes.ready && shown.length === 0 && (
            <Empty icon={own ? 'note' : place === 'archive' ? 'archive' : 'bell'} tint="#f5b700" title={t(query || label ? 'ma_noNoteMatch' : own ? 'ma_notesEmpty' : place === 'archive' ? 'ma_archiveEmpty' : 'ma_remindersEmpty')}>
              {own && !query && !label && !viewAs && t('ma_notesHelp')}
            </Empty>
          )}
          {pinned.length > 0 && <><h4 className="ma-label">{t('ma_pinned')}</h4><Wall notes={pinned} wide={wide} canMove={canMove} /></>}
          {others.length > 0 && <>{pinned.length > 0 && <h4 className="ma-label">{t('ma_others')}</h4>}<Wall notes={others} wide={wide} canMove={canMove} /></>}
          {canMove && shown.length > 1 && <p className="muted small">{t('ma_dragNotes')}</p>}
        </>
      )}
      {editing && <Labels labels={labels} notes={notes.rows} onClose={() => setEditing(false)} />}
    </>
  );
}

/** The cards. Drag one to its place, or use Alt and the arrow keys. */
function Wall({ notes, wide, canMove }) {
  const [moving, setMoving] = useState(null); // { id, ids }: the order while a card is dragged
  const sorted = moving ? [...notes].sort((a, b) => moving.ids.indexOf(a.id) - moving.ids.indexOf(b.id)) : notes;
  const put = (list, id) => {
    const i = list.findIndex((n) => n.id === id);
    if (i >= 0 && notes[i]?.id !== id) save('mini_notes', { ...list[i], position: placeBetween(list[i - 1], list[i + 1]) });
  };
  const moved = (list, id, to) => { const rest = list.filter((x) => x !== id); rest.splice(to, 0, id); return rest; };
  const props = (n) => (!canMove ? {} : {
    draggable: true,
    onDragStart: (e) => { e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', n.title); const ids = notes.map((x) => x.id); setTimeout(() => setMoving({ id: n.id, ids })); },
    onDragEnter: () => setMoving((m) => (m && m.id !== n.id && m.ids.includes(n.id) ? { ...m, ids: moved(m.ids, m.id, m.ids.indexOf(n.id)) } : m)),
    onDragOver: (e) => { if (moving) { e.preventDefault(); e.dataTransfer.dropEffect = 'move'; } },
    onDrop: (e) => { if (moving) { e.preventDefault(); put(sorted, moving.id); } },
    onDragEnd: () => setMoving(null),
    onKeyDown: (e) => {
      const by = { ArrowLeft: -1, ArrowUp: -1, ArrowRight: 1, ArrowDown: 1 }[e.key], i = notes.indexOf(n);
      if (!e.altKey || !by || i + by < 0 || i + by >= notes.length) return;
      e.preventDefault();
      const ids = moved(notes.map((x) => x.id), n.id, i + by);
      put([...notes].sort((a, b) => ids.indexOf(a.id) - ids.indexOf(b.id)), n.id);
    },
  });
  return <div className={`note-wall ${wide ? 'wide' : ''}`}>{sorted.map((n) => <Card key={n.id} n={n} lifted={moving?.id === n.id} {...props(n)} />)}</div>;
}

/** Deleted notes, kept for 60 days. Loaded only when opened. */
function Trash() {
  const t = useT();
  const { me } = useApp();
  const [rows, setRows] = useState(null);
  const [failed, setFailed] = useState(false);
  const load = useCallback(() => {
    setFailed(false);
    supabase.from('mini_notes').select('*').eq('profile_id', me.id).eq('deleted', true).gt('updated_at', new Date(Date.now() - 60 * 86400000).toISOString()).order('updated_at', { ascending: false }).limit(300)
      .then(({ data, error }) => { if (error) setFailed(error); else setRows(data.filter((n) => !noteEmpty(n))); }, setFailed);
  }, [me.id]);
  useEffect(load, [load]);
  if (failed) return <LoadFailed error={failed} onRetry={load} />;
  if (!rows) return <p className="muted center">{t('loading')}</p>;
  const drop = (list) => setRows((r) => r.filter((n) => !list.includes(n)));
  const restore = async (n) => { drop([n]); if (await save('mini_notes', { ...n, deleted: false })) toast(t('ma_noteRestored')); else load(); };
  async function wipe(list) {
    if (!(await ask(t(list.length === 1 ? 'ma_deleteForever' : 'ma_emptyTrashAsk'), { confirm: t('delete'), danger: true }))) return;
    drop(list);
    // the words go now; the empty rows follow within 60 days
    for (let i = 0; i < list.length; i += 50) {
      const { error } = await supabase.from('mini_notes').update({ title: '', body: '', checklist: null, labels: [], color: '', reminder_at: null, pinned: false }).in('id', list.slice(i, i + 50).map((n) => n.id));
      if (error) { showError(error); load(); return; }
    }
  }
  if (!rows.length) return <Empty icon="trash" tint="#f5b700" title={t('ma_trashEmpty')} />;
  return (
    <>
      <div className="row between"><p className="muted small">{t('ma_trashNote')}</p><button type="button" className="btn small" onClick={() => wipe(rows)}>{t('ma_emptyTrash')}</button></div>
      <div className="note-wall">
        {rows.map((n) => (
          <div key={n.id} className={`note-card ${n.color ? `note-${n.color}` : ''}`}>
            <Face n={n} />
            <span className="row"><button type="button" className="btn small" onClick={() => restore(n)}>{t('ma_restore')}</button><button type="button" className="icon-btn" aria-label={t('ma_deleteForever')} title={t('ma_deleteForever')} onClick={() => wipe([n])}><Icon name="trash" size={17} /></button></span>
          </div>
        ))}
      </div>
    </>
  );
}

function Labels({ labels, notes, onClose }) {
  const t = useT();
  const change = (list) => list.forEach((n) => save('mini_notes', n));
  async function rename(l) {
    const next = (await askText(t('ma_renameLabel'), { value: l, confirm: t('save') }))?.trim().slice(0, 30);
    if (next && next !== l) change(relabel(notes, l, next));
  }
  const remove = (l) => { const before = notes.filter((n) => n.labels.includes(l)); change(relabel(notes, l, null)); toastAction(t('ma_labelDeleted'), t('undo'), () => change(before)); };
  return (
    <Sheet title={t('ma_editLabels')} onClose={onClose}>
      <p className="muted small">{t('ma_labelsNote')}</p>
      {labels.map((l) => (
        <div key={l} className="ma-row"><Icon name="tag" size={18} /><span className="grow">{l}</span>
          <button type="button" className="icon-btn" aria-label={`${t('ma_renameLabel')}: ${l}`} title={t('ma_renameLabel')} onClick={() => rename(l)}><Icon name="pen" size={18} /></button>
          <button type="button" className="icon-btn" aria-label={`${t('delete')}: ${l}`} title={t('delete')} onClick={() => remove(l)}><Icon name="trash" size={18} /></button>
        </div>
      ))}
    </Sheet>
  );
}

function Card({ n, lifted, ...props }) {
  const open = (e) => { if (e.metaKey || e.ctrlKey || e.shiftKey || e.button) return; e.preventDefault(); morph(n.id, `#/apps/notes/${n.id}`); };
  return <a className={`note-card ${n.color ? `note-${n.color}` : ''} ${lifted ? 'lifted' : ''}`} data-note={n.id} href={`#/apps/notes/${n.id}`} onClick={open} {...props}><Face n={n} /></a>;
}

function Face({ n }) {
  const t = useT();
  return (
    <>
      {n.title && <strong>{n.title}</strong>}
      {n.checklist ? (
        <>
          {n.checklist.some((i) => i.d) && <span className="note-part"><i><b style={{ width: `${(n.checklist.filter((i) => i.d).length * 100) / n.checklist.length}%` }} /></i>{n.checklist.filter((i) => i.d).length}/{n.checklist.length}</span>}
          {[...n.checklist].sort((a, b) => a.d - b.d).slice(0, 8).map((i, k) => (
            <span key={k} className={`note-item ${i.d ? 'done' : ''}`}><Icon name={i.d ? 'squareCheck' : 'square'} size={16} /> <span>{i.t}</span></span>
          ))}
          {n.checklist.length > 8 && <span className="muted small">{t('ma_more', { n: n.checklist.length - 8 })}</span>}
        </>
      ) : n.body && <p>{n.body}</p>}
      {n.reminder_at && <span className="note-tag"><Icon name="bell" size={12} /> {when(n.reminder_at, t)}</span>}
      {n.labels.slice(0, 3).map((l) => <span key={l} className="note-tag">{l}</span>)}
    </>
  );
}
const when = (iso, t) => { const d = new Date(iso); return `${showDay(isoDay(d), { day: 'numeric', month: 'short' }, t.lang)}, ${clock(isoTime(d))}`; };

/** One note, saved as you type. */
function Editor({ id, isNew, notes }) {
  const t = useT();
  const [note, setNote] = useState(() => notes.find((n) => n.id === id) || (isNew ? { id, title: '', body: '', checklist: null, color: '', labels: [], pinned: false, archived: false, reminder_at: null } : null));
  const [state, setState] = useState(''); // '', 'saving', 'saved', 'failed'
  const [colors, setColors] = useState(false);
  const [reminding, setReminding] = useState(false);
  const [past, setPast] = useState([]);
  const [future, setFuture] = useState([]);
  const lastStep = useRef(0);
  const sent = useRef(note);
  const last = useRef(note);
  last.current = note;
  const exists = useRef(!isNew);
  const list = useRef(null);
  const text = useRef(null);

  // Saves what's written. Nothing is sent for an empty note that was never saved.
  const push = async (quiet = true) => {
    const now = last.current;
    if (!now || now === sent.current || viewAs || (!exists.current && noteEmpty(now))) return;
    sent.current = now;
    exists.current = true;
    if (quiet) setState('saving');
    const ok = await save('mini_notes', now, { quiet });
    if (!ok && sent.current === now) sent.current = null; // try again
    if (quiet) setState(ok ? 'saved' : 'failed');
  };
  const pushNow = useRef(push);
  pushNow.current = push;
  useEffect(() => {
    if (note === sent.current) return undefined;
    const timer = setTimeout(() => pushNow.current(), state === 'failed' ? 5000 : 700);
    return () => clearTimeout(timer);
  }, [note, state]);
  useEffect(() => {
    const hide = () => { if (document.visibilityState === 'hidden') pushNow.current(); };
    const leave = (e) => { if (last.current !== sent.current && exists.current) e.preventDefault(); };
    document.addEventListener('visibilitychange', hide);
    window.addEventListener('beforeunload', leave);
    return () => { document.removeEventListener('visibilitychange', hide); window.removeEventListener('beforeunload', leave); pushNow.current(false); };
  }, []);
  useEffect(() => { const el = text.current; if (el) { el.style.height = 'auto'; el.style.height = `${el.scrollHeight}px`; } }, [note?.body, note?.checklist]);

  if (!note) return <><AppHead title="" back="#/apps/notes" /><p className="muted center">{t('ma_noteGone')}</p></>;
  // Undo and redo: a step is a burst of typing, not every letter.
  const set = (x) => {
    if (viewAs) return;
    if ('title' in x || 'body' in x || 'checklist' in x) {
      const words = { title: note.title, body: note.body, checklist: note.checklist }, at = Date.now();
      if (at - lastStep.current > 800 || !past.length) setPast((p) => [...p, words].slice(-60));
      lastStep.current = at;
      if (future.length) setFuture([]);
    }
    setNote((n) => ({ ...n, ...x }));
  };
  const step = (from, setFrom, setTo) => {
    const to = from.at(-1);
    if (!to) return;
    setFrom((l) => l.slice(0, -1));
    setTo((l) => [...l, { title: note.title, body: note.body, checklist: note.checklist }]);
    lastStep.current = 0;
    setNote((n) => ({ ...n, ...to }));
  };
  const items = note.checklist;
  const setItem = (i, x) => set({ checklist: items.map((it, k) => (k === i ? { ...it, ...x } : it)) });
  const setList = (checklist, i) => { flushSync(() => set({ checklist })); list.current?.querySelector(`[data-i="${i}"]`)?.focus(); }; // at once, so fast typing lands in the new line
  const addAfter = (i) => { if (items.length < 200) setList([...items.slice(0, i + 1), { t: '', d: false }, ...items.slice(i + 1)], i + 1); };

  async function addLabel() {
    const l = (await askText(t('ma_addLabel'), { placeholder: t('ma_labelLike'), confirm: t('ma_add') }))?.trim().slice(0, 30);
    if (l) set({ labels: [...new Set([...note.labels, l])].slice(0, 10) });
  }
  function remove() {
    const now = last.current;
    sent.current = now; // no more autosave
    if (exists.current) { save('mini_notes', { ...now, deleted: true }); toastAction(t('ma_noteDeleted'), t('undo'), () => save('mini_notes', { ...now, deleted: false })); }
    window.location.hash = '#/apps/notes';
  }
  function copy() {
    const body = items ? items.map((i) => `${i.d ? '☑' : '☐'} ${i.t}`).join('\n') : note.body;
    navigator.clipboard.writeText([note.title, body].filter(Boolean).join('\n')).then(() => toast(t('ma_copied')), showError);
  }

  const makeTask = () => { save('mini_tasks', taskFrom(last.current, newId())); toastAction(t('ma_taskMade'), t('ma_open'), () => { window.location.hash = '#/apps/tasks'; }); };

  return (
    <div className={`note-page ${note.color ? `note-${note.color}` : ''}`} onClickCapture={(e) => { if (e.target.closest('a[href="#/apps/notes"]') && !e.ctrlKey && !e.metaKey) { e.preventDefault(); morph(id, '#/apps/notes'); } }}>
      <AppHead title="" back="#/apps/notes">
        <span className="muted small" role="status">{state && t(`ma_${state}`)}</span>
        <button type="button" className="icon-btn" aria-pressed={note.pinned} aria-label={t(note.pinned ? 'ma_unpin' : 'ma_pin')} title={t(note.pinned ? 'ma_unpin' : 'ma_pin')} onClick={() => set({ pinned: !note.pinned })}><Icon name={note.pinned ? 'pinFilled' : 'pushpin'} size={21} /></button>
        {!viewAs && taskFrom(note, '') && <button type="button" className="icon-btn" aria-label={t('ma_makeTask')} title={t('ma_makeTask')} onClick={makeTask}><Icon name="circleCheck" size={21} /></button>}
        <button type="button" className="icon-btn" aria-label={t(note.archived ? 'ma_unarchive' : 'ma_archiveIt')} title={t(note.archived ? 'ma_unarchive' : 'ma_archiveIt')} onClick={() => { set({ archived: !note.archived, pinned: false }); toast(t(note.archived ? 'ma_unarchived' : 'ma_archived')); }}><Icon name={note.archived ? 'unarchive' : 'archive'} size={21} /></button>
      </AppHead>
      <input className="note-title" maxLength={200} placeholder={t('ma_title')} aria-label={t('ma_title')} value={note.title} readOnly={Boolean(viewAs)} onChange={(e) => set({ title: e.target.value })} />
      {items ? (
        <div className="note-list" ref={list}>
          {items.map((it, i) => ({ it, i })).sort((a, b) => a.it.d - b.it.d).map(({ it, i }) => (
            <div key={i} className={`row ${it.d ? 'done' : ''}`}>
              <button type="button" className="icon-btn" role="checkbox" aria-checked={it.d} aria-label={it.t || t('ma_item')} onClick={() => setItem(i, { d: !it.d })}><Icon name={it.d ? 'squareCheck' : 'square'} size={20} /></button>
              <input data-i={i} maxLength={300} placeholder={t('ma_item')} aria-label={t('ma_item')} value={it.t} readOnly={Boolean(viewAs)} onChange={(e) => setItem(i, { t: e.target.value })}
                onKeyDown={(e) => {
                  if (e.nativeEvent.isComposing) return;
                  if (e.key === 'Enter') { e.preventDefault(); addAfter(i); }
                  if (e.key === 'Backspace' && !it.t && items.length > 1) { e.preventDefault(); setList(items.filter((_, k) => k !== i), Math.max(0, i - 1)); }
                }} />
              <button type="button" className="icon-btn" aria-label={t('ma_removeItem')} onClick={() => set({ checklist: items.filter((_, k) => k !== i) })}><Icon name="close" size={16} /></button>
            </div>
          ))}
          {items.length < 200 && !viewAs && <button type="button" className="btn ghost small" onClick={() => addAfter(items.length - 1)}><Icon name="plus" size={16} /> {t('ma_item')}</button>}
        </div>
      ) : (
        <textarea ref={text} className="note-body" maxLength={20000} placeholder={t('ma_note')} aria-label={t('ma_note')} autoFocus={isNew} value={note.body} readOnly={Boolean(viewAs)} onChange={(e) => set({ body: e.target.value })} />
      )}
      {note.labels.length > 0 && <div className="chip-row">{note.labels.map((l) => <button key={l} type="button" className="chip" aria-label={t('ma_removeLabel', { name: l })} onClick={() => set({ labels: note.labels.filter((x) => x !== l) })}>{l} <Icon name="close" size={13} /></button>)}</div>}
      {colors && <div className="note-colors">{COLORS.map((c) => <button key={c} type="button" className={`note-dot ${c ? `note-${c}` : ''} ${note.color === c ? 'on' : ''}`} aria-label={t(`ma_color_${c || 'none'}`)} title={t(`ma_color_${c || 'none'}`)} aria-pressed={note.color === c} onClick={() => set({ color: c })} />)}</div>}
      {reminding && <Remind value={note.reminder_at} onSet={(v) => { set({ reminder_at: v }); setReminding(false); }} />}
      <p className="muted small note-info">{[note.updated_at && t('ma_edited', { when: when(note.updated_at, t) }), t(wordsIn(note) === 1 ? 'ma_word1' : 'ma_words', { n: wordsIn(note) })].filter(Boolean).join(' · ')}</p>
      {!viewAs && (
        <div className="note-tools">
          <button type="button" className="icon-btn" aria-expanded={colors} aria-label={t('ma_color')} title={t('ma_color')} onClick={() => setColors(!colors)}><Icon name="palette" size={21} /></button>
          <button type="button" className="icon-btn" aria-label={t(items ? 'ma_plain' : 'ma_checklist')} title={t(items ? 'ma_plain' : 'ma_checklist')} onClick={() => {
            if (items) return set({ checklist: null, body: items.map((i) => i.t).join('\n').slice(0, 20000) });
            const lines = note.body.split('\n').map((x) => x.trim()).filter(Boolean);
            if (lines.length > 200 || lines.some((x) => x.length > 300)) return toast(t('ma_tooLongList')); // nothing of the note may be cut off
            set({ checklist: lines.length ? lines.map((x) => ({ t: x, d: false })) : [{ t: '', d: false }], body: '' });
          }}><Icon name="checklist" size={21} /></button>
          <button type="button" className="icon-btn" aria-label={t('ma_addLabel')} title={t('ma_addLabel')} onClick={addLabel}><Icon name="tag" size={21} /></button>
          <button type="button" className="icon-btn" aria-expanded={reminding} aria-label={t('ma_remind')} title={t('ma_remind')} onClick={() => setReminding(!reminding)}><Icon name="bell" size={21} /></button>
          <button type="button" className="icon-btn" aria-label={t('ma_undoWords')} title={t('ma_undoWords')} disabled={!past.length} onClick={() => step(past, setPast, setFuture)}><Icon name="undo" size={21} /></button>
          <button type="button" className="icon-btn flip" aria-label={t('ma_redoWords')} title={t('ma_redoWords')} disabled={!future.length} onClick={() => step(future, setFuture, setPast)}><Icon name="undo" size={21} /></button>
          {note.reminder_at && <button type="button" className="link small" onClick={() => setReminding(true)}>{when(note.reminder_at, t)}</button>}
          <span className="grow" />
          <button type="button" className="icon-btn" aria-label={t('copy')} title={t('copy')} onClick={copy}><Icon name="copy" size={20} /></button>
          <button type="button" className="icon-btn" aria-label={t('delete')} title={t('delete')} onClick={remove}><Icon name="trash" size={20} /></button>
        </div>
      )}
    </div>
  );
}

function Remind({ value, onSet }) {
  const t = useT();
  const start = value ? new Date(value) : new Date(Date.now() + 3600000);
  const [at, setAt] = useState(`${isoDay(start)}T${value ? isoTime(start) : `${isoTime(start).slice(0, 2)}:00`}`);
  return (
    <div className="ma-box">
      <div className="row">
        <input type="datetime-local" aria-label={t('ma_remind')} value={at} onChange={(e) => setAt(e.target.value)} />
        <button type="button" className="btn primary" disabled={!at} onClick={() => (new Date(at) > new Date() ? onSet(new Date(at).toISOString()) : toast(t('ma_pastTime')))}>{t('save')}</button>
        {value && <button type="button" className="btn" onClick={() => onSet(null)}>{t('remove')}</button>}
      </div>
      <p className="muted small">{t('ma_phoneReminds')}</p>
    </div>
  );
}
