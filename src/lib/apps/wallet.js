import { addDays, addMonths, daysInMonth } from './dates.js';

// The Wallet's sums, the same as in the Android app. The category names are saved with each entry,
// so both must use exactly these.
const EXPENSE = [['Food', '🍛'], ['Transport', '🛺'], ['Bills', '💡'], ['Mobile & internet', '📶'], ['Shopping', '🛍️'], ['Rent', '🏠'],
  ['Health', '💊'], ['Education', '📚'], ['Family', '👨‍👩‍👧'], ['Fun', '🎉'], ['Gifts', '🎁'], ['Charity', '🤲'],
  ['Groceries', '🛒'], ['Snacks & tea', '☕'], ['Fees', '🧾']];
const INCOME = [['Salary', '💼'], ['Business', '🏪'], ['Freelance', '💻'], ['Gift', '🎁'], ['Tuition', '📖']];
export const ACCOUNT_KINDS = ['cash', 'mobile', 'bank', 'card', 'savings', 'other'];
export const CURRENCIES = ['BDT', 'USD', 'EUR', 'GBP', 'INR', 'SAR', 'AED', 'MYR', 'SGD', 'CAD', 'AUD', 'JPY'];
export const symbol = (c) => ({ BDT: '৳', USD: '$', EUR: '€', GBP: '£', INR: '₹', MYR: 'RM' }[c] || `${c} `);

export const money = (v) => Number(v).toLocaleString('en-US', Number(v) % 1 === 0 ? { maximumFractionDigits: 0 } : { minimumFractionDigits: 2, maximumFractionDigits: 2 });
export const round2 = (v) => Math.round(v * 100) / 100;
/** What was typed as a number, or null. */
export const parseMoney = (text) => { const s = String(text).replaceAll(',', '').trim(); return /^-?(\d+\.?\d*|\.\d+)$/.test(s) ? Number(s) : null; };

/** What's in an account now: what it started with, plus money in, minus money out. */
export function balance(account, entries) {
  let b = Number(account.opening);
  for (const e of entries) {
    const amount = Number(e.amount);
    if (e.account_id === account.id) b += e.kind === 'income' ? amount : -amount;
    else if (e.kind === 'transfer' && e.to_account_id === account.id) b += Number(e.to_amount ?? e.amount);
  }
  return round2(b);
}

/** Built-in categories (with your emoji, budget or hiding), then your own, and "Other" always last. */
export function categoriesOf(kind, mine, withHidden = false) {
  const rows = mine.filter((c) => c.kind === kind);
  const named = new Map(rows.map((r) => [r.name.trim().toLowerCase(), r]));
  const make = (name, emoji, builtIn, r) => ({ name, emoji: r?.emoji || emoji, builtIn, hidden: Boolean(r?.hidden) && name !== 'Other', budget: r?.budget == null ? null : Number(r.budget), row: r || null });
  const base = (kind === 'income' ? INCOME : EXPENSE).map(([n, e]) => make(n, e, true, named.get(n.toLowerCase())));
  const builtIn = new Set([...base.map((c) => c.name.toLowerCase()), 'other']);
  const own = rows.filter((r) => !builtIn.has(r.name.trim().toLowerCase()))
    .sort((a, b) => a.position - b.position || a.name.localeCompare(b.name)).map((r) => make(r.name.trim(), '🏷️', false, r));
  return [...[...base, ...own].filter((c) => withHidden || !c.hidden), make('Other', '📦', true, named.get('other'))];
}
export const categoryEmoji = (name, mine) =>
  [...categoriesOf('expense', mine, true), ...categoriesOf('income', mine, true)].find((c) => c.name.toLowerCase() === name.toLowerCase())?.emoji || '📦';

/** One month's money, for one account or all of them. */
export function monthSums(entries, month, account = null) {
  const rows = entries.filter((e) => e.happened_on.startsWith(month) && (!account || e.account_id === account || e.to_account_id === account));
  const sum = (kind) => round2(rows.filter((e) => e.kind === kind).reduce((n, e) => n + Number(e.amount), 0));
  const cats = new Map();
  for (const e of rows) if (e.kind === 'expense') { const c = e.category || 'Other'; cats.set(c, round2((cats.get(c) || 0) + Number(e.amount))); }
  return { rows, spent: sum('expense'), earned: sum('income'), byCategory: [...cats].sort((a, b) => b[1] - a[1]) };
}

