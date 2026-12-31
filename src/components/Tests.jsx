import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Icon } from './Icons.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { questions as personalityQuestions } from '../lib/personality.js';
import { brain, brainResult, eq, eqResult, pickPuzzles, readBrain, readEq } from '../lib/tests.js';
import { Sheet } from './apps/Shared.jsx';
import { Audience, PersonalityTest } from './Personality.jsx';

const BLUE = '#2468C8';
const TESTS = {
  brain: { read: readBrain, color: () => BLUE, face: '🧠', small: (t, r) => t('bt_small', { n: r.right, all: r.all }) },
  feelings: { read: readEq, color: (r) => r.color, face: '💛', small: (t, r) => t('eq_small', { part: r.strength }) },
};

async function saveTest(test, result, audience) {
  const { error } = await supabase.rpc('save_test', { p_test: test, p_result: result, p_for: audience });
  if (error) showError(error);
  return !error;
}

/** A result in someone's About: tap it to see more. */
export function TestCard({ test, code, audience, mine, name, still, onChanged }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [testing, setTesting] = useState(false);
  const [who, setWho] = useState(audience || 'friends');
  const close = useCallback(() => setTesting(false), []);
  const { read, color, small } = TESTS[test];
  const r = read(code);
  if (!r) return null;
  const inside = <><span className="pt-face"><Emoji e={r.emoji} /></span><span className="grow"><strong>{r.name}</strong><small>{small(t, r)}</small></span></>;
  if (still) return <div className="pt-card" style={{ '--pt': color(r), cursor: 'default' }}>{inside}</div>;
  async function pick(a) {
    const before = who; setWho(a);
    if (await saveTest(test, code, a)) onChanged?.(); else setWho(before);
  }
  async function remove() {
    if (!(await ask(t('pt_removeSure'))) || !(await saveTest(test, '', who))) return;
    setOpen(false); toast(t('pt_removed')); onChanged?.();
  }
  return (
    <>
      <button type="button" className="pt-card" style={{ '--pt': color(r) }} onClick={() => setOpen(true)}>{inside}<Icon name="right" size={18} /></button>
      {open && (
        <Sheet title={mine ? t(`${test}_title`) : t(`${test}_theirs`, { name })} onClose={() => setOpen(false)}>
          <ResultPage test={test} r={r} />
          {mine && <Audience value={who} onPick={pick} />}
          {mine && <button type="button" className="btn danger" onClick={remove}>{t('pt_remove')}</button>}
          <button type="button" className={`btn ${mine ? '' : 'primary'}`} onClick={() => { setOpen(false); setTesting(true); }}>{t(mine ? 'pt_again' : 'pt_takeYourself')}</button>
        </Sheet>
      )}
      {testing && <OneTest test={test} onClose={close} onChanged={onChanged} />}
    </>
  );
}

/** On your own profile, one line for the tests you haven't taken yet. */
export function TakeTest({ left, onChanged }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [testing, setTesting] = useState(null);
  const close = useCallback(() => setTesting(null), []);
  if (!left.length && !testing) return null;
  const faces = { personality: '🧩', brain: '🧠', feelings: '💛' };
  const n = { personality: personalityQuestions.length, brain: 20, feelings: eq.questions.length };
  return (
    <>
      {left.length > 0 && (
        <button type="button" className="pt-card" onClick={() => setOpen(true)}>
          <span className="pt-face"><Emoji e={faces[left[0]]} /></span>
          <span className="grow"><strong>{t('tt_take')}</strong><small>{left.map((k) => t(`${k}_short`)).join(', ')}</small></span>
          <Icon name="right" size={18} />
        </button>
      )}
      {open && (
        <Sheet title={t('tt_take')} onClose={() => setOpen(false)}>
          {left.map((k) => (
            <button key={k} type="button" className="pt-card" onClick={() => { setOpen(false); setTesting(k); }}>
              <span className="pt-face"><Emoji e={faces[k]} /></span>
              <span className="grow"><strong>{t(`${k}_title`)}</strong><small>{t(`${k}_hint`, { n: n[k] })}</small></span>
              <Icon name="right" size={18} />
            </button>
          ))}
        </Sheet>
      )}
      {testing && <OneTest test={testing} onClose={close} onChanged={onChanged} />}
    </>
  );
}

