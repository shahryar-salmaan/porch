import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, toast, toastAction } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { addMonths, dayLabel, daysInMonth, isoDay, monthName, showDay, weekday } from '../../lib/apps/dates.js';
import { ACCOUNT_KINDS, monthBefore, CURRENCIES, WALLET_COLORS, accountColor, budgetLeft, cardsDue, categoryColor, dayTotals, dueNext, feeEntry, haveAndOwe, usedFirst, withBalance, balance, billAfter, billEntry, calc, categoriesOf, categoryEmoji, debtLeft, entryMatches, money, monthSums, noteIdeas, paceOf, parseMoney, round2, shortMoney, spentByMonth, symbol, usuals, withOlderAccounts, withoutDebts } from '../../lib/apps/wallet.js';
import { startsHere } from '../../lib/apps/start.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Chips, MonthBar, Sheet, Waiting } from './Shared.jsx';
import { lookKind } from '../../lib/apps/walletImport.js';
import { hideAmounts, seen, useHidden } from '../../lib/apps/walletEyes.js';
import { WALLET_PICKS } from '../../lib/apps/walletIcons.js';
import { SmallSign, WalletSign } from './WalletSign.jsx';
import { WalletImport } from './WalletImport.jsx';
import { Amount, ComingUp, PlanSheet, PlansPage, ReportsPage } from './WalletPlans.jsx';

export const KIND_ICON = { cash: 'cash', mobile: 'phone', bank: 'bank', card: 'card', savings: 'savings', other: 'wallet' };
const newAccount = (name = '', kind = 'cash') => ({ id: newId(), name, kind, currency: 'BDT', opening: 0, color: '', archived: false });

