import { useCallback, useState } from 'react';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask } from '../../lib/feedback.jsx';
import { viewAs } from '../../lib/viewAs.js';
import { newId, save, useRows } from '../../lib/apps/store.js';
import { dayLabel, isoDay } from '../../lib/apps/dates.js';
import { ACCOUNT_KINDS, CURRENCIES, balance, categoriesOf, categoryEmoji, money, monthSums, parseMoney, round2, symbol, withOlderAccounts } from '../../lib/apps/wallet.js';
import { Icon } from '../Icons.jsx';
import { AppHead, Chips, Empty, MonthBar, Sheet, Waiting } from './Shared.jsx';

const KIND_ICON = { cash: 'cash', mobile: 'phone', bank: 'bank', card: 'card', savings: 'savings', other: 'wallet' };
const PICKS = ['🏷️', '☕', '🍔', '🚌', '⛽', '🏍️', '✈️', '🏥', '💄', '👕', '🎮', '📱', '🐄', '🌾', '🕌', '🧾', '🐟', '🍼', '🎓', '💰'];
const newAccount = (name = '', kind = 'cash') => ({ id: newId(), name, kind, currency: 'BDT', opening: 0, color: '', archived: false });

/** Your money: accounts, what came in and went out, and where it went this month. */
export default function Wallet() {
  const t = useT();
  const { me } = useApp();
  const acc = useRows('wallet_accounts', me.id), ent = useRows('wallet_entries', me.id), cat = useRows('wallet_categories', me.id);
  const ready = acc.ready && ent.ready && cat.ready;
  const [month, setMonth] = useState(() => isoDay().slice(0, 7));
  const [only, setOnly] = useState(null);
  const [entry, setEntry] = useState(null);
  const [account, setAccount] = useState(null);
  const [cats, setCats] = useState(false);
  const [allCats, setAllCats] = useState(false);
  const [showHidden, setShowHidden] = useState(false);
  const closeEntry = useCallback(() => setEntry(null), []), closeAccount = useCallback(() => setAccount(null), []), closeCats = useCallback(() => setCats(false), []);

  const accounts = (viewAs ? withOlderAccounts(acc.rows, ent.rows, t('ma_olderAccount')) : [...acc.rows]).sort((a, b) => ((a.created_at || '') < (b.created_at || '') ? -1 : 1));
  const live = accounts.filter((a) => !a.archived), hidden = accounts.length - live.length;
  const byId = Object.fromEntries(accounts.map((a) => [a.id, a]));
  const currencies = [...new Set(live.map((a) => a.currency))];
  // Money of different currencies is never added together: the month shows one at a time.
  const main = only ? byId[only]?.currency : currencies.length === 1 || !currencies.includes('BDT') ? currencies[0] || 'BDT' : 'BDT';
  const inMain = ent.rows.filter((e) => (byId[e.account_id]?.currency || 'BDT') === main || (e.to_account_id && e.to_account_id === only));
  const { rows, spent, earned, byCategory } = monthSums(inMain, month, only);
  const others = only ? 0 : monthSums(ent.rows, month).rows.length - rows.length;
  const budgets = Object.fromEntries(categoriesOf('expense', cat.rows, true).map((c) => [c.name.toLowerCase(), c.budget]));
  const days = [...new Set(rows.map((e) => e.happened_on))].sort().reverse();
  const sign = symbol(main);

  if (!ready) return <><AppHead title={t('ma_wallet')} /><Waiting of={[acc, ent, cat]} /></>;
  return (
    <>
      <AppHead title={t('ma_wallet')}>
        {accounts.length > 0 && <button type="button" className="icon-btn" aria-label={t('ma_categories')} title={t('ma_categories')} onClick={() => setCats(true)}><Icon name="shapes" size={22} /></button>}
        {live.length > 0 && !viewAs && <button type="button" className="btn primary" onClick={() => setEntry({ id: newId(), account_id: only || live[0].id, kind: 'expense', amount: null, to_account_id: null, category: '', note: '', happened_on: isoDay() })}><Icon name="plus" size={18} /> {t('ma_add')}</button>}
      </AppHead>
      {accounts.length === 0 ? (viewAs ? <p className="muted center">{t('ma_theirWalletEmpty')}</p> : (
        <Empty icon="wallet" tint="#1fa35b" title={t('ma_walletStart')}>
          {t('ma_walletHelp')}
          <span className="chip-row">{[['Cash', 'cash'], ['bKash', 'mobile'], ['Nagad', 'mobile'], ['Bank', 'bank'], ['Card', 'card']].map(([n, k]) => <button key={n} type="button" className="chip" onClick={() => setAccount(newAccount(n, k))}><Icon name={KIND_ICON[k]} size={16} /> {n}</button>)}</span>
        </Empty>
      )) : (
        <>
          <section className="wallet-card">
            <span className="small">{t('ma_total')}</span>
            {(currencies.length ? currencies : ['BDT']).map((c) => <div key={c} className="wallet-total">{symbol(c)}{money(round2(live.filter((a) => a.currency === c).reduce((n, a) => n + balance(a, ent.rows), 0)))}</div>)}
            <div className="ma-two"><span><span className="small">{t('ma_inMonth')}</span><strong>+{sign}{money(earned)}</strong></span><span><span className="small">{t('ma_outMonth')}</span><strong>−{sign}{money(spent)}</strong></span></div>
          </section>
          <div className="wallet-accounts">
            {(showHidden ? accounts : live).map((a) => (
              <div key={a.id} className={`wallet-account ${only === a.id ? 'on' : ''}`}>
                <button type="button" aria-pressed={only === a.id} onClick={() => setOnly(only === a.id ? null : a.id)}>
                  <span className="row"><Icon name={KIND_ICON[a.kind]} size={17} /> <span className="name">{a.name}</span></span>
                  <strong>{symbol(a.currency)}{money(balance(a, ent.rows))}</strong>
                </button>
                {!viewAs && <button type="button" className="link small" onClick={() => setAccount(a)}>{t('edit')}</button>}
              </div>
            ))}
            {!viewAs && <button type="button" className="wallet-account add" onClick={() => setAccount(newAccount())}><Icon name="plus" size={20} /> {t('ma_account')}</button>}
          </div>
          {hidden > 0 && <button type="button" className="link small" onClick={() => setShowHidden(!showHidden)}>{t(showHidden ? 'ma_hideHidden' : 'ma_showHidden', { n: hidden })}</button>}
          <MonthBar month={month} onMonth={setMonth} max={isoDay().slice(0, 7)} />
          {byCategory.length > 0 && (
            <section className="card">
              <h3>{t('ma_whereWent')}</h3>
              {(allCats ? byCategory : byCategory.slice(0, 6)).map(([name, amount]) => {
                const budget = budgets[name.toLowerCase()];
                const over = budget != null && amount > budget;
                return (
                  <div key={name} className="wallet-cat">
                    <div className="row between"><span>{categoryEmoji(name, cat.rows)} {name}</span>
                      <span className={`small ${over ? 'late' : 'muted'}`}>{budget == null ? `${sign}${money(amount)} · ${Math.round((amount * 100) / spent)}%`
                        : t(over ? 'ma_overBudget' : 'ma_leftBudget', { a: sign + money(amount), b: sign + money(budget), c: sign + money(round2(Math.abs(budget - amount))) })}</span></div>
                    <div className={`wallet-bar ${budget != null && !over ? 'ok' : ''}`}><i style={{ width: `${Math.min(100, (amount * 100) / (budget ?? spent))}%` }} /></div>
                  </div>
                );
              })}
              {byCategory.length > 6 && <button type="button" className="link small" onClick={() => setAllCats(!allCats)}>{t(allCats ? 'ma_showLess' : 'ma_showAll', { n: byCategory.length })}</button>}
            </section>
          )}
          {rows.length === 0 && <p className="muted">{t('ma_monthEmpty')}</p>}
          {days.map((d) => {
            const list = rows.filter((e) => e.happened_on === d).sort((a, b) => ((a.created_at || '9') < (b.created_at || '9') ? 1 : -1));
            const net = round2(list.reduce((n, e) => n + (e.kind === 'income' ? 1 : e.kind === 'expense' ? -1 : 0) * Number(e.amount), 0));
            return (
              <section key={d}>
                <h4 className="ma-label row between"><span>{dayLabel(d, t)}</span>{net !== 0 && <span>{net > 0 ? '+' : '−'}{sign}{money(Math.abs(net))}</span>}</h4>
                {list.map((e) => (
                  <button key={e.id} type="button" className="ma-row wallet-row" onClick={() => setEntry(e)}>
                    <span className="wallet-emoji">{e.kind === 'transfer' ? <Icon name="swap" size={20} /> : categoryEmoji(e.category || 'Other', cat.rows)}</span>
                    <span className="ma-open"><strong>{e.kind === 'transfer' ? t('ma_toAccount', { name: byId[e.to_account_id]?.name || t('ma_account') }) : e.category || 'Other'}</strong><span className="muted small">{[byId[e.account_id]?.name, e.note].filter(Boolean).join(' · ')}</span></span>
                    <strong className={e.kind === 'income' ? 'wallet-in' : ''}>{e.kind === 'income' ? '+' : e.kind === 'expense' ? '−' : ''}{symbol(byId[e.account_id]?.currency || 'BDT')}{money(e.amount)}</strong>
                  </button>
                ))}
              </section>
            );
          })}
          {others > 0 && <p className="muted small">{t('ma_otherCurrency', { n: others })}</p>}
        </>
      )}
      {entry && <EntrySheet start={entry} isNew={!ent.rows.some((e) => e.id === entry.id)} accounts={live.length ? live : accounts} byId={byId} cats={cat.rows} onClose={closeEntry} />}
      {account && <AccountSheet start={account} isNew={!acc.rows.some((a) => a.id === account.id)} entries={ent.rows} onClose={closeAccount} />}
      {cats && <CategoriesSheet cats={cat.rows} onClose={closeCats} />}
    </>
  );
}