function OneTest({ test, onClose, onChanged }) {
  if (test === 'personality') return <PersonalityTest onClose={onClose} onChanged={onChanged} />;
  return test === 'brain' ? <BrainTest onClose={onClose} onChanged={onChanged} /> : <EqTest onClose={onClose} onChanged={onChanged} />;
}

export function ResultPage({ test, r }) {
  const t = useT();
  return (
    <div className="pt-page" style={{ '--pt': TESTS[test].color(r) }}>
      <div className="pt-hero">
        <Emoji e={r.emoji} />
        <h2>{r.name}</h2>
        {test === 'brain' ? <span className="pt-letters">{t('bt_of', { n: r.right, all: r.all })}</span> : <p>{r.line}</p>}
      </div>
      {test === 'feelings' && <p>{r.about}</p>}
      {r.parts.map((p) => (
        <div key={p.name} className="tt-part">
          <span>{p.name}</span><b>{test === 'brain' ? `${p.right}/${p.all}` : `${p.percent}%`}</b>
          <i><em style={{ width: `${test === 'brain' ? (p.right / p.all) * 100 : p.percent}%` }} /></i>
        </div>
      ))}
      {test === 'feelings' && <><h4>{t('eq_tip')}</h4><p>{r.tip}</p></>}
      <p className="small muted">{t(test === 'brain' ? 'bt_fun' : 'eq_fun')}</p>
    </div>
  );
}

/** What the tests have in common: the whole screen, how far you are, and a question before everything is lost. */
function Stage({ title, at, of, going, onBack, onClose, children }) {
  const t = useT();
  const box = useRef(null);
  const asking = useRef(false);
  const leave = useCallback(async () => {
    if (asking.current) return;
    asking.current = true;
    const yes = !going || await ask(t('tt_stop'), { confirm: t('tt_stopYes') });
    asking.current = false;
    if (yes) onClose();
  }, [going, onClose, t]);
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape' && !document.querySelector('.modal-backdrop')) leave(); };
    window.addEventListener('keydown', onKey);
    document.body.style.overflow = 'hidden';
    return () => { window.removeEventListener('keydown', onKey); document.body.style.overflow = ''; };
  }, [leave]);
  useEffect(() => { box.current?.scrollTo(0, 0); box.current?.querySelector('h2')?.focus?.({ preventScroll: true }); }, [at]);
  return createPortal(
    <div className="pt-test" role="dialog" aria-modal="true" aria-label={title} ref={box}>
      <div className="pt-top">
        {onBack ? <button type="button" className="icon-btn" aria-label={t('pt_before')} onClick={onBack}><Icon name="arrowBack" size={22} /></button> : <span className="pt-gap" />}
        {at >= 0 && at < of ? <div className="pt-bar" role="progressbar" aria-valuemin={0} aria-valuemax={of} aria-valuenow={at + 1}><i style={{ width: `${(at / of) * 100}%` }} /></div> : <span className="grow" />}
        <button type="button" className="icon-btn" aria-label={t('close')} onClick={leave}><Icon name="close" size={22} /></button>
      </div>
      {children}
    </div>,
    document.body,
  );
}

function Begin({ test, faces, n, onStart }) {
  const t = useT();
  return (
    <div className="pt-start">
      <div className="pt-many">{faces.map((e) => <Emoji key={e} e={e} />)}</div>
      <h2 tabIndex={-1}>{t(`${test}_start`)}</h2>
      <p className="muted">{t(`${test}_startText`, { n, s: brain.seconds })}</p>
      <button type="button" className="btn primary" onClick={onStart}>{t('pt_start')}</button>
      <p className="small muted">{t('pt_private')}</p>
    </div>
  );
}