/** Your money: accounts, what came in and went out, and where it went this month. */
export default function Wallet() {
  const t = useT();
  const { me } = useApp();
  const acc = useRows('wallet_accounts', me.id), ent = useRows('wallet_entries', me.id), cat = useRows('wallet_categories', me.id), plan = useRows('wallet_plans', me.id);
  const ready = acc.ready && ent.ready && cat.ready && plan.ready;
  const hiddenAmounts = useHidden();
  const [day, setDay] = useState(() => isoDay());
  const [setting, setSetting] = useState(null);
  const [page, setPage] = useState('money');
  const [editPlan, setEditPlan] = useState(null);
  const [paying, setPaying] = useState(null);
  const [month, setMonth] = useState(() => isoDay().slice(0, 7));
  const [openId, setOpenId] = useState(null);
  const [look, setLook] = useState(''); // the calendar and the reports about one account
  const [many, setMany] = useState(150);
  const [category, setCategory] = useState(null);
  const [query, setQuery] = useState('');
  const [entry, setEntry] = useState(null);
  const [account, setAccount] = useState(null);
  const [cats, setCats] = useState(false);
  const [bringing, setBringing] = useState(false);
  const [allCats, setAllCats] = useState(false);
  const [showHidden, setShowHidden] = useState(false);
  const closePlan = useCallback(() => setEditPlan(null), []), closeEntry = useCallback(() => { setEntry(null); setPaying(null); }, []), closeAccount = useCallback(() => setAccount(null), []), closeCats = useCallback(() => setCats(false), []), closeSetting = useCallback(() => setSetting(null), []), closeBringing = useCallback(() => setBringing(false), []);

  const accounts = (viewAs ? withOlderAccounts(acc.rows, ent.rows, t('ma_olderAccount')) : [...acc.rows]).sort((a, b) => ((a.created_at || '') < (b.created_at || '') ? -1 : 1));
  const live = accounts.filter((a) => !a.archived), hidden = accounts.length - live.length;
  const byId = Object.fromEntries(accounts.map((a) => [a.id, a]));
  const currencies = [...new Set(live.map((a) => a.currency))];
  const nowIn = Object.fromEntries(accounts.map((a) => [a.id, balance(a, ent.rows)]));
  const opened = openId ? byId[openId] : null; // one account's page
  const calendar = !opened && page === 'calendar';
  const only = opened ? openId : (calendar || page === 'reports') && byId[look] ? look : null;
  // Money of different currencies is never added together: the month shows one at a time.
  const main = only ? byId[only]?.currency : currencies.length === 1 || !currencies.includes('BDT') ? currencies[0] || 'BDT' : 'BDT';
  const inMain = ent.rows.filter((e) => (byId[e.account_id]?.currency || 'BDT') === main || (e.to_account_id && e.to_account_id === only));
  // lent, borrowed and paid back isn't spending or earning
  const flows = withoutDebts(inMain, plan.rows);
  const { rows } = monthSums(inMain, month, only), { rows: flowed, spent, byCategory, earned } = monthSums(flows, month, only);
  const others = only ? 0 : monthSums(ent.rows, month).rows.length - rows.length;
  const budgets = Object.fromEntries(categoriesOf('expense', cat.rows, true).map((c) => [c.name.toLowerCase(), c.budget]));
  const names = Object.fromEntries(accounts.map((a) => [a.id, a.name]));
  const finding = Boolean(query.trim());
  const picked = byCategory.some(([n]) => n === category) ? category : null;
  const thisMonth = isoDay().slice(0, 7), nowSums = monthSums(flows, thisMonth, only);
  // the entries run on by day; a month only matters in the calendar and the reports
  const every = finding ? ent.rows.filter((e) => entryMatches(e, query, names))
    : opened ? ent.rows.filter((e) => e.account_id === openId || e.to_account_id === openId)
      : page === 'money' ? ent.rows : calendar ? rows.filter((e) => e.happened_on === day) : picked ? flowed.filter((e) => e.kind === 'expense' && (e.category || 'Other') === picked) : [];
  const listed = every.length <= many ? every : [...every].sort((a, b) => (a.happened_on < b.happened_on ? 1 : a.happened_on > b.happened_on ? -1 : 0)).slice(0, many);
  const ahead = addMonths(month, 5);
  const bars = spentByMonth(flows.filter((e) => !only || e.account_id === only), ahead < thisMonth ? ahead : thisMonth > month ? thisMonth : month);
  const most = Math.max(1, ...bars.map(([, v]) => v));
  const pace = month === thisMonth ? paceOf(flows.filter((e) => !only || e.account_id === only), isoDay()) : null;
  const diff = pace && round2(pace[0] - pace[1]);
  const days = [...new Set(listed.map((e) => e.happened_on))].sort().reverse();
  const sign = symbol(main);
  const addCard = (showHidden ? accounts : live).length % 3 !== 0; // only while the row has room for it

  const blank = () => setEntry({ id: newId(), account_id: only || live[0].id, kind: 'expense', amount: null, to_account_id: null, category: '', note: '', happened_on: (calendar && day) || isoDay() });
  const goMonth = (m) => { setMonth(m); setDay(m === thisMonth ? isoDay() : null); setCategory(null); };
  const open = (id) => { setOpenId(id); setCategory(null); setQuery(''); setMany(150); window.scrollTo(0, 0); };
  const goPage = (p) => { setPage(p); setCategory(null); setQuery(''); setMany(150); };
  /** Money between two accounts, or paying a card: into the card, as much as is owed. */
  function move(a) {
    const owed = -nowIn[a.id], card = isCredit(a, nowIn[a.id]);
    const others = live.filter((x) => x.id !== a.id && (!card || x.kind !== 'card')).sort((x, y) => (y.currency === a.currency) - (x.currency === a.currency) || (card ? (nowIn[y.id] >= owed) - (nowIn[x.id] >= owed) : 0));
    const other = others[0] || live.find((x) => x.id !== a.id);
    if (!other) toast(t('ma_payFrom'));
    else setEntry({ id: newId(), account_id: card ? other.id : a.id, kind: 'transfer', amount: card && owed > 0 && other.currency === a.currency ? owed : null, to_account_id: card ? a.id : other.id, category: '', note: '', happened_on: isoDay() });
  }
  const newPlan = (kind) => setEditPlan({ id: newId(), kind, name: '', emoji: '', amount: null, currency: main, flow: 'expense', account_id: null, category: '', repeats: kind === 'bill' ? 'month' : 'none', day: null, next_on: null, auto: false, remind: true, saved: 0, note: '', done: false, position: 0 });
  function pay(p) {
    const same = live.filter((a) => a.currency === p.currency);
    const last = ent.rows.filter((e) => same.some((a) => a.id === e.account_id)).reduce((m, e) => (!m || (e.created_at || '9') > (m.created_at || '9') ? e : m), null);
    const a = same.find((x) => x.id === p.account_id) || same.find((x) => x.id === last?.account_id) || same[0];
    if (!a) { toast(t('wp_needAccount', { c: p.currency })); return; }
    const today = isoDay(), lent = p.kind === 'lent';
    setPaying(p);
    setEntry(p.kind === 'bill' ? billEntry(p, p.next_on || today, a.id, today)
      : { id: newId(), account_id: a.id, kind: lent ? 'income' : 'expense', amount: debtLeft(p, ent.rows), to_account_id: null, category: lent ? 'Lent' : 'Borrowed', note: p.name, happened_on: today, plan_id: p.id });
  }
  /** After the entry of a bill or debt was saved. */
  function paid(e) {
    if (!paying) return;
    if (paying.kind === 'bill') save('wallet_plans', billAfter(paying));
    else if (debtLeft(paying, [...ent.rows.filter((x) => x.id !== e.id), e]) === 0) { save('wallet_plans', { ...paying, done: true }); toast(t('wp_settled', { name: paying.name })); }
  }
  // bills that write themselves down, on their day
  useEffect(() => {
    if (!ready || viewAs) return;
    const today = isoDay();
    for (const start of plan.rows) {
      if (start.kind !== 'bill' || !start.auto || start.done || !acc.rows.some((a) => a.id === start.account_id && a.currency === start.currency)) continue;
      let p = start;
      for (let n = 0; n < 60 && !p.done && p.next_on && p.next_on <= today; n++) {
        const e = billEntry(p, p.next_on, p.account_id);
        if (!ent.rows.some((x) => x.id === e.id)) save('wallet_entries', e);
        p = billAfter(p);
      }
      if (p !== start) save('wallet_plans', p);
    }
  }, [ready, plan.rows, acc.rows]); // eslint-disable-line react-hooks/exhaustive-deps
  const earlier = monthBefore(ent.rows, month, only);
  const budget = plan.rows.find((p) => p.kind === 'budget' && !p.done && p.currency === main);
  useEffect(() => { if (ready && startsHere('wallet') && live.length) blank(); });

  if (!ready) return <><AppHead title={t('ma_wallet')} /><Waiting of={[acc, ent, cat, plan]} /></>;
  return (
    <>
      <AppHead title={opened?.name || t('ma_wallet')} onBack={opened ? () => open(null) : undefined}>
        {accounts.length > 0 && !opened && <button type="button" className="icon-btn" aria-label={t('ma_categories')} title={t('ma_categories')} onClick={() => setCats(true)}><Icon name="shapes" size={22} /></button>}
        {live.length > 0 && !viewAs && <button type="button" className="btn primary" onClick={blank}><Icon name="plus" size={18} /> {t('ma_add')}</button>}
      </AppHead>
      {accounts.length === 0 ? (viewAs ? <p className="muted center">{t('ma_theirWalletEmpty')}</p> : (
        <FirstAccounts onOther={() => setAccount(newAccount())} onImport={() => setBringing(true)} />
      )) : (
        <>
          {!opened && <div className="wallet-tabs" role="group" aria-label={t('ma_wallet')}>{[['money', 'wallet'], ['calendar', 'calendar'], ['plans', 'flag'], ['reports', 'poll']].map(([k, icon]) => <button key={k} type="button" className={page === k ? 'on' : ''} aria-pressed={page === k} onClick={() => goPage(k)}><Icon name={icon} size={20} /> {t(`wp_p_${k}`)}</button>)}</div>}
          {!opened && page === 'plans' && <PlansPage plans={plan.rows} entries={ent.rows} accounts={accounts} cats={cat.rows} main={main} spent={nowSums.spent} onNew={newPlan} onOpen={setEditPlan} onPay={pay} />}
          {(calendar || (!opened && page === 'reports')) && <div className="wallet-when"><MonthBar month={month} onMonth={goMonth} max={thisMonth} />
            {accounts.length > 1 && <select aria-label={t('ma_account')} value={byId[look] ? look : ''} onChange={(e) => { setLook(e.target.value); setCategory(null); }}><option value="">{t('ma_allAccounts')}</option>{live.map((a) => <option key={a.id} value={a.id}>{a.name}</option>)}</select>}</div>}
          {!opened && page === 'reports' && !picked && <>
          {bars.filter(([, v]) => v > 0).length > 1 && (
            <section className="wallet-months">
              <h3>{t('ma_spentMonths')}</h3>
              <div>{bars.map(([m, v]) => (
                <button key={m} type="button" className={m === month ? 'on' : ''} aria-pressed={m === month} title={`${monthName(m, t.lang)}: ${sign}${seen(v)}`} onClick={() => goMonth(m)}>
                  <span>{v > 0 ? (hiddenAmounts ? '••' : shortMoney(v)) : ''}</span><i style={{ height: `${v > 0 ? Math.max(3, (v * 72) / most) : 2}px` }} className={v > 0 ? '' : 'none'} /><span className="m">{showDay(`${m}-01`, { month: 'short' }, t.lang)}</span>
                </button>
              ))}</div>
            </section>
          )}
          {pace && <p className="wallet-pace"><Icon name={diff > 0 ? 'up' : 'down'} size={18} /> {diff === 0 ? t('ma_paceSame') : t(diff > 0 ? 'ma_paceMore' : 'ma_paceLess', { a: sign + seen(Math.abs(diff)) })}</p>}
          <ReportsPage month={month} flows={flows.filter((e) => !only || e.account_id === only)} entries={ent.rows} accounts={accounts.filter((a) => (only ? a.id === only : a.currency === main))} byId={byId} cats={cat.rows} sign={sign} onImport={() => setBringing(true)} where={<>
          {byCategory.length > 0 && (
            <section className="wallet-where">
              {(allCats ? byCategory : byCategory.slice(0, 6)).map(([name, amount]) => {
                const budget = budgets[name.toLowerCase()];
                const over = budget != null && amount > budget;
                return (
                  <button key={name} type="button" className="wallet-cat" onClick={() => { setCategory(name); window.scrollTo(0, 0); }}>
                    <div className="row between"><span className="row"><WalletSign emoji={categoryEmoji(name, cat.rows)} color={categoryColor(name)} size={28} /> {name}</span>
                      <span className={`small ${over ? 'late' : 'muted'}`}>{budget == null ? `${sign}${seen(amount)} · ${Math.round((amount * 100) / spent)}%`
                        : t(over ? 'ma_overBudget' : 'ma_leftBudget', { a: sign + seen(amount), b: sign + seen(budget), c: sign + seen(round2(Math.abs(budget - amount))) })}</span></div>
                    <div className={`wallet-bar ${budget != null && !over ? 'ok' : ''}`}><i style={{ width: `${Math.min(100, (amount * 100) / (budget ?? spent))}%`, ...(budget == null && { background: categoryColor(name) }) }} /></div>
                  </button>
                );
              })}
              {byCategory.length > 6 && <button type="button" className="link small" onClick={() => setAllCats(!allCats)}>{t(allCats ? 'ma_showLess' : 'ma_showAll', { n: byCategory.length })}</button>}
            </section>
          )}
          </>} />
          </>}
          {calendar && <><InAndOut earned={earned} spent={spent} sign={sign} /><MoneyCalendar month={month} days={dayTotals(flowed, month)} chosen={day} onPick={setDay} /></>}
          {opened && <AccountHead a={opened} now={nowIn[opened.id]} earned={nowSums.earned} spent={nowSums.spent} canMove={live.length > 1 && !opened.archived} onMove={() => move(opened)} onSet={() => setSetting(opened)} onShow={opened.archived ? () => save('wallet_accounts', { ...opened, archived: false }) : null} onEdit={() => setAccount(opened)} />}
          {!opened && page === 'money' && <>
          <section className="wallet-have">
            <span className="row muted">{t('ma_youHave')} <EyeButton hidden={hiddenAmounts} />{!viewAs && !addCard && <button type="button" className="link small wallet-plus" onClick={() => setAccount(newAccount())}>+ {t('ma_addAccount')}</button>}</span>
            {[main, ...currencies.filter((c) => c !== main)].map((c, i) => { const [have, owe] = haveAndOwe(live, nowIn, c); return <div key={c}><div className={`wallet-total ${i ? 'more' : ''}`}>{signed(symbol(c), have)}</div>{owe > 0 && <span className="muted">{t('ma_oweCards', { a: symbol(c) + seen(owe) })}</span>}</div>; })}
          </section>
          <div className="wallet-accounts">
            {(showHidden ? accounts : live).map((a) => {
              const owes = a.kind === 'card' && nowIn[a.id] < 0, words = owes ? symbol(a.currency) + seen(-nowIn[a.id]) : signed(symbol(a.currency), nowIn[a.id]);
              return (
                <button key={a.id} type="button" className={`wallet-account ${a.archived ? 'old' : ''}`} onClick={() => open(a.id)}>
                  <span className="row"><AccountSign a={a} size={30} />{owes && <span className="muted small">{t('ma_youOwe')}</span>}</span>
                  <span className="name muted small">{a.name}</span>
                  <strong className={words.length > 10 ? 'long' : ''}>{words}</strong>
                </button>
              );
            })}
            {!viewAs && addCard && <button type="button" className="wallet-account add" onClick={() => setAccount(newAccount())}><Icon name="plus" size={20} /> {t('ma_addAccount')}</button>}
          </div>
          {hidden > 0 && <button type="button" className="link small" onClick={() => setShowHidden(!showHidden)}>{t(showHidden ? 'ma_hideHidden' : 'ma_showHidden', { n: hidden })}</button>}
          {(nowSums.spent > 0 || nowSums.earned > 0 || budget) && <MonthCard spent={nowSums.spent} earned={nowSums.earned} budget={budget ? Number(budget.amount) : null} sign={sign} onOpen={() => (budget ? setEditPlan(budget) : goPage('reports'))} />}
          <div className="wallet-soon"><ComingUp plans={[...plan.rows, ...cardsDue(live, nowIn, ent.rows, isoDay())]} entries={ent.rows} cats={cat.rows} onPay={(p) => (p.card ? move(byId[p.card]) : pay(p))} onOpen={(p) => (p.card ? open(p.card) : setEditPlan(p))} /></div>
          <input className="input wallet-search" type="search" placeholder={t('ma_searchMoney')} aria-label={t('ma_searchMoney')} value={query} onChange={(e) => setQuery(e.target.value)} />
          </>}
          {(opened || page === 'money' || calendar || picked) && <>
          {listed.length === 0 && <p className="muted">{t(finding ? 'ma_nothingFound' : calendar ? (day ? 'ma_moneyDayEmpty' : 'ma_tapDay') : 'ma_nothingYet')}</p>}
          {calendar && rows.length === 0 && earlier && <button type="button" className="btn" onClick={() => goMonth(earlier)}>{t('ma_seeMonth', { m: monthName(earlier, t.lang) })}</button>}
          {picked && <button type="button" className="chip on" onClick={() => setCategory(null)}>{t('ma_onlyCategory', { name: picked })} <Icon name="close" size={13} /></button>}
          {days.map((d) => {
            const list = listed.filter((e) => e.happened_on === d).sort((a, b) => ((a.created_at || '9') < (b.created_at || '9') ? 1 : -1));
            const net = round2(list.reduce((n, e) => n + (e.kind === 'income' ? 1 : e.kind === 'expense' ? -1 : opened && !finding ? (e.account_id === openId ? -1 : Number(e.to_amount ?? e.amount) / Number(e.amount)) : 0) * Number(e.amount), 0));
            return (
              <section key={d}>
                <h4 className="ma-label row between"><span>{dayLabel(d, t)}</span>{net !== 0 && <span>{net > 0 ? '+' : '−'}{sign}{seen(Math.abs(net))}</span>}</h4>
                {list.map((e) => <EntryRow key={e.id} e={e} byId={byId} cats={cat.rows} inside={finding ? null : openId} onOpen={() => setEntry(e)} />)}
              </section>
            );
          })}
          {listed.length < every.length && <button type="button" className="btn wide" onClick={() => setMany(many + 150)}>{t('ma_older')}</button>}
          {calendar && others > 0 && <p className="muted small">{t('ma_otherCurrency', { n: others })}</p>}
          </>}
        </>
      )}
      {entry && <EntrySheet start={entry} isNew={!ent.rows.some((e) => e.id === entry.id)} accounts={live.length ? live : accounts} byId={byId} cats={cat.rows} entries={ent.rows} onClose={closeEntry} onSaved={paid} />}
      {editPlan && <PlanSheet start={editPlan} isNew={!plan.rows.some((p) => p.id === editPlan.id)} accounts={live} cats={cat.rows} entries={ent.rows} onClose={closePlan} />}
      {account && <AccountSheet key={account.id} start={account} isNew={!acc.rows.some((a) => a.id === account.id)} entries={ent.rows} onClose={closeAccount} />}
      {setting && <SetBalance a={setting} now={nowIn[setting.id]} onClose={closeSetting} />}
      {bringing && <WalletImport me={me} accounts={accounts} entries={ent.rows} cats={cat.rows} ready={acc.ready && ent.ready && cat.ready} main={main} onClose={closeBringing} />}
      {cats && <CategoriesSheet cats={cat.rows} onClose={closeCats} />}
    </>
  );
}

