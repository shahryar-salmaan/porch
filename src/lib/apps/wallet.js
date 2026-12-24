import { addDays, addMonths, daysInMonth } from './dates.js';

// The Wallet's sums, the same as in the Android app. The category names are saved with each entry,
// so both must use exactly these.
const EXPENSE = [['Food', '🍛'], ['Transport', '🛺'], ['Bills', '💡'], ['Mobile & internet', '📶'], ['Shopping', '🛍️'], ['Rent', '🏠'],
  ['Health', '💊'], ['Education', '📚'], ['Family', '👨‍👩‍👧'], ['Fun', '🎉'], ['Gifts', '🎁'], ['Charity', '🤲']];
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
    else if (e.kind === 'transfer' && e.to_account_id === account.id) b += amount;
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
