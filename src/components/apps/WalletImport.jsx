import { useEffect, useMemo, useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { newId, save, saveMany } from '../../lib/apps/store.js';
import { showDay } from '../../lib/apps/dates.js';
import { accountColor, categoryColor, categoryEmoji, symbol } from '../../lib/apps/wallet.js';
import { keepAmounts, planImport, readEntries } from '../../lib/apps/walletImport.js';
import { seen } from '../../lib/apps/walletEyes.js';
import { Icon } from '../Icons.jsx';
import { Chips, Sheet } from './Shared.jsx';
import { SmallSign } from './WalletSign.jsx';
import { KIND_ICON } from './Wallet.jsx';

/** The file's words, or which message to show. Read here only; it is never sent anywhere. */
async function wordsOf(file) {
  if (file.size > 10e6) throw 'wi_big';
  const bytes = new Uint8Array(await file.arrayBuffer());
  if ((bytes[0] === 0x50 && bytes[1] === 0x4b) || (bytes[0] === 0xd0 && bytes[1] === 0xcf)) throw 'wi_excel';
  return new TextDecoder(bytes[0] === 0xff && bytes[1] === 0xfe ? 'utf-16le' : bytes[0] === 0xfe && bytes[1] === 0xff ? 'utf-16be' : 'utf-8').decode(bytes);
}

/** History from another money app: choose its file, see what was found, and only then add it. */
export function WalletImport({ me, accounts, entries, cats, ready, main, onClose }) {
  const t = useT();
  const [text, setText] = useState(null);
  const [problem, setProblem] = useState(null);
  const [dayFirst, setDayFirst] = useState(true);
  const [into, setInto] = useState(null);
  const [plan, setPlan] = useState(null);
  const [step, setStep] = useState(null); // how many are saved while it adds them
  const [done, setDone] = useState(null);
  const live = accounts.filter((a) => !a.archived);
  const fallback = live.find((a) => a.id === into) || live[0] || null;
  const found = useMemo(() => text && readEntries(text, { mine: cats, currency: fallback?.currency || main, dayFirst }), [text, cats, fallback?.currency, main, dayFirst]);
  const busy = step != null;

  async function choose(e) {
    const file = e.target.files[0]; e.target.value = '';
    if (!file) return;
    setProblem(null); setText(null); setPlan(null);
    try {
      const words = await wordsOf(file);
      if (readEntries(words)?.rows.length) setText(words); else setProblem('wi_notTable');
    } catch (why) { setProblem(typeof why === 'string' ? why : 'wi_notTable'); }
  }
  useEffect(() => {
    if (!found || !ready || busy || done) return undefined;
    let here = true;
    planImport(found, { who: me.id, accounts, entries, mine: cats, fallback }).then((p) => here && setPlan(p));
    return () => { here = false; };
  }, [found, ready, busy, done, me.id, accounts, entries, cats, fallback]);

  const full = plan && (entries.length + plan.entries.length > 50000 || accounts.length + plan.newAccounts.length > 50);
  async function add() {
    const before = accounts, list = plan.entries, total = list.length;
    setStep(0);
    const made = (await Promise.all(plan.newAccounts.map((a) => save('wallet_accounts', a)))).every(Boolean);
    const sent = made ? await saveMany('wallet_entries', list, setStep) : [];
    // only what really arrived moves the starting amounts, so what an account shows never changes
    const kept = keepAmounts(before, sent);
    await Promise.all(kept.map((a) => save('wallet_accounts', a)));
    const own = sent.length ? plan.categories.slice(0, Math.max(0, 200 - cats.length)).map((c, i) => ({ id: newId(), ...c, emoji: '🏷️', hidden: false, budget: null, position: cats.length + i, deleted: false })) : [];
    own.forEach((c) => save('wallet_categories', c));
    setDone({ sent, total, own, made: made ? plan.newAccounts : [], old: before.filter((a) => kept.some((k) => k.id === a.id)) });
    setStep(null);
  }
  async function undo() {
    setStep(0);
    const gone = await saveMany('wallet_entries', done.sent.map((e) => ({ ...e, deleted: true })), setStep);
    if (gone.length === done.sent.length) {
      await Promise.all([...done.old.map((a) => save('wallet_accounts', a)), ...done.made.map((a) => save('wallet_accounts', { ...a, deleted: true })), ...done.own.map((c) => save('wallet_categories', { ...c, deleted: true }))]);
      setDone({ ...done, undone: true });
    }
    setStep(null);
  }

  const pick = (words, primary) => <label className={`btn ${primary ? 'primary wide' : ''}`}><Icon name="fileIn" size={18} /> {t(words)}<input type="file" accept=".csv,.tsv,.txt,text/csv,text/plain" hidden onChange={choose} /></label>;
  const day = (d) => showDay(d, { day: 'numeric', month: 'short', year: 'numeric' }, t.lang);
  return (
    <Sheet title={t('wi_title')} onClose={busy ? () => {} : onClose}>
      {done && !busy ? <div className="ma-form">
        <p className="wallet-found"><Icon name="check" size={22} /> <strong>{done.undone ? t('wi_undone') : t(done.sent.length === 1 ? 'wi_done1' : 'wi_done', { n: done.sent.length.toLocaleString('en-US') })}</strong></p>
        {!done.undone && done.sent.length < done.total && <p className="muted">{t('wi_part', { n: done.sent.length, m: done.total })}</p>}
        <button type="button" className="btn primary wide" onClick={onClose}>{t('wi_ok')}</button>
        {!done.undone && done.sent.length > 0 && <button type="button" className="link" onClick={undo}>{t('wi_undo')}</button>}
      </div> : busy ? <p className="muted center" role="status">{t('wi_saving', { n: step, m: done ? done.sent.length : plan.entries.length })}</p>
        : plan && found ? <Found {...{ t, found, plan, cats, accounts, live, fallback, setInto, dayFirst, setDayFirst, full, add, pick, day }} />
          : <div className="ma-form">
            {problem ? <p role="alert">{t(problem)}</p> : <p>{t('wi_how')}</p>}
            <p className="muted small">{t('wi_private')}</p>
            {pick(problem ? 'wi_other' : 'wi_choose', true)}
          </div>}
    </Sheet>
  );
}

function Found({ t, found, plan, cats, accounts, live, fallback, setInto, dayFirst, setDayFirst, full, add, pick, day }) {
  const n = plan.entries.length, dates = plan.entries.map((e) => e.happened_on).sort();
  const sums = Object.fromEntries(plan.newAccounts.map((a) => [a.id, plan.entries.reduce((s, e) => s + (e.account_id === a.id ? (e.kind === 'income' ? e.amount : -e.amount) : 0) + (e.to_account_id === a.id ? e.amount : 0), 0)]));
  const byId = Object.fromEntries([...accounts, ...plan.newAccounts].map((a) => [a.id, a]));
  const newest = [...plan.entries].sort((a, b) => (a.happened_on < b.happened_on ? 1 : -1)).slice(0, 3);
  return (
    <div className="ma-form">
      <div><strong className="wallet-found">{n ? t(n === 1 ? 'wi_found1' : 'wi_found', { n: n.toLocaleString('en-US') }) : t('wi_nothing')}</strong>
        {n > 0 && <p className="muted">{day(dates[0])}{dates[0] !== dates.at(-1) && ` – ${day(dates.at(-1))}`}</p>}
        {n > 0 && plan.already > 0 && <p className="muted small">{t('wi_already', { n: plan.already })}</p>}
        {found.skipped > 0 && <p className="muted small">{t('wi_skipped', { n: found.skipped })}</p>}</div>
      {found.unsure && <><p className="small">{t('wi_date')}</p><Chips label={t('wi_date')} value={dayFirst} onPick={setDayFirst} options={[[true, day(found.unsure[0])], [false, day(found.unsure[1])]]} /></>}
      {!found.hasAccounts && live.length > 1 && <><p className="small">{t('wi_which')}</p><Chips label={t('wi_which')} value={fallback.id} onPick={setInto} options={live.map((a) => [a.id, a.name, KIND_ICON[a.kind]])} /></>}
      {n > 0 && <div className="wallet-box">{[...plan.newAccounts, ...accounts.filter((a) => plan.entries.some((e) => e.account_id === a.id || e.to_account_id === a.id))].map((a) => (
        <div key={a.id} className="wallet-foundrow"><span style={{ color: accountColor(a) }}><Icon name={KIND_ICON[a.kind]} size={20} /></span><span className="grow">{a.name}{a.id in sums && <span className="wallet-new">{t('wi_new')}</span>}{!(a.id in sums) && <span className="muted small">{t('wi_stays')}</span>}</span>
          {a.id in sums && <strong>{sums[a.id] < 0 ? '−' : ''}{symbol(a.currency)}{seen(Math.abs(sums[a.id]))}</strong>}</div>))}</div>}
      {n > 0 && plan.newAccounts.length > 0 && <p className="muted small">{t('wi_adds')}</p>}
      {n > 0 && <><p className="small">{t('wi_examples')}</p><div className="wallet-box">{newest.map((e) => (
        <div key={e.id} className="wallet-foundrow">{e.kind === 'transfer' ? <Icon name="swap" size={20} /> : <SmallSign emoji={categoryEmoji(e.category, cats)} color={categoryColor(e.category)} />}
          <span className="grow">{e.kind === 'transfer' ? t('ma_toAccount', { name: byId[e.to_account_id].name }) : e.note || e.category}<span className="muted small">{day(e.happened_on)} · {byId[e.account_id].name}</span></span>
          <strong>{e.kind === 'income' ? '+' : e.kind === 'expense' ? '−' : ''}{symbol(byId[e.account_id].currency)}{seen(e.amount)}</strong></div>))}</div></>}
      {full && <p role="alert">{t('wi_full')}</p>}
      {n > 0 && <button type="button" className="btn primary wide" disabled={full} onClick={add}>{t(n === 1 ? 'wi_add1' : 'wi_add', { n: n.toLocaleString('en-US') })}</button>}
      {pick('wi_other', n === 0)}
    </div>
  );
}