/** The first time: how much is in each place, all on one screen. Each one filled in becomes an account of its own. */
function FirstAccounts({ onOther, onImport }) {
  const t = useT();
  const [amounts, setAmounts] = useState({});
  const filled = [['Cash', 'cash'], ['bKash', 'mobile'], ['Nagad', 'mobile'], ['Bank', 'bank']].map(([n, k]) => ({ ...newAccount(n, k), color: PLACES.find(([p]) => p === n)[2], text: (amounts[n] || '').trim() }));
  const used = filled.filter((a) => a.text), ok = used.length > 0 && used.every((a) => parseMoney(a.text) !== null);
  const done = (e) => { e.preventDefault(); if (ok) used.forEach(({ text, ...a }) => save('wallet_accounts', { ...a, opening: round2(parseMoney(text)) })); };
  return (
    <form className="ma-form wallet-first" onSubmit={done}>
      <h3 className="center">{t('ma_walletStart')}</h3>
      <p className="muted center">{t('ma_walletHelp')}</p>
      {filled.map((a) => <label key={a.name}><span className="row"><span style={{ color: accountColor(a) }}><Icon name={KIND_ICON[a.kind]} size={18} /></span> {a.name}</span><input inputMode="decimal" placeholder="৳0" value={amounts[a.name] || ''} onChange={(e) => setAmounts({ ...amounts, [a.name]: typed(e.target.value).slice(0, 12) })} /></label>)}
      <button className="btn primary wide" disabled={!ok}>{t('ma_startWallet')}</button>
      <button type="button" className="link" onClick={onOther}>{t('ma_otherPlace')}</button>
      <button type="button" className="link" onClick={onImport}>{t('wi_title')}</button>
    </form>
  );
}