/** In the owner's view an entry can belong to an account made before the start date, which stays private: a stand-in without its name. */
export function withOlderAccounts(accounts, entries, label) {
  const known = new Set(accounts.map((a) => a.id));
  const older = [...new Set(entries.flatMap((e) => [e.account_id, e.to_account_id]).filter((id) => id && !known.has(id)))];
  return [...accounts, ...older.map((id, i) => ({ id, name: older.length === 1 ? label : `${label} ${i + 1}`, kind: 'other', currency: 'BDT', opening: 0, archived: false }))];
}

/** What was spent in each of the `n` months up to `last`, oldest first. */
export function spentByMonth(entries, last, n = 6) {
  const sums = {};
  for (const e of entries) if (e.kind === 'expense') { const m = e.happened_on.slice(0, 7); sums[m] = (sums[m] || 0) + Number(e.amount); }
  return Array.from({ length: n }, (_, i) => addMonths(last, i - n + 1)).map((m) => [m, round2(sums[m] || 0)]);
}
/** The last month before `month` with something in it (in one account, when one is open); null when there is none. */
export function monthBefore(entries, month, account = null) {
  let last = '';
  for (const e of entries) if (!e.deleted && (!account || e.account_id === account || e.to_account_id === account) && e.happened_on < `${month}-01` && e.happened_on > last) last = e.happened_on;
  return last ? last.slice(0, 7) : null;
}
/** Spent this month up to today against the month before up to the same day: [now, then]; null with nothing to compare. */
export function paceOf(entries, today) {
  const month = today.slice(0, 7), before = addMonths(month, -1);
  const until = `${before}-${String(Math.min(Number(today.slice(8)), daysInMonth(before))).padStart(2, '0')}`;
  const sum = (m, to) => round2(entries.filter((e) => e.kind === 'expense' && e.happened_on.startsWith(m) && e.happened_on <= to).reduce((n, e) => n + Number(e.amount), 0));
  const then = sum(before, until);
  return then ? [sum(month, today), then] : null;
}
/** What you add again and again (the same thing for the same amount, twice or more lately), most often first. */
export function usuals(entries, kind, today, accounts) {
  const groups = new Map(), from = addDays(today, -90);
  for (const e of entries) if (e.kind === kind && kind !== 'transfer' && accounts.includes(e.account_id) && e.happened_on >= from) {
    const key = [e.category.toLowerCase(), Number(e.amount), e.note.trim().toLowerCase()].join('|');
    groups.set(key, [...(groups.get(key) || []), e]);
  }
  return [...groups.values()].filter((g) => g.length > 1).sort((a, b) => b.length - a.length).slice(0, 5).map((g) => g.reduce((a, b) => (b.happened_on > a.happened_on ? b : a)));
}
export const entryMatches = (e, query, names) => {
  const q = query.trim().toLowerCase();
  return [e.note, e.category, names[e.account_id], names[e.to_account_id]].some((x) => x?.toLowerCase().includes(q)) || parseMoney(q) === Number(e.amount);
};
/** 950, 1.2k, 45k, 1.3m */
export const shortMoney = (v) => { const one = (x) => String(x >= 10 ? Math.round(x) : Math.round(x * 10) / 10); return v >= 999500 ? `${one(v / 1e6)}m` : v >= 1000 ? `${one(v / 1000)}k` : String(Math.round(v)); };

// ---------- bills, debts, goals and budgets (update 174), the same as WalletLogic.kt ----------

/** "120+45*2" as 210; null when it isn't a sum. */
export function calc(text) {
  const s = String(text).replace(/[\s,]/g, '').replaceAll('×', '*').replaceAll('÷', '/').replaceAll('−', '-');
  let at = 0, bad = !s;
  const one = () => {
    if (s[at] === '-') { at++; return -one(); }
    if (s[at] === '(') { at++; const v = sum(); if (s[at] === ')') at++; else bad = true; return v; }
    const part = s.slice(at).match(/^(\d+\.?\d*|\.\d+)/);
    if (!part) { bad = true; return 0; }
    at += part[0].length;
    return Number(part[0]);
  };
  const times = () => { let v = one(); while (s[at] === '*' || s[at] === '/') { if (s[at++] === '*') v *= one(); else v /= one(); } return v; };
  const sum = () => { let v = times(); while (s[at] === '+' || s[at] === '-') { if (s[at++] === '+') v += times(); else v -= times(); } return v; };
  const v = sum();
  return bad || at !== s.length || !Number.isFinite(v) ? null : round2(v);
}

