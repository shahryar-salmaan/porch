import { useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { toastAction } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save } from '../../lib/apps/store.js';
import { dayLabel, daysInMonth, isoDay, monthName, showDay } from '../../lib/apps/dates.js';
import { billsUntil, budgetLeft, calc, categoriesOf, categoryEmoji, debtLeft, goalEachMonth, goalSaved, isDebt, money, categoryColor, monthSums, reportOf, round2, sharesOf, symbol, walletCsv, worthByMonth } from '../../lib/apps/wallet.js';
import { seen } from '../../lib/apps/walletEyes.js';
import { Icon } from '../Icons.jsx';
import { SmallSign, WalletSign } from './WalletSign.jsx';
import { Chips, Sheet } from './Shared.jsx';

// The Wallet's second and third page, like WalletPlans.kt in the Android app: bills, debts, goals, the month's budget; and reports.

const REPEATS = ['month', 'week', 'quarter', 'year', 'none'];
const daysFrom = (a, b) => Math.round((Date.parse(b) - Date.parse(a)) / 86400000);
export function dueText(d, today, t) {
  const n = daysFrom(today, d);
  if (n === 0) return t('wp_today'); if (n === 1) return t('wp_tomorrow'); if (n === -1) return t('wp_late1');
  return n < 0 ? t('wp_late', { n: -n }) : n < 14 ? t('wp_inDays', { n }) : showDay(d, { day: 'numeric', month: 'short', ...(d.slice(0, 4) === today.slice(0, 4) ? {} : { year: 'numeric' }) }, t.lang);
}
const up = (s) => s.charAt(0).toUpperCase() + s.slice(1);

const Bar = ({ share, tone = '' }) => <div className={`wallet-bar ${tone}`}><i style={{ width: `${Math.max(0, Math.min(100, share * 100))}%` }} /></div>;

export function BudgetLine({ budget, spent, sign, onOpen }) {
  const t = useT();
  const [left, aDay] = budgetLeft(budget, spent, isoDay());
  return (
    <button type="button" className="wallet-box wallet-budget" onClick={onOpen}>
      <span className="row between"><strong>{left >= 0 ? t('wp_left', { a: sign + seen(left) }) : t('wp_over', { a: sign + seen(-left) })}</strong><span className="muted small">{t('wp_of', { a: sign + seen(budget) })}</span></span>
      <Bar share={spent / budget} tone={left < 0 ? '' : 'ok'} />
      {left > 0 && <span className="muted small">{t('wp_aDay', { a: sign + seen(Math.floor(aDay)) })}</span>}
    </button>
  );
}

function PlanRow({ emoji, color, title, sub, amount, late, button, onButton, onOpen }) {
  return (
    <div className="wallet-plan">
      <button type="button" className="ma-row wallet-row" onClick={onOpen}>
        <WalletSign emoji={emoji} color={color} />
        <span className="ma-open"><strong>{title}</strong><span className={`small ${late ? 'late' : 'muted'}`}>{sub}</span></span>
        <strong>{amount}</strong>
      </button>
      {button && !viewAs && <button type="button" className="btn" onClick={onButton}>{button}</button>}
    </div>
  );
}

function BillRow({ p, cats, today, onPay, onOpen }) {
  const t = useT();
  const near = p.next_on && daysFrom(today, p.next_on) <= 7, income = p.flow === 'income';
  return <PlanRow emoji={p.emoji || categoryEmoji(p.category, cats)} color={p.card ? '#6A3FC0' : categoryColor(p.category || 'Bills')} title={p.name} late={p.next_on < today} onOpen={() => onOpen(p)} onButton={() => onPay(p)}
    sub={[p.next_on && up(dueText(p.next_on, today, t)), p.repeats !== 'none' && t(`wp_r_${p.repeats}`), p.auto && t('wp_auto')].filter(Boolean).join(' · ')}
    amount={(income ? '+' : '') + symbol(p.currency) + seen(p.amount)} button={near && t(income ? 'wp_gotIt' : p.card ? 'ma_payShort' : 'wp_paid')} />;
}