function Finish({ test, code, onClose, onChanged }) {
  const t = useT();
  const [who, setWho] = useState('friends');
  const [busy, setBusy] = useState(false);
  async function keep() {
    setBusy(true);
    const ok = await saveTest(test, code, who);
    setBusy(false);
    if (ok) { toast(t('pt_saved')); onChanged?.(); onClose(); }
  }
  return (
    <div className="pt-result">
      <ResultPage test={test} r={TESTS[test].read(code)} />
      <Audience value={who} onPick={setWho} />
      <button type="button" className="btn primary" disabled={busy} onClick={keep}>{t(who === 'only_me' ? 'pt_keep' : 'pt_show')}</button>
      <button type="button" className="btn" onClick={onClose}>{t('pt_dont')}</button>
    </div>
  );
}

function BrainTest({ onClose, onChanged }) {
  const t = useT();
  const puzzles = useMemo(() => pickPuzzles(), []);
  const [given, setGiven] = useState([]);
  const [at, setAt] = useState(-1);
  const [left, setLeft] = useState(brain.seconds);
  const going = useRef(0);
  const q = puzzles[at];
  const answer = useCallback((v) => {
    clearTimeout(going.current);
    setGiven((old) => { const next = [...old]; next[at] = v; return next; });
    going.current = setTimeout(() => setAt(at + 1), v === null ? 0 : 260);
  }, [at]);
  useEffect(() => () => clearTimeout(going.current), []);
  useEffect(() => {
    if (at < 0 || at >= puzzles.length) return undefined;
    // by the clock, so a sleeping tab doesn't give more time
    const end = Date.now() + brain.seconds * 1000;
    setLeft(brain.seconds);
    const tick = setInterval(() => {
      const s = Math.ceil((end - Date.now()) / 1000);
      setLeft(Math.max(0, s));
      if (s <= 0) { clearInterval(tick); answer(null); }
    }, 250);
    return () => clearInterval(tick);
  }, [at, puzzles, answer]);
  return (
    <Stage title={t('brain_title')} at={at} of={puzzles.length} going={at >= 0} onClose={onClose}>
      {at < 0 && <Begin test="brain" faces={['🧩', '🔢', '🧠', '🔷', '💡']} n={puzzles.length} onStart={() => setAt(0)} />}
      {q && (
        <div className="pt-ask bt-ask" key={at}>
          <span className="muted small">{t('pt_of', { a: at + 1, b: puzzles.length })} · <span className={left <= 10 ? 'bt-late' : ''}>{t('bt_left', { n: left })}</span></span>
          <h2 tabIndex={-1}>{q.kind === 'logic' ? q.ask : t(`bt_${q.kind}`)}</h2>
          <Puzzle q={q} picked={given[at]} onPick={answer} />
          <button type="button" className="btn" onClick={() => answer(null)}>{t('bt_skip')}</button>
        </div>
      )}
      {at >= puzzles.length && <Finish test="brain" code={brainResult(puzzles, given)} onClose={onClose} onChanged={onChanged} />}
    </Stage>
  );
}

function Puzzle({ q, picked, onPick }) {
  const t = useT();
  const choice = (v, inside, label) => <button key={v} type="button" className={picked === v ? 'on' : ''} aria-label={label} aria-pressed={picked === v} onClick={() => onPick(v)}>{inside}</button>;
  if (q.kind === 'pattern') {
    return (
      <>
        <div className="bt-cells">{q.cells.map((c, i) => <span key={i}><Cell c={c} /></span>)}<span className="bt-hole">?</span></div>
        <div className="bt-pick three">{q.options.map((o, v) => choice(v, <Cell c={o} />, t('bt_option', { n: v + 1 })))}</div>
      </>
    );
  }
  if (q.kind === 'turn') {
    return (
      <>
        <div className="bt-shape"><Blocks at={q.shape} /></div>
        <div className="bt-pick two">{q.options.map((o, v) => choice(v, <Blocks at={o} />, t('bt_option', { n: v + 1 })))}</div>
      </>
    );
  }
  return (
    <>
      {q.kind === 'number' ? <p className="bt-row">{q.row.map((n, i) => <b key={i}>{n}</b>)}<b className="bt-hole">?</b></p> : <p className="bt-story">{q.text}</p>}
      <div className={q.kind === 'number' ? 'bt-pick wide' : 'pt-answers'}>{q.options.map((o, v) => choice(v, o))}</div>
    </>
  );
}

