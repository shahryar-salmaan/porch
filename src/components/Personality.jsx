import { useCallback, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Icon } from './Icons.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { answers, questions, readResult, resultOf } from '../lib/personality.js';
import { Sheet } from './apps/Shared.jsx';

const AUDIENCES = [['everyone', 'vis_everyone', 'globe'], ['friends', 'vis_friends', 'friends'], ['only_me', 'onlyMe', 'lock']];

// Closed by accident? The answers so far are still there until the page is loaded again.
let started = { who: null, given: [] };

/** The coloured line in someone's About: tap it to read what the type is like. */
export function PersonalityCard({ type, result, audience, mine, name, still, onChanged }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [testing, setTesting] = useState(false);
  const close = useCallback(() => setTesting(false), []);
  const inside = (
    <>
      <span className="pt-face"><Emoji e={type.emoji} /></span>
      <span className="grow"><strong>{type.name}</strong><small>{type.letters} · {type.line}</small></span>
    </>
  );
  // in "View as" nothing can be pressed
  if (still) return <div className="pt-card" style={{ '--pt': type.color, cursor: 'default' }}>{inside}</div>;
  return (
    <>
      <button type="button" className="pt-card" style={{ '--pt': type.color }} onClick={() => setOpen(true)}>{inside}<Icon name="right" size={18} /></button>
      {open && (
        <Sheet title={mine ? t('pt_yours') : t('pt_theirs', { name })} onClose={() => setOpen(false)}>
          <TypePage type={type} />
          {mine && <Mine result={result} audience={audience} onChanged={onChanged} onGone={() => setOpen(false)} />}
          <button type="button" className={`btn ${mine ? '' : 'primary'}`} onClick={() => { setOpen(false); setTesting(true); }}>{t(mine ? 'pt_again' : 'pt_take')}</button>
        </Sheet>
      )}
      {testing && <PersonalityTest onClose={close} onChanged={onChanged} />}
    </>
  );
}

export function PersonalityInvite({ onChanged }) {
  const t = useT();
  const [testing, setTesting] = useState(false);
  const close = useCallback(() => setTesting(false), []);
  return (
    <>
      <button type="button" className="pt-card" onClick={() => setTesting(true)}>
        <span className="pt-face"><Emoji e="🧩" /></span>
        <span className="grow"><strong>{t('pt_take')}</strong><small>{t('pt_takeHint', { n: questions.length })}</small></span>
        <Icon name="right" size={18} />
      </button>
      {testing && <PersonalityTest onClose={close} onChanged={onChanged} />}
    </>
  );
}

function TypePage({ type }) {
  const t = useT();
  return (
    <div className="pt-page" style={{ '--pt': type.color }}>
      <div className="pt-hero">
        <Emoji e={type.emoji} />
        <h2>{type.name}</h2>
        <span className="pt-letters">{type.letters}</span>
        <p>{type.line}</p>
      </div>
      <p>{type.about}</p>
      {type.leans.map((l) => (
        <div key={l.a} className="pt-lean" role="img" aria-label={t('pt_lean', { percent: l.percent, side: l.says })}>
          <span className={l.first ? 'on' : ''}>{l.a}</span><b>{l.percent}%</b><span className={l.first ? '' : 'on'}>{l.b}</span>
          <i><em style={{ left: `${l.first ? 100 - l.percent : l.percent}%` }} /></i>
        </div>
      ))}
      <h4>{t('pt_good')}</h4>
      <div className="badge-list">{type.good.map((g) => <span key={g} className="badge-chip">{g}</span>)}</div>
      <h4>{t('pt_careful')}</h4><p>{type.careful}</p>
      <h4>{t('pt_friend')}</h4><p>{type.friend}</p>
      <p className="small muted">{t('pt_fun')}</p>
    </div>
  );
}

function Mine({ result, audience, onGone, onChanged }) {
  const t = useT();
  const save = useSave(onChanged);
  const [who, setWho] = useState(audience || 'friends');
  return (
    <>
      <Audience value={who} onPick={async (a) => { const before = who; setWho(a); if (!(await save(result, a))) setWho(before); }} />
      <button type="button" className="btn danger" onClick={async () => { if (await ask(t('pt_removeSure')) && await save('', who)) { onGone(); toast(t('pt_removed')); } }}>{t('pt_remove')}</button>
    </>
  );
}