function DebtRow({ p, entries, today, onPay, onOpen }) {
  const t = useT();
  const left = debtLeft(p, entries), lent = p.kind === 'lent';
  return <PlanRow emoji={p.emoji || (lent ? '🤝' : '🫴')} color={lent ? '#1FA35B' : '#E5484D'} title={p.name} amount={symbol(p.currency) + seen(left)} late={p.next_on && p.next_on < today} onOpen={() => onOpen(p)} onButton={() => onPay(p)} button={t(lent ? 'wp_gotBack' : 'wp_payBack')}
    sub={[t(lent ? 'wp_owesYou' : 'wp_youOwe'), left < Number(p.amount) && t('wp_of', { a: symbol(p.currency) + seen(p.amount) }), p.next_on && dueText(p.next_on, today, t)].filter(Boolean).join(' · ')} />;
}

const byDay = (a, b) => ((a.next_on || '9') < (b.next_on || '9') ? -1 : 1);

/** Bills of the next days, on the Wallet's first page, only when there are any. */
export function ComingUp({ plans, entries, cats, onPay, onOpen }) {
  const t = useT(), today = isoDay();
  const soon = plans.filter((p) => (p.kind === 'bill' || isDebt(p)) && !p.done && p.next_on && daysFrom(today, p.next_on) <= 7).sort(byDay);
  return soon.length > 0 && <section><h3>{t('wp_coming')}</h3><div className="wallet-box">{soon.slice(0, 4).map((p) => (isDebt(p) ? <DebtRow key={p.id} {...{ p, entries, today, onPay, onOpen }} /> : <BillRow key={p.id} {...{ p, cats, today, onPay, onOpen }} />))}</div></section>;
}

function Part({ title, side, add, onAdd, hint, children }) {
  return (
    <section className="wallet-part">
      <div className="row between"><span><h3>{title}</h3>{side && <span className="muted small">{side}</span>}</span>{onAdd && !viewAs && <button type="button" className="btn" onClick={onAdd}><Icon name="plus" size={17} /> {add}</button>}</div>
      {hint ? <p className="muted">{hint}</p> : children}
    </section>
  );
}