const STEP = { month: 1, quarter: 3, year: 12 };
/** The day after `date` on which it comes again; `day` keeps "the 31st" through short months. */
export function nextTime(date, repeats, day) {
  if (repeats === 'week') return addDays(date, 7);
  if (!STEP[repeats]) return null;
  const m = addMonths(date.slice(0, 7), STEP[repeats]);
  return `${m}-${String(Math.min(day || Number(date.slice(8)), daysInMonth(m))).padStart(2, '0')}`;
}
export const isDebt = (p) => p.kind === 'lent' || p.kind === 'borrowed';
/** Lending isn't spending and getting it back isn't earning: these change what an account holds, not the month's sums. */
export function withoutDebts(entries, plans) {
  const debts = new Set(plans.filter(isDebt).map((p) => p.id));
  return debts.size ? entries.filter((e) => !debts.has(e.plan_id)) : entries;
}
/** What is still to come back (or to give back). */
export const debtLeft = (p, entries) => round2(Math.max(0, Number(p.amount) - Number(p.saved)
  - entries.filter((e) => e.plan_id === p.id && e.kind === (p.kind === 'lent' ? 'income' : 'expense')).reduce((n, e) => n + Number(e.amount), 0)));
/** How much of a goal is there: what is in its account, or what was put aside by hand. */
export const goalSaved = (p, accounts, entries) => { const a = p.account_id && accounts.find((x) => x.id === p.account_id); return p.account_id ? Math.max(0, a ? balance(a, entries) : 0) : Number(p.saved); };
/** What to put aside each month to reach a goal in time; null without a date or when it is reached. */
export function goalEachMonth(p, saved, today) {
  const left = Number(p.amount) - saved;
  if (!p.next_on || left <= 0 || p.next_on <= today) return null;
  const months = (Number(p.next_on.slice(0, 4)) - Number(today.slice(0, 4))) * 12 + Number(p.next_on.slice(5, 7)) - Number(today.slice(5, 7));
  return round2(left / Math.max(1, months));
}
/** Bills to come up to `until` (late ones too), every time each falls due: [plan, day], earliest first. */
export function billsUntil(plans, until) {
  const out = [];
  for (const p of plans) if (p.kind === 'bill' && !p.done) for (let d = p.next_on, n = 0; d && d <= until && n < 60; d = nextTime(d, p.repeats, p.day), n++) out.push([p, d]);
  return out.sort((a, b) => (a[1] === b[1] ? a[0].name.toLowerCase().localeCompare(b[0].name.toLowerCase()) : a[1] < b[1] ? -1 : 1));
}
/** The entry for a bill due on `date`. Always the same id for the same day, so two devices never write it twice. */
export const billEntry = (p, date, account, on = date, amount = Number(p.amount)) => ({ id: p.id.slice(0, 28) + date.replaceAll('-', ''), account_id: account, kind: p.flow, amount,
  to_account_id: null, category: p.category || (p.flow === 'expense' ? 'Bills' : 'Other'), note: p.name, happened_on: on, plan_id: p.id });
