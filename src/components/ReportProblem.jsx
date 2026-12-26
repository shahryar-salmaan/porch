import { useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { MOST_SHOTS, sendProblem } from '../lib/problems.js';
import { dontAskGender, myGender, saveGender, shouldAskGender, systemOf, tellFacts } from '../lib/personFacts.js';
import { Icon } from './Icons.jsx';

function browserOf(a) {
  return /Edg\//.test(a) ? 'Edge' : /OPR\//.test(a) ? 'Opera' : /SamsungBrowser/.test(a) ? 'Samsung Internet' : /Firefox/.test(a) ? 'Firefox' : /Chrome/.test(a) ? 'Chrome' : /Safari/.test(a) ? 'Safari' : 'browser';
}

/** Settings → Report a problem. */
export function ReportProblem() {
  const { me } = useApp();
  const t = useT();
  const [kind, setKind] = useState('problem');
  const [words, setWords] = useState('');
  const [files, setFiles] = useState([]);
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState([]);
  const input = useRef(null);
  const device = `Porch website, ${browserOf(navigator.userAgent)}, ${systemOf(navigator.userAgent)}, ${window.innerWidth}×${window.innerHeight}`;
  const load = () => supabase.rpc('my_problems').then(({ data }) => setSent(data || []));
  useEffect(() => { load(); }, [me.id]);
  async function send(e) {
    e.preventDefault();
    setBusy(true);
    try {
      await sendProblem(me.id, kind, words, files.map((f) => f.file), device);
      files.forEach((f) => URL.revokeObjectURL(f.url));
      setWords(''); setFiles([]); toast(t('prob_thanks')); load();
    } catch (err) { showError(err); } finally { setBusy(false); }
  }
  const add = (list) => setFiles((old) => [...old, ...[...list].slice(0, MOST_SHOTS - old.length).map((file) => ({ file, url: URL.createObjectURL(file) }))]);
  return (
    <>
      <form className="card form" onSubmit={send}>
        <h3>{t('set_problem')}</h3>
        <div className="chip-row">{['problem', 'idea', 'other'].map((k) => <button type="button" key={k} className={`btn small ${k === kind ? 'primary' : ''}`} aria-pressed={k === kind} onClick={() => setKind(k)}>{t(`prob_kind_${k}`)}</button>)}</div>
        <textarea rows={5} maxLength={2000} value={words} onChange={(e) => setWords(e.target.value)} placeholder={t(kind === 'idea' ? 'prob_ideaHint' : 'prob_hint')} />
        <div className="prob-shots">
          {files.map((f, i) => (
            <span key={f.url}><img src={f.url} alt={t('prob_shot')} />
              <button type="button" aria-label={t('remove')} disabled={busy} onClick={() => { URL.revokeObjectURL(f.url); setFiles(files.filter((_, x) => x !== i)); }}><Icon name="close" size={14} /></button></span>
          ))}
          {files.length < MOST_SHOTS && <button type="button" className="prob-add" disabled={busy} onClick={() => input.current?.click()} aria-label={t('prob_add')}><Icon name="image" size={22} /></button>}
        </div>
        <input ref={input} type="file" accept="image/*" multiple hidden onChange={(e) => { add(e.target.files); e.target.value = ''; }} />
        <p className="muted small">{t('prob_shotsHelp')} {t('prob_device', { device })}</p>
        <button className="btn primary" disabled={busy || words.trim().length < 5}>{busy ? t('prob_sending') : t('send')}</button>
      </form>
      {sent.length > 0 && (
        <section className="card">
          <h3>{t('prob_sent')}</h3>
          {sent.map((p) => (
            <div key={p.id} className="prob-mine">
              <p className="prob-words">{p.body}</p>
              <p className="muted small">{t(`prob_status_${p.status}`)} · {t.ago(p.created_at)}</p>
              {p.answer && <p><strong>{t('prob_porch')}:</strong> {p.answer}</p>}
            </div>
          ))}
        </section>
      )}
    </>
  );
}

/** Home asks once, in a small card. This is also where the website tells its facts, once a week. */
export function GenderQuestion() {
  const { me } = useApp();
  const t = useT();
  const [show, setShow] = useState(false);
  const page = me?.is_page || me?.is_bot;
  useEffect(() => {
    tellFacts().catch(() => {});
    if (!page) shouldAskGender().then(setShow, () => {});
  }, [page]);
  if (!show || page) return null;
  const close = () => { setShow(false); dontAskGender(); };
  return (
    <section className="card">
      <div className="row"><strong className="grow">{t('gender_ask')}</strong><button className="icon-btn" aria-label={t('gender_dontAsk')} onClick={close}><Icon name="close" size={18} /></button></div>
      <p className="muted small">{t('gender_why')}</p>
      <div className="row wrap">{['female', 'male', 'private'].map((g) => <button key={g} className="btn small" onClick={() => { close(); saveGender(g).then(() => toast(t('prob_thanksShort')), showError); }}>{t(`gender_${g}`)}</button>)}</div>
    </section>
  );
}

/** Settings → Account. */
export function GenderSetting() {
  const t = useT();
  const [value, setValue] = useState(null);
  useEffect(() => { myGender().then(setValue, () => {}); }, []);
  if (value === null) return null;
  return (
    <section className="card form">
      <h3>{t('gender_about')}</h3>
      <label>{t('gender')}
        <select value={value} onChange={(e) => { const before = value; const g = e.target.value; setValue(g); saveGender(g).then(() => toast(t('saved')), (err) => { setValue(before); showError(err); }); }}>
          {['', 'female', 'male', 'private'].map((g) => <option key={g} value={g}>{t(g ? `gender_${g}` : 'gender_none')}</option>)}
        </select>
      </label>
      <p className="muted small">{t('gender_why')}</p>
    </section>
  );
}
