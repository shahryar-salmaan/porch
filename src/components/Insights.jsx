import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { hourName, percent, placeName } from '../lib/insights.js';
import { deleteProblem, problemPictures } from '../lib/problems.js';
import { crashInShort, problemText, tidyCrash } from '../lib/crashText.js';
import { Avatar } from './Bits.jsx';

// The owner's page about who uses Porch, what each staff member did, and problem reports (database update 151).
const AGES = ['under 18', '18-24', '25-34', '35-44', '45-54', '55+', 'unknown'];
const language = (code) => { try { return new Intl.DisplayNames(['en'], { type: 'language' }).of(code); } catch { return code; } };

export function InsightsPanel() {
  const t = useT();
  const [d, setD] = useState(null);
  useEffect(() => { supabase.rpc('owner_insights').then(({ data, error }) => (error ? showError(error) : setD(data))); }, []);
  if (!d) return <ListLoading />;
  const busiest = d.hours.indexOf(Math.max(...d.hours));
  const unknown = (name) => (name === 'unknown' ? t('ins_unknown') : name);
  return (
    <div className="ins-grid">
      <section className="card ins-totals">
        {[['ins_people', d.people], ['ins_day', d.active.day], ['ins_week', d.active.week], ['ins_month', d.active.month], ['ins_away', d.active.away]].map(([k, n]) => (
          <div key={k}><strong>{n}</strong><span className="muted small">{t(k)}</span></div>
        ))}
      </section>
      <section className="card">
        <h3>{t('ins_stay')}</h3>
        <p className="muted small">{t('ins_stayHelp', { n: d.stay.joined })}</p>
        <p>{d.stay.joined ? t('ins_stayed', { n: d.stay.here, part: percent(d.stay.here, d.stay.joined) }) : t('ins_nobodyJoined')}</p>
      </section>
      <Counts title={t('ins_countries')} help={t('ins_countriesHelp')} rows={d.countries} of={d.people} words={(n) => (n === 'unknown' ? t('ins_unknown') : placeName(n))} />
      <Counts title={t('ins_cities')} help={t('ins_citiesHelp')} rows={d.cities} of={d.people} words={placeName} />
      <Counts title={t('ins_regions')} rows={d.regions} of={d.people} words={placeName} />
      <Counts title={t('gender')} help={t('ins_genderHelp')} rows={d.gender} of={d.people} words={(n) => t(n === 'unknown' ? 'ins_notSaid' : `gender_${n}`)} />
      <Counts title={t('ins_age')} help={t('ins_ageHelp')} rows={[...d.ages].sort((a, b) => AGES.indexOf(a.name) - AGES.indexOf(b.name))} of={d.people} words={(n) => (n === 'unknown' ? t('ins_noBirthday') : n.replace('-', '–'))} />
      <Counts title={t('ins_uses')} help={t('ins_usesHelp')} rows={d.uses} of={d.active.week} words={(n) => n} />
      <Columns title={t('ins_weeks')} values={d.weeks.map((w) => w.n)} names={d.weeks.map((w) => new Date(`${w.week}T00:00`).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }))} />
      <Columns title={t('ins_hours')} help={d.hours[busiest] ? t('ins_busiest', { hour: hourName(busiest) }) : null} values={d.hours} names={d.hours.map((_, h) => hourName(h))} />
      <Counts title={t('ins_apps')} rows={d.apps} of={d.people} words={unknown} />
      <Counts title={t('ins_systems')} rows={d.systems} of={d.people} words={unknown} />
      <Counts title={t('ins_languages')} rows={d.languages} of={d.people} words={language} />
    </div>
  );
}

function Counts({ title, help, rows, of, words }) {
  const t = useT();
  const [all, setAll] = useState(false);
  if (!rows?.length) return null;
  const most = Math.max(1, ...rows.map((r) => r.n));
  return (
    <section className="card">
      <h3>{title}</h3>
      {help && <p className="muted small">{help}</p>}
      {(all || rows.length <= 7 ? rows : rows.slice(0, 6)).map((r) => (
        <div key={r.name} className="ins-row">
          <span className="grow">{words(r.name)}</span><strong>{r.n}</strong><span className="muted small">{percent(r.n, of)}</span>
          <span className="ins-bar"><span style={{ width: `${(r.n / most) * 100}%` }} /></span>
        </div>
      ))}
      {rows.length > 7 && <button className="btn small" onClick={() => setAll(!all)}>{all ? t('showLess') : t('ins_all', { n: rows.length })}</button>}
    </section>
  );
}

