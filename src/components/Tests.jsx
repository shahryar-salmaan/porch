import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Icon } from './Icons.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { questions as personalityQuestions, readResult } from '../lib/personality.js';
import { brain, brainResult, eq, eqResult, pickPuzzles, readBrain, readEq, testBadges } from '../lib/tests.js';
import { Sheet } from './apps/Shared.jsx';
import { OverTime, testDay, useTestResults } from './OverTime.jsx';
import { BadgeArt } from './Bits.jsx';
import { Audience, PersonalityTest, saveTest, TypePage } from './Personality.jsx';

const BLUE = '#2468C8';
const TESTS = {
  personality: { read: readResult, color: (r) => r.color },
  brain: { read: readBrain, color: () => BLUE },
  feelings: { read: readEq, color: (r) => r.color },
};

/** One result, opened from its badge or in Edit profile: all of it, on your own who sees it and how you changed, and the test itself. */
export function ResultSheet({ test, d, mine, name, onClose, onChanged }) {
  const t = useT();
  const [testing, setTesting] = useState(false);
  const [who, setWho] = useState(d[`${test}_for`] || 'friends');
  const r = TESTS[test].read(d[test]);
  if (testing) return <OneTest test={test} onClose={onClose} onChanged={onChanged} />;
  if (!r) return null;
  async function pick(a) {
    const before = who; setWho(a);
    if (await saveTest(test, d[test], a)) onChanged?.(); else setWho(before);
  }
  async function remove() {
    if (!(await ask(t('pt_removeSure'))) || !(await saveTest(test, '', who))) return;
    onClose(); toast(t('pt_removed')); onChanged?.();
  }
  return (
    <Sheet title={mine ? t(`${test}_title`) : t(`${test}_theirs`, { name })} onClose={onClose}>
      {test === 'personality' ? <TypePage type={r} /> : <ResultPage test={test} r={r} />}
      {mine && <OverTime test={test} color={TESTS[test].color(r)} />}
      {mine && <Audience value={who} onPick={pick} />}
      {mine && <button type="button" className="btn danger" onClick={remove}>{t('pt_remove')}</button>}
      <button type="button" className={`btn ${mine ? '' : 'primary'}`} onClick={() => setTesting(true)}>{t(mine ? 'pt_again' : 'pt_takeYourself')}</button>
    </Sheet>
  );
}

/** In Edit profile, after the About fields: the only place the tests are offered (people take them a few times). */
export function TestsRow({ onSaved }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  return (
    <>
      <button type="button" className="pt-card" onClick={() => setOpen(true)}>
        <span className="pt-face"><Emoji e="🧩" /></span>
        <span className="grow"><strong>{t('tt_title')}</strong><small>{t('tt_line')}</small></span>
        <Icon name="right" size={18} />
      </button>
      {open && <Sheet title={t('tt_title')} onClose={() => setOpen(false)}><TestsBody onSaved={onSaved} /></Sheet>}
    </>
  );
}

function TestsBody({ onSaved }) {
  const t = useT();
  const { me } = useApp();
  const [d, setD] = useState(null);
  const [testing, setTesting] = useState(null);
  const [past, setPast] = useState(null);
  const [seeing, setSeeing] = useState(null);
  const [again, setAgain] = useState(0);
  const [before] = useTestResults(again);
  const close = useCallback(() => { setTesting(null); setSeeing(null); }, []);
  const changed = () => { setAgain((n) => n + 1); onSaved?.(); };
  useEffect(() => {
    let gone = false;
    supabase.rpc('profile_about', { p_profile: me.id }).then(({ data, error }) => {
      if (gone) return;
      if (error) { showError(error); return; }
      setD((Array.isArray(data) ? data[0] : data) || {});
    });
    return () => { gone = true; };
  }, [me.id, again]);
  if (!d) return null;
  const faces = { personality: '🧩', brain: '🧠', feelings: '💛' };
  const n = { personality: personalityQuestions.length, brain: 20, feelings: eq.questions.length };
  const mine = testBadges(d);
  const left = Object.keys(TESTS).filter((k) => !mine.some((b) => b.test === k));
  const line = (key, face, title, small, onClick) => (
    <button key={key} type="button" className="pt-card" onClick={onClick}>
      <span className="pt-face">{typeof face === 'string' ? <Emoji e={face} /> : face}</span>
      <span className="grow"><strong>{title}</strong><small>{small}</small></span>
      <Icon name="right" size={18} />
    </button>
  );
  return (
    <>
      <p className="muted small">{t('tt_fun')}</p>
      {mine.map((b) => line(b.key, <BadgeArt name={b.icon} size={40} />, b.name, t(`${b.test}_title`), () => setSeeing(b.test)))}
      {left.map((k) => line(k, faces[k], t(`${k}_title`), t(`${k}_hint`, { n: n[k] }), () => setTesting(k)))}
      {/* taken off the profile, but not forgotten */}
      {left.map((k) => {
        const last = before?.find((r) => r.test === k);
        return last && line(`${k}-past`, <BadgeArt name={testBadges({ [k]: last.result })[0]?.icon} size={40} />, t('tt_earlier', { test: t(`${k}_title`) }), t('tt_last', { day: testDay(last.taken_at) }), () => setPast(k));
      })}
      {seeing && <ResultSheet test={seeing} d={d} mine onClose={close} onChanged={changed} />}
      {past && <Sheet title={t(`${past}_title`)} onClose={() => setPast(null)}><OverTime test={past} color={BLUE} /></Sheet>}
      {testing && <OneTest test={testing} onClose={close} onChanged={changed} />}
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
        <BadgeArt name={`test_${test}_${test === 'brain' ? r.from : r.key}`} size={104} />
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
    const ok = await saveTest(test, code, who, true);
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
