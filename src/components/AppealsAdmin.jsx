import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { limitedThings } from '../lib/limits.js';
import { Avatar } from './Bits.jsx';

// Staff → Appeals: people who ask to look again at a limit, a suspension or a ban. The database decides who may answer which.
export function AppealsAdmin() {
  const t = useT();
  const [done, setDone] = useState(false);
  const [rows, setRows] = useState(null);
  const [end, setEnd] = useState(true);
  const load = useCallback(async (before = null) => {
    const { data, error } = await supabase.rpc('staff_appeals', { p_done: done, p_before: before });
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
      {rows?.map((a) => <AppealRow key={a.id} a={a} reload={load} />)}
      {!end && rows?.length > 0 && <button className="btn" onClick={() => load(rows[rows.length - 1].id)}>{t('prob_older')}</button>}
    </>
  );
}

function AppealRow({ a, reload }) {
  const t = useT();
  const [answer, setAnswer] = useState('');
  const [busy, setBusy] = useState(false);
  async function decide(accept) {
    setBusy(true);
    const { error } = await supabase.rpc('answer_appeal', { p_id: a.id, p_accept: accept, p_answer: answer.trim() });
    setBusy(false);
    if (error) return showError(error);
    toast(t(accept ? 'appeal_lifted' : 'appeal_kept'));
    reload();
  }
  const what = a.kind === 'limit' ? t('appeal_cant', { things: limitedThings(a.about) }) : t(a.kind === 'ban' ? 'adm_state_banned' : 'adm_state_suspended');
  return (
    <section className="card">
      <a className="row" href={`#/u/${encodeURIComponent(a.username)}`}>
        <Avatar profile={{ id: a.profile_id, display_name: a.name, avatar_url: a.avatar }} size={40} />
        <span className="grow"><strong>{a.name}</strong><span className="muted small block">{what}{a.about.until ? ` · ${t('adm_until', { date: t.date(a.about.until) })}` : ''} · {t.ago(a.created_at)}</span></span>
      </a>
      <p className="muted small">{t('appeal_because', { why: a.about.why || t('suspendedNoReason') })}</p>
      <p className="prob-words">{a.body}</p>
      {a.status !== 'open' && <p className="small"><strong>{t(a.status === 'accepted' ? 'appeal_lifted' : 'appeal_kept')}</strong>{a.answer ? ` · ${a.answer}` : ''}{a.answered_by ? ` (@${a.answered_by})` : ''}</p>}
      {a.status === 'open' && !a.can_answer && <p className="muted small">{t('appeal_notYou')}</p>}
      {a.status === 'open' && a.can_answer && (
        <div className="form">
          <textarea value={answer} maxLength={1000} rows={3} placeholder={t('appeal_answerHint')} onChange={(e) => setAnswer(e.target.value)} />
          <div className="row wrap">
            <button className="btn primary small" disabled={busy} onClick={() => decide(true)}>{t('appeal_lift')}</button>
            <button className="btn small" disabled={busy || !answer.trim()} onClick={() => decide(false)}>{t('appeal_keep')}</button>
          </div>
        </div>
      )}
    </section>
  );
}