export function PlansPage({ plans, entries, accounts, cats, main, spent, onNew, onOpen, onPay }) {
  const t = useT(), today = isoDay(), sign = symbol(main);
  const [old, setOld] = useState(false);
  const [aside, setAside] = useState(null);
  const open = plans.filter((p) => !p.done), kind = (k) => open.filter((p) => p.kind === k);
  const budgets = kind('budget'), bills = kind('bill').sort(byDay), debts = open.filter(isDebt).sort(byDay), goals = kind('goal').sort(byDay), done = plans.filter((p) => p.done);
  const end = `${today.slice(0, 7)}-${daysInMonth(today.slice(0, 7))}`;
  const rest = round2(billsUntil(bills, end).filter(([p]) => p.currency === main && p.flow === 'expense').reduce((n, [p]) => n + Number(p.amount), 0));
  const owed = (k) => round2(debts.filter((p) => p.kind === k && p.currency === main).reduce((n, p) => n + debtLeft(p, entries), 0));
  const toGet = owed('lent'), toGive = owed('borrowed');
  return (
    <>
      <Part title={t('wp_budget')} add={t('wp_set')} onAdd={budgets.length ? null : () => onNew('budget')} hint={!budgets.length && t('wp_budgetHint')}>
        {budgets.map((b) => (b.currency === main ? <BudgetLine key={b.id} budget={Number(b.amount)} spent={spent} sign={sign} onOpen={() => onOpen(b)} />
          : <button key={b.id} type="button" className="link" onClick={() => onOpen(b)}>{symbol(b.currency)}{seen(b.amount)} {b.currency}</button>))}
      </Part>
      <Part title={t('wp_bills')} side={rest > 0 && t('wp_toPay', { a: sign + seen(rest) })} add={t('ma_add')} onAdd={() => onNew('bill')} hint={!bills.length && t('wp_billsHint')}>
        <div className="wallet-box">{bills.map((p) => <BillRow key={p.id} {...{ p, cats, today, onPay, onOpen }} />)}</div>
      </Part>
      <Part title={t('wp_debts')} side={[toGet > 0 && t('wp_toGet', { a: sign + seen(toGet) }), toGive > 0 && t('wp_toGive', { a: sign + seen(toGive) })].filter(Boolean).join(' · ')} add={t('ma_add')} onAdd={() => onNew('lent')} hint={!debts.length && t('wp_debtsHint')}>
        <div className="wallet-box">{debts.map((p) => <DebtRow key={p.id} {...{ p, entries, today, onPay, onOpen }} />)}</div>
      </Part>
      <Part title={t('wp_goals')} add={t('ma_add')} onAdd={() => onNew('goal')} hint={!goals.length && t('wp_goalsHint')}>
        <div className="wallet-box">{goals.map((p) => {
          const saved = goalSaved(p, accounts, entries), each = goalEachMonth(p, saved, today), full = saved >= Number(p.amount), s = symbol(p.currency);
          return (
            <div key={p.id} className="wallet-goal">
              <PlanRow emoji={p.emoji || '🎯'} color="#2F8FD8" title={p.name} amount={`${Math.min(100, Math.floor((saved * 100) / p.amount))}%`} sub={t('wp_saved', { a: s + seen(saved), b: s + seen(p.amount) })} onOpen={() => onOpen(p)}
                button={full ? t('wp_done') : !p.account_id && t('wp_putAside')} onButton={() => (full ? save('wallet_plans', { ...p, done: true }) : setAside(p))} />
              <Bar share={saved / p.amount} tone="ok" />
              {each != null && <p className="muted small">{t('wp_each', { a: s + seen(Math.ceil(each)), m: monthName(p.next_on.slice(0, 7), t.lang) })}</p>}
            </div>
          );
        })}</div>
      </Part>
      {done.length > 0 && <button type="button" className="link small" onClick={() => setOld(!old)}>{t(old ? 'wp_hideDone' : 'wp_showDone', { n: done.length })}</button>}
      {old && <div className="wallet-box">{done.slice(0, 50).map((p) => <PlanRow key={p.id} emoji={p.emoji || '✅'} color="#7A8594" title={p.name} sub={t(`wp_k_${p.kind}`)} amount={symbol(p.currency) + seen(p.amount)} onOpen={() => onOpen(p)} />)}</div>}
      {aside && <AsideSheet plan={aside} onClose={() => setAside(null)} />}
    </>
  );
}

function AsideSheet({ plan: p, onClose }) {
  const t = useT();
  const [text, setText] = useState('');
  const v = calc(text);
  const done = (e) => { e.preventDefault(); if (!v || Math.abs(v) >= 1e12) return; save('wallet_plans', { ...p, saved: round2(Math.max(0, Number(p.saved) + v)) }); onClose(); };
  return <Sheet title={t('wp_putAsideFor', { name: p.name })} onClose={onClose}><form className="ma-form" onSubmit={done}><Amount value={text} sign={symbol(p.currency)} onChange={setText} focus /><p className="muted small">{t('wp_asideHelp')}</p><button className="btn primary wide" disabled={!v}>{t('save')}</button></form></Sheet>;
}

