import { useEffect, useRef, useState } from 'react';
import { flushSync } from 'react-dom';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { askText, showError, toast, toastAction } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { noteEmpty, noteMatches, wordsIn } from '../../lib/apps/planner.js';
import { clock, isoDay, isoTime, showDay } from '../../lib/apps/dates.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Empty, Waiting } from './Shared.jsx';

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

function List({ notes }) {
  const t = useT();
  const [query, setQuery] = useState('');
  const [label, setLabel] = useState(null);
  const [archive, setArchive] = useState(false);
  const [sort, setSort] = useState('edited');
  const labels = [...new Set(notes.rows.flatMap((n) => n.labels))].sort();
  const shown = notes.rows.filter((n) => n.archived === archive && !noteEmpty(n) && (!label || n.labels.includes(label)) && noteMatches(n, query))
    .sort((a, b) => (sort === 'title' ? (a.title || a.body || '\uffff').localeCompare(b.title || b.body || '\uffff') : sort === 'created' ? (a.created_at < b.created_at ? 1 : -1) : a.updated_at < b.updated_at ? 1 : -1));
  const pinned = shown.filter((n) => n.pinned), others = shown.filter((n) => !n.pinned);
  return (
    <>
      <AppHead title={t(archive ? 'ma_archive' : 'ma_notes')}>
        <button type="button" className="icon-btn" aria-label={t(archive ? 'ma_notes' : 'ma_archive')} title={t(archive ? 'ma_notes' : 'ma_archive')} onClick={() => { setArchive(!archive); setLabel(null); }}>
          <Icon name={archive ? 'note' : 'archive'} size={22} />
        </button>
        {!viewAs && !archive && <a className="btn primary" href="#/apps/notes/new"><Icon name="plus" size={18} /> {t('ma_newNote')}</a>}
      </AppHead>
      <div className="row">
        <input className="input grow" type="search" placeholder={t('ma_searchNotes')} aria-label={t('ma_searchNotes')} value={query} onChange={(e) => setQuery(e.target.value)} />
        <select className="ma-sort" aria-label={t('ma_sort')} value={sort} onChange={(e) => setSort(e.target.value)}>{['edited', 'created', 'title'].map((k) => <option key={k} value={k}>{t(`ma_sort_${k}`)}</option>)}</select>
      </div>
      {labels.length > 0 && (
        <div className="chip-row ma-chips">
          <button type="button" className={`chip ${label ? '' : 'on'}`} onClick={() => setLabel(null)}>{t('ma_all')}</button>
          {labels.map((l) => <button key={l} type="button" className={`chip ${label === l ? 'on' : ''}`} onClick={() => setLabel(label === l ? null : l)}><Icon name="tag" size={14} /> {l}</button>)}
        </div>
      )}
      <Waiting of={[notes]} />
      {notes.ready && shown.length === 0 && (
        <Empty icon={archive ? 'archive' : 'note'} tint="#f5b700" title={t(query || label ? 'ma_noNoteMatch' : archive ? 'ma_archiveEmpty' : 'ma_notesEmpty')}>
          {!archive && !query && !label && !viewAs && t('ma_notesHelp')}
        </Empty>
      )}
      {pinned.length > 0 && <><h4 className="ma-label">{t('ma_pinned')}</h4><Wall notes={pinned} /></>}
      {others.length > 0 && <>{pinned.length > 0 && <h4 className="ma-label">{t('ma_others')}</h4>}<Wall notes={others} /></>}
    </>
  );
}

const Wall = ({ notes }) => <div className="note-wall">{notes.map((n) => <Card key={n.id} n={n} />)}</div>;

function Card({ n }) {
  const t = useT();
  return (
    <a className={`note-card ${n.color ? `note-${n.color}` : ''}`} href={`#/apps/notes/${n.id}`}>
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
    </a>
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

  return (
    <div className={`note-page ${note.color ? `note-${note.color}` : ''}`}>
      <AppHead title="" back="#/apps/notes">
        <span className="muted small" role="status">{state && t(`ma_${state}`)}</span>
        <button type="button" className="icon-btn" aria-pressed={note.pinned} aria-label={t(note.pinned ? 'ma_unpin' : 'ma_pin')} title={t(note.pinned ? 'ma_unpin' : 'ma_pin')} onClick={() => set({ pinned: !note.pinned })}><Icon name={note.pinned ? 'pinFilled' : 'pushpin'} size={21} /></button>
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