const typed = (v, minus = false) => v.replace(minus ? /[^\d.-]/g : /[^\d.]/g, '').slice(0, 14);

function EntrySheet({ start, isNew, accounts, byId, cats, onClose }) {
  const t = useT();
  const [e, setE] = useState(start);
  const [amount, setAmount] = useState(start.amount ? String(Number(start.amount)) : '');
  const [adding, setAdding] = useState(false);
  const set = (x) => setE((s) => ({ ...s, ...x }));
  const value = parseMoney(amount);
  const list = [...accounts, ...[e.account_id, e.to_account_id].filter((id) => id && !accounts.some((a) => a.id === id)).map((id) => byId[id]).filter(Boolean)];
  const cur = byId[e.account_id]?.currency || 'BDT';
  // one amount can't stand for two currencies
  const targets = list.filter((a) => a.id !== e.account_id && a.currency === cur);
  const ok = value && round2(value) > 0 && value < 1e12 && e.happened_on && (e.kind !== 'transfer' || targets.some((a) => a.id === e.to_account_id));
  const choices = categoriesOf(e.kind, cats);
  function done(ev) {
    ev.preventDefault();
    if (!ok) return;
    const move = e.kind === 'transfer';
    save('wallet_entries', { ...e, amount: round2(value), category: move ? '' : e.category || 'Other', to_account_id: move ? e.to_account_id : null, note: e.note.trim() });
    onClose();
  }
  async function remove() { if (await ask(t('ma_deleteEntry'), { confirm: t('delete') })) { save('wallet_entries', { ...start, deleted: true }); onClose(); } }
  return (
    <Sheet title={t(isNew ? 'ma_newEntry' : 'ma_entry')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <Chips label={t('ma_entry')} value={e.kind} onPick={(kind) => set({ kind, category: '', to_account_id: kind === 'transfer' ? targets[0]?.id || null : null })} options={['expense', 'income', 'transfer'].map((k) => [k, t(`ma_${k}`)])} />
        <div className="wallet-amount"><span>{symbol(cur)}</span><input inputMode="decimal" autoFocus={isNew} placeholder="0" aria-label={t('ma_amount')} value={amount} onChange={(x) => setAmount(typed(x.target.value))} /></div>
        <span className="ma-field">{t(e.kind === 'transfer' ? 'ma_fromAccount' : 'ma_account')}</span>
        <Chips label={t('ma_account')} value={e.account_id} onPick={(id) => set({ account_id: id, to_account_id: e.kind === 'transfer' ? list.find((a) => a.id !== id && a.currency === byId[id].currency)?.id || null : null })} options={list.map((a) => [a.id, a.name, KIND_ICON[a.kind]])} />
        {e.kind === 'transfer' ? (
          <>
            <span className="ma-field">{t('ma_toWord')}</span>
            {targets.length ? <Chips label={t('ma_toWord')} value={e.to_account_id} onPick={(id) => set({ to_account_id: id })} options={targets.map((a) => [a.id, a.name, KIND_ICON[a.kind]])} /> : <p className="muted small">{t('ma_needTwo')}</p>}
          </>
        ) : (
          <>
            <span className="ma-field">{t('ma_category')}</span>
            <div className="chip-row wrap-chips">
              {choices.map((c) => <button key={c.name} type="button" className={`chip ${e.category.toLowerCase() === c.name.toLowerCase() ? 'on' : ''}`} onClick={() => set({ category: c.name })}>{c.emoji} {c.name}</button>)}
              {e.category && !choices.some((c) => c.name.toLowerCase() === e.category.toLowerCase()) && <button type="button" className="chip on">{categoryEmoji(e.category, cats)} {e.category}</button>}
              <button type="button" className="chip" onClick={() => setAdding(true)}><Icon name="plus" size={15} /> {t('ma_newWord')}</button>
            </div>
          </>
        )}
        <div className="ma-two"><label>{t('ma_date')}<input type="date" value={e.happened_on} onChange={(x) => set({ happened_on: x.target.value })} /></label><label>{t('ma_note')}<input maxLength={300} value={e.note} onChange={(x) => set({ note: x.target.value })} /></label></div>
        {!viewAs && <div className="row between">{isNew ? <span /> : <button type="button" className="btn danger" onClick={remove}>{t('delete')}</button>}<button className="btn primary" disabled={!ok}>{t('save')}</button></div>}
      </form>
      {adding && <CategoryForm kind={e.kind} cats={cats} onClose={() => setAdding(false)} onSaved={(category) => set({ category })} />}
    </Sheet>
  );
}

function AccountSheet({ start, isNew, entries, onClose }) {
  const t = useT();
  const [a, setA] = useState(start);
  const [opening, setOpening] = useState(Number(start.opening) ? String(Number(start.opening)) : '');
  const set = (x) => setA((s) => ({ ...s, ...x }));
  const value = opening.trim() ? parseMoney(opening) : 0;
  const ok = a.name.trim() && value !== null && Math.abs(value) < 1e12;
  const inside = entries.filter((e) => e.account_id === a.id || e.to_account_id === a.id);
  function done(e) { e.preventDefault(); if (!ok) return; save('wallet_accounts', { ...a, name: a.name.trim(), opening: round2(value) }); onClose(); }
  async function remove() {
    if (!(await ask(t('ma_deleteAccount', { n: inside.length }), { confirm: t('delete') }))) return;
    // its entries first; if one can't be removed, the account stays
    const gone = await Promise.all(inside.map((e) => save('wallet_entries', { ...e, deleted: true })));
    if (gone.every(Boolean)) save('wallet_accounts', { ...start, deleted: true });
    onClose();
  }
  return (
    <Sheet title={t(isNew ? 'ma_newAccount' : 'ma_account')} onClose={onClose}>
      <form onSubmit={done} className="ma-form">
        <input maxLength={40} autoFocus={isNew} placeholder={t('ma_accountLike')} aria-label={t('ma_name')} value={a.name} onChange={(e) => set({ name: e.target.value })} />
        <Chips label={t('ma_account')} value={a.kind} onPick={(kind) => set({ kind })} options={ACCOUNT_KINDS.map((k) => [k, t(`ma_k_${k}`), KIND_ICON[k]])} />
        <div className="ma-two">
          <label>{t('ma_currency')}<select value={a.currency} onChange={(e) => set({ currency: e.target.value })}>{[...new Set([a.currency, ...CURRENCIES])].map((c) => <option key={c}>{c}</option>)}</select></label>
          <label>{t(isNew ? 'ma_howMuch' : 'ma_opening')}<input inputMode="text" placeholder="0" value={opening} onChange={(e) => setOpening(typed(e.target.value, true))} /></label>
        </div>
        {a.kind === 'card' && <p className="muted small">{t('ma_cardHelp')}</p>}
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
            <span className="wallet-emoji">{c.emoji}</span>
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
        <div className="wallet-picks">{[...new Set([emoji, ...PICKS])].map((e) => <button key={e} type="button" className={e === emoji ? 'on' : ''} aria-pressed={e === emoji} onClick={() => setEmoji(e)}>{e}</button>)}</div>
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