const signed = (sign, v) => (v < 0 ? '−' : '') + sign + seen(Math.abs(v));
const isCredit = (a, now) => a.kind === 'card' && (a.credit_limit != null || now < 0);

function EyeButton({ hidden }) {
  const t = useT(), words = t(hidden ? 'ma_showAmounts' : 'ma_hideAmounts');
  return <button type="button" className="wallet-eye" aria-label={words} title={words} onClick={() => hideAmounts(!hidden)}><Icon name={hidden ? 'eyeOff' : 'eye'} size={20} /></button>;
}

/** What you wrote is the title ("Rickshaw"), the category its picture. `inside`: on one account's page, whose side is told. */
function EntryRow({ e, byId, cats, inside, onOpen }) {
  const t = useT();
  const move = e.kind === 'transfer', into = move && inside && e.to_account_id === inside, category = e.category || 'Other', note = e.note?.trim();
  const at = e.created_at ? new Date(e.created_at) : null, name = (id) => byId[id]?.name || t('ma_account');
  const title = into ? t('ma_fromName', { name: name(e.account_id) }) : move ? t('ma_toAccount', { name: name(e.to_account_id) }) : note || category;
  const sub = [!move && note ? category : move && note, !inside && byId[e.account_id]?.name, at && isoDay(at) === e.happened_on && at.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' })].filter(Boolean).join(' · ');
  return (
    <button type="button" className="ma-row wallet-row" onClick={onOpen}>
      {move ? <span className="wallet-emoji"><Icon name="swap" size={20} /></span> : <WalletSign emoji={categoryEmoji(category, cats)} color={categoryColor(category)} />}
      <span className="ma-open"><strong>{title}</strong>{sub && <span className="muted small">{sub}</span>}</span>
      <strong className={e.kind === 'income' ? 'wallet-in' : ''}>{e.kind === 'income' || into ? '+' : e.kind === 'expense' || inside ? '−' : ''}{symbol(byId[into ? e.to_account_id : e.account_id]?.currency || 'BDT')}{seen(into ? e.to_amount ?? e.amount : e.amount)}</strong>
    </button>
  );
}

/** An account's round sign: its kind in white on its colour. */
function AccountSign({ a, size }) {
  const kind = lookKind(a);
  return <span className="wallet-sign" style={{ width: size, height: size, background: accountColor({ ...a, kind }) }}><Icon name={KIND_ICON[kind]} size={Math.round(size * 0.54)} /></span>;
}

/** What came in and what went out, beside each other. */
function InAndOut({ earned, spent, sign, month }) {
  const t = useT();
  return <div className="wallet-inout"><span className="wallet-box"><span className="muted small">{t(month ? 'ma_cameInMonth' : 'ma_cameIn')}</span><strong className={earned > 0 ? 'wallet-in' : ''}>{sign}{seen(earned)}</strong></span><span className="wallet-box"><span className="muted small">{t(month ? 'ma_wentOutMonth' : 'ma_wentOut')}</span><strong>{sign}{seen(spent)}</strong></span></div>;
}

/** This month in one card: what was spent, and what is left of the budget. */
function MonthCard({ spent, earned, budget, sign, onOpen }) {
  const t = useT(), today = isoDay(), [left, aDay] = budget ? budgetLeft(budget, spent, today) : [];
  return (
    <button type="button" className="wallet-box wallet-month" onClick={onOpen}>
      <span className="row between"><span><strong>{showDay(today, { month: 'long' }, t.lang)}</strong><span className="muted small">{t('ma_spentA', { a: sign + seen(spent) })}</span></span>
        {budget ? <span><strong className={left < 0 ? 'late' : ''}>{left < 0 ? t('ma_overA', { a: sign + seen(-left) }) : t('wp_perDay', { a: sign + seen(Math.floor(aDay)) })}</strong><span className="muted small">{t(left < 0 ? 'ma_yourBudget' : 'ma_leftOfBudget', { a: sign + seen(budget) })}</span></span>
          : earned > 0 && <span><strong className="wallet-in">+{sign}{seen(earned)}</strong><span className="muted small">{t('ma_cameInWord')}</span></span>}</span>
      {budget && <span className="wallet-limit"><i className={left < 0 ? 'over' : ''} style={{ width: `${Math.min(100, (spent * 100) / budget)}%` }} /></span>}
    </button>
  );
}

/** The top of one account's page: what is in it, this month, and what you can do. */
function AccountHead({ a, now, earned, spent, canMove, onMove, onSet, onShow, onEdit }) {
  const t = useT();
  const sign = symbol(a.currency), credit = isCredit(a, now), limit = Number(a.credit_limit) || 0, owed = Math.max(0, -now);
  const button = (icon, words, onClick) => <button type="button" className="btn" onClick={onClick}><Icon name={icon} size={18} /> {words}</button>;
  return (
    <>
      <section className="wallet-have">
        <span className="row muted"><AccountSign a={a} size={30} /> {t(credit ? 'ma_cardOwe' : 'ma_inItNow')} <EyeButton hidden={useHidden()} /></span>
        <div className="wallet-total">{credit ? sign + seen(owed) : signed(sign, now)}</div>
        {credit && limit > 0 && <><div className="wallet-limit"><i style={{ width: `${Math.min(100, (owed * 100) / limit)}%` }} /></div><p className="muted">{t('ma_leftOf', { a: sign + seen(Math.max(0, round2(limit + now))), b: sign + seen(limit) })}</p></>}
        {credit && a.due_day && <p className="muted">{t('ma_payBy', { d: showDay(dueNext(a.due_day, isoDay()), { day: 'numeric', month: 'long' }, t.lang) })}</p>}
      </section>
      <InAndOut earned={earned} spent={spent} sign={sign} month />
      {!viewAs && <div className="wallet-do">{canMove && button('swap', t(credit ? 'ma_payCard' : 'ma_moveMoney'), onMove)}{onShow && button('eye', t('ma_showAgain'), onShow)}{button('check', t(credit ? 'ma_setOwed' : 'ma_setBalance'), onSet)}{button('edit', t('edit'), onEdit)}</div>}
    </>
  );
}

/** Tell the Wallet what is really there. */
function SetBalance({ a, now, onClose }) {
  const t = useT();
  const credit = isCredit(a, now);
  const [text, setText] = useState(String(credit ? Math.max(0, -now) : now));
  const v = calc(text);
  const done = (e) => { e.preventDefault(); if (v == null || Math.abs(v) >= 1e12) return; save('wallet_accounts', withBalance(a, now, credit ? -v : v)); onClose(); };
  return <Sheet title={t(credit ? 'ma_oweNow' : 'ma_reallyIn')} onClose={onClose}><form className="ma-form" onSubmit={done}><Amount value={text} sign={symbol(a.currency)} onChange={setText} focus /><p className="muted small">{t('ma_startsHere')}</p><button className="btn primary wide" disabled={v == null}>{t('save')}</button></form></Sheet>;
}

/** Each day with what came in and went out; a day stands out more the more was spent on it. Tap one to see what it was. */
function MoneyCalendar({ month, days, chosen, onPick }) {
  const t = useT(), hidden = useHidden(), short = (v) => (hidden ? '••' : shortMoney(v));
  const lead = weekday(`${month}-01`), today = isoDay();
  const most = hidden ? 0 : Math.max(0, ...Object.values(days).map(([, v]) => v)); // hidden amounts aren't given away by the colours
  return (
    <div className="wallet-calendar">
      {Array.from({ length: 7 }, (_, i) => <span key={i} className="muted small">{showDay(`2026-11-0${i + 1}`, { weekday: 'narrow' }, t.lang)}</span>)}
      {Array.from({ length: daysInMonth(month) }, (_, i) => {
        const id = `${month}-${String(i + 1).padStart(2, '0')}`, [got, spent] = days[i + 1] || [0, 0];
        return <button key={id} type="button" style={{ ...(!i && { gridColumnStart: lead + 1 }), ...(most > 0 && spent > 0 && { background: `color-mix(in srgb, var(--ink) ${Math.round(5 + (15 * spent) / most)}%, transparent)` }) }} className={`${chosen === id ? 'on' : ''} ${id === today ? 'today' : ''}`} aria-pressed={chosen === id} onClick={() => onPick(id)}><span>{t.num ? t.num(i + 1) : i + 1}</span>{got > 0 && <small className="wallet-in">+{short(got)}</small>}{spent > 0 && <small>−{short(spent)}</small>}</button>;
      })}
    </div>
  );
}

const typed = (v, minus = false) => v.replace(minus ? /[^\d.-]/g : /[^\d.]/g, '').slice(0, 14);

function EntrySheet({ start, isNew, accounts, byId, cats, entries, onClose, onSaved }) {
  const t = useT();
  const [arrives, setArrives] = useState(start.to_amount ? String(Number(start.to_amount)) : '');
  const [e, setE] = useState(start);
  const [amount, setAmount] = useState(start.amount ? String(Number(start.amount)) : '');
  const [adding, setAdding] = useState(false);
  const [fee, setFee] = useState('');
  const [hasFee, setHasFee] = useState(false);
  const [allCats, setAllCats] = useState(false);
  const set = (x) => setE((s) => ({ ...s, ...x }));
  const value = calc(amount);
  const list = [...accounts, ...[e.account_id, e.to_account_id].filter((id) => id && !accounts.some((a) => a.id === id)).map((id) => byId[id]).filter(Boolean)];
  const cur = byId[e.account_id]?.currency || 'BDT';
  const targets = list.filter((a) => a.id !== e.account_id).sort((a, b) => (b.currency === cur) - (a.currency === cur));
  // one amount can't stand for two currencies: then both are written down
  const to = e.kind === 'transfer' ? byId[e.to_account_id]?.currency : null, other = to && to !== cur ? to : null, arrived = calc(arrives);
  const ok = value && round2(value) > 0 && value < 1e12 && e.happened_on && (e.kind !== 'transfer' || (targets.some((a) => a.id === e.to_account_id) && (!other || (arrived > 0 && arrived < 1e12))));
  const every = categoriesOf(e.kind, cats), choices = usedFirst(every.map((c) => c.name), entries, e.kind, isoDay()).map((n) => every.find((c) => c.name === n));
  const shownCats = allCats || choices.length <= 10 ? choices : choices.slice(0, 9);
  const usual = isNew ? usuals(entries, e.kind, isoDay(), accounts.map((a) => a.id)) : [];
  const ideas = e.kind !== 'transfer' && e.category ? noteIdeas(entries, e.kind, e.category, e.note, isoDay()) : [];
  const ready = () => { const move = e.kind === 'transfer'; return { ...e, amount: round2(value), category: move ? '' : e.category || 'Other', to_account_id: move ? e.to_account_id : null, to_amount: other ? arrived : null, note: e.note.trim() }; };
  function done(ev) {
    ev.preventDefault();
    if (!ok) return;
    const row = ready();
    save('wallet_entries', row);
    const cost = isNew && feeEntry(row, calc(fee), newId(), byId[row.to_account_id]?.name || '');
    if (cost) save('wallet_entries', cost);
    if (isNew) onSaved(row);
    onClose();
  }
  function again() { // the same thing once more, today
    const next = { ...ready(), id: newId(), plan_id: null, happened_on: isoDay() };
    delete next.created_at;
    delete next.updated_at;
    save('wallet_entries', next);
    toastAction(t('ma_addedAgain'), t('undo'), () => save('wallet_entries', { ...next, deleted: true }));
    onClose();
  }
  function remove() { save('wallet_entries', { ...start, deleted: true }); toastAction(t('ma_entryDeleted'), t('undo'), () => save('wallet_entries', { ...start, deleted: false })); onClose(); }
  return (
    <Sheet title={t(isNew ? 'ma_newEntry' : 'ma_entry')} onClose={onClose}>
      <form onSubmit={done} className="ma-form wallet-form">
        {!start.plan_id && <Chips label={t('ma_entry')} value={e.kind} onPick={(kind) => set({ kind, category: '', to_account_id: kind === 'transfer' ? targets[0]?.id || null : null })} options={['expense', 'income', 'transfer'].map((k) => [k, t(`ma_${k}`)])} />}
        {usual.length > 0 && <div className="chip-row ma-chips">{usual.map((u) => <button key={u.id} type="button" className="chip" onClick={() => { set({ category: u.category, note: u.note, account_id: u.account_id }); setAmount(String(Number(u.amount))); }}><SmallSign emoji={categoryEmoji(u.category, cats)} /> {u.note || u.category} · {money(u.amount)}</button>)}</div>}
        <Amount value={amount} sign={symbol(cur)} onChange={setAmount} focus={isNew} />
        <span className="ma-field">{t(e.kind === 'transfer' ? 'ma_fromAccount' : 'ma_account')}</span>
        <Chips label={t('ma_account')} value={e.account_id} onPick={(id) => set({ account_id: id, to_account_id: e.kind === 'transfer' ? (list.find((a) => a.id !== id && a.currency === byId[id].currency) || list.find((a) => a.id !== id))?.id || null : null })} options={list.map((a) => [a.id, a.name, KIND_ICON[a.kind]])} />
        {e.kind === 'transfer' ? (
          <>
            <span className="ma-field">{t('ma_toWord')}</span>
            {targets.length ? <Chips label={t('ma_toWord')} value={e.to_account_id} onPick={(id) => set({ to_account_id: id })} options={targets.map((a) => [a.id, a.name, KIND_ICON[a.kind]])} /> : <p className="muted small">{t('ma_needTwo')}</p>}
            {other && <><span className="ma-field">{t('wp_arrives')}</span><Amount value={arrives} sign={symbol(other)} onChange={setArrives} label={t('wp_arrives')} /></>}
            {isNew && !hasFee && targets.length > 0 && <button type="button" className="link" onClick={() => setHasFee(true)}>+ {t('ma_addFee')}</button>}
            {hasFee && <label>{t('ma_fee')}<input autoFocus inputMode="decimal" placeholder="0" value={fee} onChange={(x) => setFee(typed(x.target.value))} /></label>}
          </>
        ) : (
          <>
            <span className="ma-field">{t('ma_category')}</span>
            <div className="chip-row wrap-chips">
              {shownCats.map((c) => <button key={c.name} type="button" className={`chip ${e.category.toLowerCase() === c.name.toLowerCase() ? 'on' : ''}`} onClick={() => set({ category: c.name })}><SmallSign emoji={c.emoji} /> {c.name}</button>)}
              {e.category && !shownCats.some((c) => c.name.toLowerCase() === e.category.toLowerCase()) && <button type="button" className="chip on"><SmallSign emoji={categoryEmoji(e.category, cats)} /> {e.category}</button>}
              {shownCats.length < choices.length ? <button type="button" className="chip" onClick={() => setAllCats(true)}><Icon name="more" size={15} /> {t('reach_2')}</button> : <button type="button" className="chip" onClick={() => setAdding(true)}><Icon name="plus" size={15} /> {t('ma_newWord')}</button>}
            </div>
          </>
        )}
        <div className="ma-two"><label>{t('ma_date')}<input type="date" value={e.happened_on} onChange={(x) => set({ happened_on: x.target.value })} /></label><label>{t(e.kind === 'transfer' ? 'ma_note' : 'ma_whatFor')}<input maxLength={300} value={e.note} onChange={(x) => set({ note: x.target.value })} /></label></div>
        {ideas.length > 0 && <div className="chip-row ma-chips">{ideas.map((n) => <button key={n} type="button" className="chip" onClick={() => set({ note: n })}>{n}</button>)}</div>}
        {!viewAs && <div className="row between">{isNew ? <span /> : <span className="row"><button type="button" className="btn danger" onClick={remove}>{t('delete')}</button><button type="button" className="btn" disabled={!ok} onClick={again}>{t('ma_addAgain')}</button></span>}<button className="btn primary" disabled={!ok}>{t('save')}</button></div>}
      </form>
      {adding && <CategoryForm kind={e.kind} cats={cats} onClose={() => setAdding(false)} onSaved={(category) => set({ category })} />}
    </Sheet>
  );
}

// Where money can be. Choosing one sets its name, kind and colour, so nothing ends up with a wrong sign. The same in the Android app (WalletAccountPage.kt).
const PLACES = [['Cash', 'cash', ''], ['bKash', 'mobile', ''], ['Nagad', 'mobile', WALLET_COLORS[4]], ['Rocket', 'mobile', WALLET_COLORS[3]], ['Bank', 'bank', ''], ['Card', 'card', ''], ['Savings', 'savings', WALLET_COLORS[5]], ['Other', 'other', '']];
const UNNAMED = ['Bank', 'Card', 'Other'];

/** A new account: first what it is, then its name and amount. */
function AccountSheet({ start, isNew, entries, onClose }) {
  const t = useT();
  const [from, setFrom] = useState(isNew ? null : start);
  if (from) return <AccountForm start={from} isNew={isNew} entries={entries} onClose={onClose} />;
  return <Sheet title={t('ma_newAccount')} onClose={onClose}><div className="wallet-places">{PLACES.map(([name, kind, color]) => <button key={name} type="button" onClick={() => setFrom({ ...start, name: UNNAMED.includes(name) ? '' : name, kind, color })}><AccountSign a={{ name, kind, color }} size={38} /> {name}</button>)}</div></Sheet>;
}

function AccountForm({ start, isNew, entries, onClose }) {
  const t = useT();
  const [a, setA] = useState(start);
  const [now] = useState(() => (isNew ? 0 : balance(start, entries)));
  const owes = isCredit(start, now); // a credit card: what you owe is written as it is, and kept as a minus
  const [credit, setCredit] = useState(owes || isNew);
  const [opening, setOpening] = useState(isNew ? '' : String((owes ? -1 : 1) * now || 0));
  const [limit, setLimit] = useState(Number(start.credit_limit) ? String(Number(start.credit_limit)) : '');
  const [due, setDue] = useState(start.due_day ? String(start.due_day) : '');
  const card = a.kind === 'card' && credit, max = limit.trim() ? parseMoney(limit) : 0, dueDay = due.trim() ? Number(due) : null;
  const set = (x) => setA((s) => ({ ...s, ...x }));
  const value = opening.trim() ? parseMoney(opening) : 0;
  const ok = a.name.trim() && value !== null && Math.abs(value) < 1e12 && (!card || (max !== null && max >= 0 && max < 1e12 && (dueDay === null || (Number.isInteger(dueDay) && dueDay >= 1 && dueDay <= 31))));
  const inside = entries.filter((e) => e.account_id === a.id || e.to_account_id === a.id);
  function done(e) { e.preventDefault(); if (!ok) return; save('wallet_accounts', { ...withBalance(a, now, card && value ? -value : value), name: a.name.trim(), credit_limit: card ? max : null, due_day: card ? dueDay : null }); onClose(); }
  async function remove() {
    if (!(await ask(t('ma_deleteAccount', { n: inside.length }), { confirm: t('delete') }))) return;
    // its entries first; if one can't be removed, the account stays
    const gone = await Promise.all(inside.map((e) => save('wallet_entries', { ...e, deleted: true })));
    if (gone.every(Boolean)) save('wallet_accounts', { ...start, deleted: true });
    onClose();
  }
  return (
    <Sheet title={t(isNew ? 'ma_newAccount' : 'ma_editAccount')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <div className="wallet-kind"><AccountSign a={{ ...a, name: '' }} size={56} /><select aria-label={t('ma_whatKind')} value={a.kind} onChange={(e) => set({ kind: e.target.value })}>{ACCOUNT_KINDS.map((k) => <option key={k} value={k}>{t(`ma_k_${k}`)}</option>)}</select></div>
        <label>{t('ma_name')}<input maxLength={40} autoFocus={isNew && !start.name} placeholder={t('ma_accountLike')} value={a.name} onChange={(e) => set({ name: e.target.value })} /></label>
        {a.kind === 'card' && <Chips label={t('ma_k_card')} value={credit} onPick={setCredit} options={[[true, t('ma_credit')], [false, t('ma_debit')]]} />}
        <div className="ma-two">
          <label>{t('ma_currency')}<select value={a.currency} onChange={(e) => set({ currency: e.target.value })}>{[...new Set([a.currency, ...CURRENCIES])].map((c) => <option key={c}>{c}</option>)}</select></label>
          <label>{t(card ? 'ma_oweNow' : 'ma_howMuch')}<input inputMode="text" autoFocus={isNew && Boolean(start.name)} placeholder="0" value={opening} onChange={(e) => setOpening(typed(e.target.value, true))} /></label>
          {card && <><label>{t('ma_limit')}<input inputMode="decimal" value={limit} onChange={(e) => setLimit(typed(e.target.value))} /></label><label>{t('ma_dueDay')}<input inputMode="numeric" placeholder="15" value={due} onChange={(e) => setDue(e.target.value.replace(/\D/g, '').slice(0, 2))} /></label></>}
        </div>
        <div className="wallet-colors" role="group" aria-label={t('ma_accountColor')}>{WALLET_COLORS.map((c, i) => <button key={c} type="button" style={{ background: c }} aria-label={`${t('ma_accountColor')} ${i + 1}`} aria-pressed={accountColor(a) === c} onClick={() => set({ color: c })}>{accountColor(a) === c && <Icon name="check" size={20} />}</button>)}</div>
        <div className="row between">
          {isNew ? <span /> : <span className="row"><button type="button" className="btn danger" onClick={remove}>{t('delete')}</button><button type="button" className="btn" onClick={() => { save('wallet_accounts', { ...start, archived: !start.archived }); onClose(); }}>{t(start.archived ? 'ma_showAgain' : 'ma_hide')}</button></span>}
          <button className="btn primary" disabled={!ok}>{t('save')}</button>
        </div>
      </form>
    </Sheet>
  );
}

function CategoriesSheet({ cats, onClose }) {
  const t = useT();
  const [kind, setKind] = useState('expense');
  const [editing, setEditing] = useState(null); // a category, or 'new'
  return (
    <Sheet title={t('ma_categories')} onClose={onClose}>
      <p className="muted small">{t('ma_categoriesHelp')}</p>
      <Chips label={t('ma_categories')} value={kind} onPick={setKind} options={[['expense', t('ma_moneyOut')], ['income', t('ma_moneyIn')]]} />
      <div>
        {categoriesOf(kind, cats, true).map((c) => (
          <button key={c.name} type="button" className="ma-row" disabled={Boolean(viewAs)} onClick={() => setEditing(c)}>
            <WalletSign emoji={c.emoji} color={categoryColor(c.name)} faded={c.hidden} />
            <span className="ma-open"><span className={c.hidden ? 'muted' : ''}>{c.name}</span><span className="muted small">{[c.budget != null && t('ma_budgetMonth', { b: `৳${money(c.budget)}` }), c.hidden && t('ma_hidden'), !c.builtIn && t('ma_yours')].filter(Boolean).join(' · ')}</span></span>
            <Icon name="edit" size={17} />
          </button>
        ))}
      </div>
      {!viewAs && <button type="button" className="btn primary wide" onClick={() => setEditing('new')}><Icon name="plus" size={18} /> {t('ma_newCategory')}</button>}
      {editing && <CategoryForm cat={editing === 'new' ? null : editing} kind={kind} cats={cats} onClose={() => setEditing(null)} />}
    </Sheet>
  );
}

function CategoryForm({ cat = null, kind, cats, onClose, onSaved = () => {} }) {
  const t = useT();
  const [name, setName] = useState(cat?.name || '');
  const [emoji, setEmoji] = useState(cat?.emoji || '🏷️');
  const [budget, setBudget] = useState(cat?.budget ? String(cat.budget) : '');
  const value = parseMoney(budget);
  const taken = categoriesOf(kind, cats, true).some((c) => c.name !== cat?.name && c.name.toLowerCase() === name.trim().toLowerCase());
  const ok = name.trim() && !taken && (!budget || (value && value > 0 && value < 1e12));
  function put(x = {}) {
    const row = cat?.row || { id: newId(), kind, position: Math.max(0, ...cats.map((c) => c.position)) + 1 };
    save('wallet_categories', { hidden: false, ...row, name: name.trim(), emoji, budget: kind === 'expense' && budget ? round2(value) : null, ...x });
    onSaved(name.trim());
    onClose();
  }
  return (
    <Sheet title={cat?.name || t('ma_newCategory')} onClose={onClose}>
      <div className="ma-form">
        {!cat?.builtIn && <input maxLength={40} autoFocus={!cat} placeholder={t('ma_name')} aria-label={t('ma_name')} value={name} onChange={(e) => setName(e.target.value)} />}
        {taken && <p className="error small">{t('ma_haveOne')}</p>}
        <div className="wallet-picks">{(WALLET_PICKS.includes(emoji) ? WALLET_PICKS : [emoji, ...WALLET_PICKS]).map((e) => <button key={e} type="button" className={e === emoji ? 'on' : ''} aria-label={e} aria-pressed={e === emoji} onClick={() => setEmoji(e)}><SmallSign emoji={e} size={21} /></button>)}</div>
        {kind === 'expense' && <label>{t('ma_budget')}<input inputMode="decimal" value={budget} onChange={(e) => setBudget(typed(e.target.value))} /></label>}
        <div className="row between">
          {!cat || cat.name === 'Other' ? <span /> : cat.builtIn ? <button type="button" className="btn" onClick={() => put({ hidden: !cat.hidden })}>{t(cat.hidden ? 'ma_showAgain' : 'ma_hide')}</button>
            : <button type="button" className="btn danger" onClick={() => { save('wallet_categories', { ...cat.row, deleted: true }); onClose(); }}>{t('delete')}</button>}
          <button type="button" className="btn primary" disabled={!ok} onClick={() => put()}>{t('save')}</button>
        </div>
      </div>
    </Sheet>
  );
}