// Tests.kt draws the same: [shape, how many, filled, turned] in a square of 100
const CELL = { 1: [28, [50]], 2: [18, [28, 72]], 3: [13, [18, 50, 82]] };
function Cell({ c: [shape, many, fill, turn] }) {
  const [r, xs] = CELL[many];
  const draw = { className: `bt-fill${fill}`, strokeWidth: 5 };
  return (
    <svg viewBox="0 0 100 100" aria-hidden="true">
      {xs.map((x) => (
        <g key={x} transform={`translate(${x} 50) rotate(${turn}) scale(${r / 28})`}>
          {shape === 0 && <circle r="25" {...draw} vectorEffect="non-scaling-stroke" />}
          {shape > 0 && <path d={['', 'M-23-23H23V23H-23Z', 'M0-27 27 22H-27Z', 'M0-29 24 0 0 29-24 0Z', 'M0-28 26 2H11V27H-11V2H-26Z'][shape]} {...draw} strokeLinejoin="round" vectorEffect="non-scaling-stroke" />}
        </g>
      ))}
    </svg>
  );
}
function Blocks({ at }) {
  const w = Math.max(...at.map(([x]) => x)) + 1; const h = Math.max(...at.map(([, y]) => y)) + 1;
  return <svg viewBox="0 0 100 100" aria-hidden="true">{at.map(([x, y]) => <rect key={`${x},${y}`} x={50 + (x - w / 2) * 22 + 1} y={50 + (y - h / 2) * 22 + 1} width="20" height="20" rx="4" className="bt-block" />)}</svg>;
}

function EqTest({ onClose, onChanged }) {
  const t = useT();
  const [given, setGiven] = useState([]);
  const [at, setAt] = useState(-1);
  const going = useRef(0);
  useEffect(() => () => clearTimeout(going.current), []);
  const q = eq.questions[at];
  function answer(v) {
    setGiven((old) => { const next = [...old]; next[at] = v; return next; });
    clearTimeout(going.current);
    going.current = setTimeout(() => setAt(at + 1), 220);
  }
  const answers = q && (q.options ? q.options.map((o, v) => [o.text, v]) : eq.answers.map((a, v) => [a, v]).reverse());
  return (
    <Stage title={t('feelings_title')} at={at} of={eq.questions.length} going={given.length > 0} onClose={onClose}
      onBack={at >= 0 ? () => { clearTimeout(going.current); setAt(at - 1); } : null}>
      {at < 0 && <Begin test="feelings" faces={eq.parts.map((p) => p.emoji)} n={eq.questions.length} onStart={() => setAt(0)} />}
      {q && (
        <div className="pt-ask">
          <span className="muted small">{t('pt_of', { a: at + 1, b: eq.questions.length })}</span>
          <h2 tabIndex={-1}>{q.text}</h2>
          <div className="pt-answers">{answers.map(([a, v]) => <button key={v} type="button" className={given[at] === v ? 'on' : ''} aria-pressed={given[at] === v} onClick={() => answer(v)}>{a}</button>)}</div>
        </div>
      )}
      {at >= eq.questions.length && <Finish test="feelings" code={eqResult(given)} onClose={onClose} onChanged={onChanged} />}
    </Stage>
  );
}