function Audience({ value, onPick }) {
  const t = useT();
  return (
    <div className="pt-who" role="group" aria-label={t('ab_whoSees')}>
      <span className="ep-label">{t('ab_whoSees')}</span>
      <div className="row">
        {AUDIENCES.map(([k, label, icon]) => <button key={k} type="button" className={`chip ${value === k ? 'on' : ''}`} aria-pressed={value === k} onClick={() => onPick(k)}><Icon name={icon} size={16} /> {t(label)}</button>)}
      </div>
    </div>
  );
}

function useSave(onChanged) {
  return async (result, audience) => {
    const { error } = await supabase.rpc('save_personality', { p_result: result, p_for: audience });
    if (error) { showError(error); return false; }
    onChanged?.();
    return true;
  };
}

export function PersonalityTest({ onClose, onChanged }) {
  const { me } = useApp();
  const t = useT();
  const save = useSave(onChanged);
  const [given, setGiven] = useState(() => (started.who === me.id ? started.given : []));
  const [at, setAt] = useState(() => (started.who === me.id ? Math.min(started.given.length, questions.length - 1) : -1));
  const [who, setWho] = useState('friends');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const box = useRef(null);
  const going = useRef(0);
  const result = done ? resultOf(given) : null;
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', onKey);
    document.body.style.overflow = 'hidden';
    return () => { window.removeEventListener('keydown', onKey); document.body.style.overflow = ''; clearTimeout(going.current); };
  }, [onClose]);
  useEffect(() => { box.current?.scrollTo(0, 0); box.current?.querySelector('h2')?.focus?.({ preventScroll: true }); }, [at, done]);

  function answer(v) {
    const next = [...given]; next[at] = v;
    setGiven(next);
    started = { who: me.id, given: next };
    clearTimeout(going.current);
    // a moment to see what you picked
    going.current = setTimeout(() => (at + 1 < questions.length ? setAt(at + 1) : setDone(true)), 220);
  }
  function back() { clearTimeout(going.current); if (done) setDone(false); else if (at >= 0) setAt(at - 1); }
  async function finish() {
    setBusy(true);
    const ok = await save(result, who);
    setBusy(false);
    if (ok) { started = { who: null, given: [] }; toast(t('pt_saved')); onClose(); }
  }

  return createPortal(
    <div className="pt-test" role="dialog" aria-modal="true" aria-label={t('pt_title')} ref={box}>
      <div className="pt-top">
        {at >= 0 ? <button type="button" className="icon-btn" aria-label={t('pt_before')} onClick={back}><Icon name="arrowBack" size={22} /></button> : <span className="pt-gap" />}
        {at >= 0 && !done ? <div className="pt-bar" role="progressbar" aria-valuemin={0} aria-valuemax={questions.length} aria-valuenow={at + 1}><i style={{ width: `${(at / questions.length) * 100}%` }} /></div> : <span className="grow" />}
        <button type="button" className="icon-btn" aria-label={t('close')} onClick={onClose}><Icon name="close" size={22} /></button>
      </div>
      {at < 0 && (
        <div className="pt-start">
          <div className="pt-many">{['🌙', '🧭', '🧩', '🎨', '⚓'].map((e) => <Emoji key={e} e={e} />)}</div>
          <h2>{t('pt_startTitle')}</h2>
          <p className="muted">{t('pt_startText', { n: questions.length })}</p>
          <button type="button" className="btn primary" onClick={() => setAt(0)}>{t('pt_start')}</button>
          <p className="small muted">{t('pt_private')}</p>
        </div>
      )}
      {at >= 0 && !done && (
        <div className="pt-ask">
          <span className="muted small">{t('pt_of', { a: at + 1, b: questions.length })}</span>
          <h2 tabIndex={-1}>{questions[at].text}</h2>
          <div className="pt-answers">
            {answers.map((a, v) => ({ a, v })).reverse().map(({ a, v }) => (
              <button key={v} type="button" className={given[at] === v ? 'on' : ''} aria-pressed={given[at] === v} onClick={() => answer(v)}>{a}</button>
            ))}
          </div>
        </div>
      )}
      {done && result && (
        <div className="pt-result">
          <TypePage type={readResult(result)} />
          <Audience value={who} onPick={setWho} />
          <button type="button" className="btn primary" disabled={busy} onClick={finish}>{t(who === 'only_me' ? 'pt_keep' : 'pt_show')}</button>
          <button type="button" className="btn" onClick={() => { started = { who: null, given: [] }; onClose(); }}>{t('pt_dont')}</button>
        </div>
      )}
    </div>,
    document.body,
  );
}