function Columns({ title, help, values, names }) {
  const t = useT();
  const most = Math.max(1, ...values);
  return (
    <section className="card">
      <h3>{title}</h3>
      {help && <p className="muted small">{help}</p>}
      <div className="ins-columns" role="img" aria-label={values.map((v, i) => `${names[i]}: ${v}`).join(', ')}>
        {values.map((v, i) => <span key={names[i]} title={`${names[i]}: ${v}`}><i style={{ height: `${(v / most) * 100}%` }} /></span>)}
      </div>
      <div className="ins-ends muted small"><span>{names[0]}</span><span>{t('ins_most', { n: most })}</span><span>{names[names.length - 1]}</span></div>
    </section>
  );
}

export function StaffWork({ Log }) {
  const t = useT();
  const [days, setDays] = useState(30);
  const [rows, setRows] = useState(null);
  const [open, setOpen] = useState(null);
  useEffect(() => { supabase.rpc('owner_staff_work', { p_days: days }).then(({ data, error }) => (error ? showError(error) : setRows(data))); }, [days]);
  const words = (action) => { const k = `act_${action}`; const s = t(k, { who: t('adm_someone') }); return s === k ? action.replace(/[._]/g, ' ') : s; };
  return (
    <>
      <div className="chip-row">{[7, 30, 90, 365].map((n) => <button key={n} className={`btn small ${n === days ? 'primary' : ''}`} aria-pressed={n === days} onClick={() => setDays(n)}>{t('ins_days', { n })}</button>)}</div>
      <section className="card admin-list">
        {!rows && <ListLoading />}
        {rows?.length === 0 && <p className="muted small">{t('adm_auditEmpty')}</p>}
        {rows?.map((w) => (
          <div key={w.actor_id}>
            <button className="ins-staff" aria-expanded={open === w.actor_id} onClick={() => setOpen(open === w.actor_id ? null : w.actor_id)}>
              <Avatar profile={{ id: w.profile_id, display_name: w.name, avatar_url: w.avatar }} size={44} />
              <span className="grow"><strong>{w.name}</strong><span className="muted small block">{w.role ? t(`role_${w.role}`) : t('work_left')}{w.last_at ? ` · ${t.ago(w.last_at)}` : ''}</span></span>
              <span className="ins-total"><strong>{w.total}</strong><span className="muted small">{t(w.total === 1 ? 'work_action' : 'work_actions')}</span></span>
            </button>
            {open === w.actor_id && (
              <div className="ins-open">
                <p className="muted small">{t('work_line', { days: w.days, undone: w.undone, time: w.seconds < 3600 ? `${Math.floor(w.seconds / 60)} min` : `${Math.floor(w.seconds / 3600)} h ${Math.floor((w.seconds % 3600) / 60)} min` })}</p>
                {w.actions.map((a) => <div key={a.name} className="ins-row"><span className="grow">{words(a.name)}</span><strong>{a.n}</strong></div>)}
                {w.total > 0 && <Log actor={w.actor_id} />}
              </div>
            )}
          </div>
        ))}
      </section>
    </>
  );
}

export function ProblemsAdmin() {
  const t = useT();
  const [done, setDone] = useState(false);
  const [rows, setRows] = useState(null);
  const [end, setEnd] = useState(true);
  const load = useCallback(async (before = null) => {
    const { data, error } = await supabase.rpc('staff_problems', { p_done: done, p_before: before });
    if (error) return showError(error);
    setEnd(data.length < 40);
    setRows((old) => (before ? [...(old || []), ...data] : data));
  }, [done]);
  useEffect(() => { setRows(null); load(); }, [load]);
  return (
    <>
      <div className="chip-row">{[false, true].map((v) => <button key={String(v)} className={`btn small ${v === done ? 'primary' : ''}`} aria-pressed={v === done} onClick={() => setDone(v)}>{t(v ? 'prob_done' : 'prob_open')}</button>)}</div>
      {!rows && <ListLoading />}
      {rows?.length === 0 && <p className="muted small">{t(done ? 'adm_auditEmpty' : 'prob_none')}</p>}
      {rows?.map((p) => <ProblemRow key={p.id} p={p} reload={load} />)}
      {!end && rows?.length > 0 && <button className="btn" onClick={() => load(rows[rows.length - 1].id)}>{t('prob_older')}</button>}
    </>
  );
}