/** The bill after it was paid for its day: the next day, or done. */
/** What the Calendar shows from the Wallet: every bill on its days, and debts on the day they were promised back. */
export function moneyDays(plans, until) {
  const out = {};
  for (const [p, d] of [...billsUntil(plans, until), ...plans.filter((p) => ['lent', 'borrowed'].includes(p.kind) && !p.done && !p.deleted && p.next_on).map((p) => [p, p.next_on])]) (out[d] ||= []).push(p);
  return out;
}
export const billAfter = (p) => { const next = p.next_on && nextTime(p.next_on, p.repeats, p.day); return next ? { ...p, next_on: next } : { ...p, done: true }; };
/** What is left of the month's budget, and how much a day that is (today counts). */
export function budgetLeft(budget, spent, today) {
  const left = round2(budget - spent);
  return [left, round2(Math.max(0, left) / (daysInMonth(today.slice(0, 7)) - Number(today.slice(8)) + 1))];
}
export function reportOf(entries, month, today) {
  const now = monthSums(entries, month), then = monthSums(entries, addMonths(month, -1));
  const a = Object.fromEntries(now.byCategory), b = Object.fromEntries(then.byCategory);
  const days = month === today.slice(0, 7) ? Number(today.slice(8)) : daysInMonth(month);
  return { spent: now.spent, earned: now.earned, aDay: round2(now.spent / days),
    biggest: now.rows.filter((e) => e.kind === 'expense').reduce((m, e) => (!m || Number(e.amount) > Number(m.amount) ? e : m), null),
    changes: then.byCategory.length ? [...new Set([...Object.keys(a), ...Object.keys(b)])].map((n) => [n, a[n] || 0, b[n] || 0]).filter((x) => x[1] !== x[2])
      .sort((x, y) => Math.abs(y[1] - y[2]) - Math.abs(x[1] - x[2]) || (x[0] < y[0] ? -1 : 1)).slice(0, 5) : [] };
}
/** Everything together at the end of each of the `n` months up to `last`. The accounts must have one currency. */
export function worthByMonth(accounts, entries, last, n = 12) {
  const ids = new Set(accounts.map((a) => a.id)), sums = {};
  for (const e of entries) {
    const m = e.happened_on.slice(0, 7);
    if (ids.has(e.account_id)) sums[m] = (sums[m] || 0) + (e.kind === 'income' ? 1 : -1) * Number(e.amount);
    if (e.kind === 'transfer' && ids.has(e.to_account_id)) sums[m] = (sums[m] || 0) + Number(e.to_amount ?? e.amount);
  }
  const open = accounts.reduce((k, a) => k + Number(a.opening), 0);
  return Array.from({ length: n }, (_, i) => addMonths(last, i - n + 1)).map((m) => [m, round2(open + Object.entries(sums).reduce((k, [x, v]) => (x <= m ? k + v : k), 0))]);
}
/** Every entry as a table other apps can open (Excel, Google Sheets). */
export function walletCsv(entries, byId) {
  const cell = (s) => { const x = /^[=+\-@\t\r]/.test(s) ? `'${s}` : s; return /[,"\n\r]/.test(x) ? `"${x.replaceAll('"', '""')}"` : x; }; // a cell that begins like a formula would be worked out by Excel
  const type = { income: 'Got', expense: 'Spent', transfer: 'Moved' };
  const rows = [...entries].sort((a, b) => (a.happened_on + (a.created_at || '9') < b.happened_on + (b.created_at || '9') ? -1 : 1));
  return '\uFEFFDate,Type,Amount,Currency,Account,To,Category,Note\r\n' + rows.map((e) => [e.happened_on, type[e.kind], round2(e.amount).toFixed(2), byId[e.account_id]?.currency || 'BDT',
    cell(byId[e.account_id]?.name || ''), cell(byId[e.to_account_id]?.name || ''), cell(e.category), cell(e.note)].join(',') + '\r\n').join('');
}

// ---------- accounts, cards and the calendar (update 182), the same as WalletLogic.kt ----------

/** What you have and what you owe on cards, in one currency. A card in minus is a debt, not money you have less of. */
export function haveAndOwe(accounts, now, currency) {
  let have = 0, owe = 0;
  for (const a of accounts) if (a.currency === currency) { const b = now[a.id] || 0; if (a.kind === 'card' && b < 0) owe -= b; else have += b; }
  return [round2(have), round2(owe)];
}
/** The next day a card must be paid, today included. */
export function dueNext(day, today) {
  const on = (m) => `${m}-${String(Math.min(day, daysInMonth(m))).padStart(2, '0')}`;
  const m = today.slice(0, 7);
  return on(m) >= today ? on(m) : on(addMonths(m, 1));
}
/** Cards that must be paid, as bills to show; never saved. Once something was paid into a card it is quiet until its next day. */
export function cardsDue(accounts, now, entries, today) {
  return accounts.filter((a) => a.kind === 'card' && !a.archived && a.due_day && round2(-(now[a.id] || 0)) > 0).map((a) => {
    const next = dueNext(a.due_day, today), before = dueNext(a.due_day, `${addMonths(next.slice(0, 7), -1)}-01`);
    const paid = entries.some((e) => !e.deleted && e.kind === 'transfer' && e.to_account_id === a.id && e.happened_on > before);
    return { id: `card:${a.id}`, card: a.id, kind: 'bill', name: a.name, emoji: '💳', amount: round2(-now[a.id]), currency: a.currency, flow: 'expense', category: 'Bills', repeats: 'none', day: null,
      next_on: paid ? dueNext(a.due_day, addDays(next, 1)) : next };
  });
}
/** What came in and went out on each day of a month: { day: [in, out] }. */
export function dayTotals(entries, month) {
  const out = {};
  for (const e of entries) if (!e.deleted && e.kind !== 'transfer' && e.happened_on.startsWith(month)) {
    const d = (out[Number(e.happened_on.slice(8, 10))] ||= [0, 0]), i = e.kind === 'income' ? 0 : 1;
    d[i] = round2(d[i] + Number(e.amount));
  }
  return out;
}
/** What you wrote lately for the same thing, most often first, to tap instead of typing. */
export function noteIdeas(entries, kind, category, typed, today) {
  const from = addDays(today, -180), t = typed.trim().toLowerCase(), c = category.toLowerCase(), groups = new Map();
  for (const e of entries) {
    const note = (e.note || '').trim(), key = note.toLowerCase();
    if (e.deleted || e.kind !== kind || (c && e.category.toLowerCase() !== c) || e.happened_on < from || e.plan_id || !note || note.length > 30 || !key.startsWith(t) || key === t) continue;
    groups.set(key, [...(groups.get(key) || []), note]);
  }
  return [...groups.values()].sort((a, b) => b.length - a.length).slice(0, 6).map((g) => g[0]);
}
/** The names you used most in the last 90 days first, the others in the order they had. */
export function usedFirst(names, entries, kind, today) {
  const from = addDays(today, -90), count = {};
  for (const e of entries) if (!e.deleted && e.kind === kind && e.happened_on >= from) { const c = e.category.toLowerCase(); count[c] = (count[c] || 0) + 1; }
  return [...names].sort((a, b) => (count[b.toLowerCase()] || 0) - (count[a.toLowerCase()] || 0));
}
/** The biggest five, and the rest together under "". */
export const sharesOf = (byCategory) => (byCategory.length <= 6 ? byCategory : [...byCategory.slice(0, 5), ['', round2(byCategory.slice(5).reduce((n, [, v]) => n + v, 0))]]);
/** What moving money cost, written down as its own entry; null when it cost nothing. */
export const feeEntry = (move, fee, id, to) => (move.kind !== 'transfer' || !fee || round2(fee) <= 0 ? null
  : { id, account_id: move.account_id, kind: 'expense', amount: round2(fee), to_account_id: null, category: 'Fees', note: `Moved to ${to}`.slice(0, 300), happened_on: move.happened_on });
/** The account with `real` in it: only what it started with changes, so nothing counts as spent or got. */
export const withBalance = (a, now, real) => ({ ...a, opening: round2(Number(a.opening) + real - now) });
/** An account's colour: the one you chose, or one for its kind. */
export const WALLET_COLORS = ['#157A45', '#C2185B', '#1D5FBF', '#6A3FC0', '#B4530A', '#0B7285', '#B3261E', '#4A5568'];
export const accountColor = (a) => (WALLET_COLORS.includes(a.color) ? a.color : WALLET_COLORS[{ cash: 0, mobile: 1, bank: 2, card: 3, savings: 4 }[a.kind] ?? 7]);
/** A category's colour: its own, or for one of yours always the same one, worked out from its name. */
const CATEGORY_COLORS = ['#E8743B', '#2F8FD8', '#C99700', '#12A594', '#D6409F', '#8E6C4E', '#E5484D', '#5B5BD6', '#30A46C', '#9D5BD2', '#6BA539', '#7A8594'];
const CATEGORY_PLACES = ['food', 'transport', 'bills', 'mobile & internet', 'shopping', 'rent', 'health', 'education', 'family', 'fun', 'groceries', 'fees'];
export function categoryColor(name) {
  const n = name.trim().toLowerCase(), at = CATEGORY_PLACES.indexOf(n);
  return CATEGORY_COLORS[at >= 0 ? at : Array.from({ length: n.length }, (_, i) => n.charCodeAt(i)).reduce((a, b) => a + b, 0) % CATEGORY_COLORS.length];
}