/** An amount, or a small sum like 120+45: what it makes shows underneath. */
export function Amount({ value, sign, onChange, focus = false, label }) {
  const t = useT();
  const v = calc(value), sum = /[+\-*/×÷(]/.test(value.replace(/^-/, ''));
  return (
    <div>
      <div className="wallet-amount"><span>{sign}</span><input inputMode="text" autoFocus={focus} placeholder="0" aria-label={label || t('ma_amount')} value={value} onChange={(x) => onChange(x.target.value.replace(/[^\d.,+\-*/×÷()]/g, '').slice(0, 40))} /></div>
      {sum && <p className="muted small">{v == null ? t('wp_finishSum') : `= ${sign}${money(v)}`}</p>}
    </div>
  );
}

/** Add or change a bill, a debt, a goal or the month's budget. */
export function PlanSheet({ start, isNew, accounts, cats, entries, onClose }) {
  const t = useT();
  const [p, setP] = useState(start);
  const [amount, setAmount] = useState(start.amount ? String(Number(start.amount)) : '');
  const [from, setFrom] = useState('');
  const set = (x) => setP((s) => ({ ...s, ...x }));
  const value = calc(amount), same = accounts.filter((a) => a.currency === p.currency), debt = isDebt(p), bill = p.kind === 'bill', goal = p.kind === 'goal', budget = p.kind === 'budget', income = p.flow === 'income';
  const currencies = [...new Set([start.currency, ...accounts.map((a) => a.currency)])];
  const ok = value > 0 && value < 1e12 && (budget || p.name.trim()) && (!bill || p.next_on) && (!bill || !p.auto || same.some((a) => a.id === p.account_id));
  const history = isNew ? [] : entries.filter((e) => e.plan_id === p.id).sort((a, b) => (a.happened_on < b.happened_on ? 1 : -1)).slice(0, 12);
  async function done(ev) {
    ev.preventDefault();
    if (!ok) return;
    const row = { ...p, name: p.name.trim(), note: p.note.trim(), amount: value, day: p.next_on !== start.next_on || !p.day ? (p.next_on ? Number(p.next_on.slice(8)) : null) : p.day };
    save('wallet_plans', row);
    if (from) save('wallet_entries', { id: newId(), account_id: from, kind: p.kind === 'lent' ? 'expense' : 'income', amount: value, to_account_id: null, category: p.kind === 'lent' ? 'Lent' : 'Borrowed', note: row.name, happened_on: isoDay(), plan_id: p.id });
    onClose();
  }
  function remove() { save('wallet_plans', { ...start, deleted: true }); toastAction(t('wp_deleted'), t('undo'), () => save('wallet_plans', { ...start, deleted: false })); onClose(); }
  const pick = (label, value2, onPick, options) => <><span className="ma-field">{label}</span><Chips label={label} value={value2} onPick={onPick} options={options} /></>;
  return (
    <Sheet title={t(bill ? 'wp_bills' : goal ? 'wp_goals' : budget ? 'wp_budget' : 'wp_debts')} onClose={onClose}>
      <form className="ma-form" onSubmit={done}>
        {bill && <Chips label={t('wp_bills')} value={p.flow} onPick={(flow) => set({ flow, category: '' })} options={[['expense', t('wp_iPay')], ['income', t('wp_iGet')]]} />}
        {debt && isNew && <Chips label={t('wp_debts')} value={p.kind} onPick={(kind) => set({ kind })} options={[['lent', t('wp_iLent')], ['borrowed', t('wp_iBorrowed')]]} />}
        {!budget && <label>{t(bill ? 'wp_what' : goal ? 'wp_whatFor' : 'wp_who')}<input maxLength={60} autoFocus={isNew} placeholder={t(bill ? (income ? 'wp_likeSalary' : 'wp_likeRent') : goal ? 'wp_likePhone' : 'wp_theirName')} value={p.name} onChange={(e) => set({ name: e.target.value })} /></label>}
        <Amount value={amount} sign={symbol(p.currency)} onChange={setAmount} focus={isNew && budget} />
        {currencies.length > 1 && isNew && <Chips label={t('ma_currency')} value={p.currency} onPick={(currency) => { set({ currency, account_id: null, auto: false }); setFrom(''); }} options={currencies.map((c) => [c, c])} />}
        {bill && pick(t('wp_howOften'), p.repeats, (repeats) => set({ repeats }), REPEATS.map((r) => [r, t(`wp_r_${r}`)]))}
        {!budget && <label>{t(bill ? 'wp_nextTime' : goal ? 'wp_haveBy' : 'wp_backBy')}<input type="date" value={p.next_on || ''} onChange={(e) => set({ next_on: e.target.value || null })} /></label>}
        {bill && <><span className="ma-field">{t('ma_category')}</span><div className="chip-row wrap-chips">{categoriesOf(p.flow, cats).map((c) => <button key={c.name} type="button" className={`chip ${p.category.toLowerCase() === c.name.toLowerCase() ? 'on' : ''}`} onClick={() => set({ category: c.name })}><SmallSign emoji={c.emoji} /> {c.name}</button>)}</div></>}
        {same.length > 0 && (bill || goal) && pick(t(goal ? 'wp_keptIn' : income ? 'wp_goesTo' : 'wp_paidFrom'), p.account_id || '', (id) => set({ account_id: id || null, auto: p.auto && Boolean(id) }), [['', t(goal ? 'wp_byHand' : 'wp_askMe')], ...same.map((a) => [a.id, a.name])])}
        {goal && p.account_id && <p className="muted small">{t('wp_wholeAccount')}</p>}
        {debt && isNew && same.length > 0 && pick(t(p.kind === 'lent' ? 'wp_cameFrom' : 'wp_wentInto'), from, setFrom, [['', t('wp_dontCount')], ...same.map((a) => [a.id, a.name])])}
        {bill && p.account_id && <label className="check"><input type="checkbox" checked={p.auto} onChange={(e) => set({ auto: e.target.checked })} /> <span>{t('wp_autoSet')}<br /><span className="muted small">{t('wp_autoHelp')}</span></span></label>}
        {(debt || goal) && <label>{t('ma_note')}<input maxLength={300} value={p.note} onChange={(e) => set({ note: e.target.value })} /></label>}
        {history.length > 0 && <div><span className="ma-field">{t('wp_soFar')}</span>{history.map((e) => <div key={e.id} className="row between small"><span>{dayLabel(e.happened_on, t)}</span><span>{e.kind === 'income' ? '+' : '−'}{symbol(p.currency)}{seen(e.amount)}</span></div>)}</div>}
        {!viewAs && <div className="row between">
          {isNew ? <span /> : <span className="row"><button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>{!budget && <button type="button" className="btn" onClick={() => { save('wallet_plans', { ...start, done: !start.done }); onClose(); }}>{t(start.done ? 'wp_reopen' : 'wp_finished')}</button>}</span>}
          <button className="btn primary" disabled={!ok}>{t('save')}</button>
        </div>}
      </form>
    </Sheet>
  );
}

/** How the month went, what changed, and how everything together grew. `flows` has no debts in it; `accounts` are of one currency. */
export function ReportsPage({ month, flows, entries, accounts, byId, cats, sign, onImport, where }) {
  const t = useT();
  const r = reportOf(flows, month, isoDay()), worth = worthByMonth(accounts, entries, month), kept = round2(r.earned - r.spent);
  const signed = (v) => (v < 0 ? '−' : '') + sign + seen(Math.abs(v));
  function table() {
    const url = URL.createObjectURL(new Blob([walletCsv(entries, byId)], { type: 'text/csv' }));
    Object.assign(document.createElement('a'), { href: url, download: `porch-wallet-${isoDay()}.csv` }).click();
    setTimeout(() => URL.revokeObjectURL(url), 10000);
  }
  const tile = (name, value, sub) => <div className="wallet-box wallet-tile"><span className="muted small">{name}</span><strong>{value}</strong>{sub && <span className="muted small">{sub}</span>}</div>;
  return (
    <>
      <div className="wallet-tiles">
        {tile(t('ma_income'), sign + seen(r.earned))}
        {tile(t('ma_expense'), sign + seen(r.spent), t('wp_perDay', { a: sign + seen(Math.round(r.aDay)) }))}
        {tile(t(kept < 0 ? 'wp_moreOut' : 'wp_kept'), signed(kept), r.earned > 0 && kept >= 0 && t('wp_keptShare', { n: Math.round((kept * 100) / r.earned) }))}
        {tile(t('wp_biggest'), r.biggest ? sign + seen(r.biggest.amount) : t('wp_nothingYet'), r.biggest && (r.biggest.note || r.biggest.category))}
      </div>
      {r.spent > 0 && <Part title={t('wp_where')}><div className="wallet-box"><SpentRing parts={sharesOf(monthSums(flows, month).byCategory)} all={r.spent} sign={sign} /></div>{where}</Part>}
      {r.changes.length > 0 && <Part title={t('wp_against')} side={month === isoDay().slice(0, 7) && t('wp_notOver')}>
        <div className="wallet-box">{r.changes.map(([c, a, b]) => <div key={c} className="wallet-change"><span className="row"><WalletSign emoji={categoryEmoji(c, cats)} color={categoryColor(c)} size={30} /> {c}</span><span className="row"><Icon name={a > b ? 'up' : 'down'} size={17} /> {t(a > b ? 'wp_more' : 'wp_less', { a: sign + seen(round2(Math.abs(a - b))) })}</span></div>)}</div>
      </Part>}
      <Part title={t('wp_together')} side={t('wp_monthEnds')}>{accounts.some((a) => a.kind === 'card' && a.credit_limit != null) && <p className="muted small" style={{ margin: '0 0 8px' }}>{t('wp_lessCards')}</p>}<WorthLine worth={worth} signed={signed} />
        {worth.length > 1 && <div className="ma-two" style={{ marginTop: 10 }}>{[['wp_began', worth.at(-2)[1]], [month === isoDay().slice(0, 7) ? 'wp_now' : 'wp_ended', worth.at(-1)[1]]].map(([k, v]) => <span key={k}><span className="muted small">{t(k)}</span><br /><strong>{signed(v)}</strong></span>)}</div>}</Part>
      {!viewAs && <button type="button" className="btn" style={{ marginTop: 12 }} onClick={table}><Icon name="download" size={18} /> {t('wp_table')}</button>}
      {!viewAs && <button type="button" className="btn" style={{ marginTop: 8 }} onClick={onImport}><Icon name="fileIn" size={18} /> {t('wi_title')}</button>}
    </>
  );
}

/** Where the money went, as a ring: the biggest five, and the rest together. */
function SpentRing({ parts, all, sign }) {
  const t = useT();
  const color = (n) => (n ? categoryColor(n) : 'var(--muted)'), gap = parts.length > 1 ? 0.7 : 0;
  const starts = parts.map((_, i) => parts.slice(0, i).reduce((k, [, v]) => k + (v * 100) / all, 0));
  return (
    <div className="wallet-ring">
      <div>
        <svg viewBox="0 0 132 132" aria-hidden="true">{parts.map(([n, v], i) => <circle key={n} cx="66" cy="66" r="56" fill="none" strokeWidth="20" pathLength="100" stroke={color(n)} strokeDasharray={`${Math.max(0.2, (v * 100) / all - gap)} 100`} strokeDashoffset={-(starts[i] + gap / 2)} />)}</svg>
        <span className="muted small">{t('ma_expense')}</span><strong>{sign}{seen(Math.round(all))}</strong>
      </div>
      <ul>{parts.map(([n, v]) => <li key={n}><i style={{ background: color(n) }} /><span>{n || t('wp_rest')}</span><strong>{Math.round((v * 100) / all)}%</strong></li>)}</ul>
    </div>
  );
}

/** One line over twelve months; point at a month, or use the arrow keys, to read it. */
function WorthLine({ worth, signed }) {
  const t = useT();
  const [picked, setAt] = useState(null);
  const at = picked ?? worth.length - 1;
  const vs = worth.map(([, v]) => v), low = Math.min(0, ...vs), high = Math.max(low + 1, ...vs);
  const x = (i) => ((i + 0.5) * 100) / worth.length, y = (v) => 6 + ((high - v) / (high - low)) * 118;
  return (
    <div className="wallet-box wallet-worth">
      <strong>{signed(worth[at][1])}</strong><span className="muted small">{monthName(worth[at][0], t.lang)}</span>
      <div>
        <svg viewBox="0 0 100 130" preserveAspectRatio="none" aria-hidden="true">
          <line x1="0" x2="100" y1={y(0)} y2={y(0)} /><line x1={x(at)} x2={x(at)} y1="0" y2="130" />
          <polyline points={worth.map(([, v], i) => `${x(i)},${y(v)}`).join(' ')} />
        </svg>
        <i style={{ left: `${x(at)}%`, top: `${y(worth[at][1])}px` }} />
        {worth.map(([m, v], i) => <button key={m} type="button" aria-label={`${monthName(m, t.lang)}: ${signed(v)}`} style={{ left: `${(i * 100) / worth.length}%`, width: `${100 / worth.length}%` }} onMouseEnter={() => setAt(i)} onFocus={() => setAt(i)} onClick={() => setAt(i)} />)}
      </div>
      <span className="row between muted small"><span>{showDay(`${worth[0][0]}-01`, { month: 'short', year: '2-digit' }, t.lang)}</span><span>{showDay(`${worth.at(-1)[0]}-01`, { month: 'short', year: '2-digit' }, t.lang)}</span></span>
    </div>
  );
}