function ProblemRow({ p, reload }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const short = crashInShort(p.body);
  const copy = () => navigator.clipboard?.writeText(problemText(p)).then(() => toast(t('prob_copied')), () => {});
  const [answering, setAnswering] = useState(false);
  const [answer, setAnswer] = useState('');
  const [busy, setBusy] = useState(false);
  const [pictures, setPictures] = useState(null);
  useEffect(() => () => pictures?.forEach((u) => URL.revokeObjectURL(u)), [pictures]);
  const act = async (what) => { setBusy(true); try { await what(); await reload(); } catch (e) { showError(e); } finally { setBusy(false); } };
  const status = (to, words = '') => act(async () => {
    const { error } = await supabase.rpc('handle_problem', { p_id: p.id, p_status: to, p_answer: words });
    if (error) throw error;
    if (words) { setAnswering(false); setAnswer(''); toast(t('prob_answered')); }
  });
  return (
    <section className="card">
      <a className="row" href={`#/u/${p.username}`}>
        <Avatar profile={{ id: p.profile_id, display_name: p.name, avatar_url: p.avatar }} size={40} />
        <span className="grow"><strong>{p.name}</strong><span className="muted small block">{t(`prob_${p.kind}`)} · {t.ago(p.created_at)}{p.status === 'doing' ? ` · ${t('prob_doing')}` : ''}</span></span>
      </a>
      {short ? <><p className="prob-words"><strong>{t('prob_crash')}</strong>{'\n'}<span className="small">{open ? tidyCrash(p.body).split('\n').slice(1).join('\n') : short}</span></p><button type="button" className="link-btn small" aria-expanded={open} onClick={() => setOpen(!open)}>{t(open ? 'prob_less' : 'prob_more')}</button></> : <p className="prob-words">{p.body}</p>}
      {p.files.length > 0 && !pictures && <button className="btn small" onClick={() => problemPictures(p.files).then(setPictures, showError)}>{t('prob_see', { n: p.files.length })}</button>}
      {pictures && <div className="prob-shots">{pictures.map((u) => <a key={u} href={u} target="_blank" rel="noreferrer"><img src={u} alt={t('prob_shot')} /></a>)}</div>}
      {p.device && <p className="muted small">{p.device}</p>}
      {p.answer && <p className="small">{t('prob_porch')}: {p.answer}{p.handled_by ? ` (@${p.handled_by})` : ''}</p>}
      {answering && (
        <form className="form" onSubmit={(e) => { e.preventDefault(); if (answer.trim()) status('done', answer.trim()); }}>
          <textarea value={answer} maxLength={1000} rows={3} placeholder={t('prob_answerHint')} onChange={(e) => setAnswer(e.target.value)} />
          <button className="btn primary small" disabled={busy || !answer.trim()}>{t('prob_sendAnswer')}</button>
        </form>
      )}
      <div className="row wrap">
        <button type="button" className="btn small" onClick={copy}>{t('copy')}</button>
        <button className="btn small" disabled={busy} onClick={() => setAnswering(!answering)}>{t(answering ? 'cancel' : 'prob_answer')}</button>
        {p.status === 'new' && <button className="btn small" disabled={busy} onClick={() => status('doing')}>{t('prob_doing')}</button>}
        <button className="btn small" disabled={busy} onClick={() => status(p.status === 'done' ? 'new' : 'done')}>{t(p.status === 'done' ? 'prob_again' : 'prob_done')}</button>
        <button className="btn small danger" disabled={busy} onClick={async () => { if (await ask(t('prob_deleteAsk'), { danger: true, confirm: t('delete') })) act(() => deleteProblem(p)); }}>{t('delete')}</button>
      </div>
    </section>
  );
}
