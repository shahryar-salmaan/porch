import { categoriesOf, round2 } from './wallet.js';

// A table exported by another money app (or by Porch itself), read on the device. The Android app reads it
// the same way (WalletImport.kt); nothing is saved before the person has seen what was found.

/** Lines and cells of a CSV file; the separator is the one the first lines use most. */
export function readTable(text) {
  text = text.replace(/^\uFEFF/, '');
  const head = text.split(/\r?\n/).slice(0, 5).join('\n');
  const sep = [',', ';', '\t'].map((c) => [c, head.split(c).length]).sort((a, b) => b[1] - a[1])[0][0];
  const rows = []; let row = [], cell = '', inside = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (inside) { if (c !== '"') cell += c; else if (text[i + 1] === '"') { cell += '"'; i++; } else inside = false; }
    else if (c === '"' && !cell.trim()) { inside = true; cell = ''; }
    else if (c === sep) { row.push(cell); cell = ''; }
    else if (c === '\n') { row.push(cell); rows.push(row); row = []; cell = ''; }
    else if (c !== '\r') cell += c;
  }
  if (cell || row.length) { row.push(cell); rows.push(row); }
  return rows.map((r) => r.map((x) => x.trim())).filter((r) => r.some(Boolean));
}

// what other apps call each column
const NAMES = {
  date: ['date', 'time', 'date and time', 'datetime', 'day', 'transaction date', 'period', 'happened on'],
  kind: ['type', 'income/expense', 'transaction type', 'kind'],
  amount: ['amount', 'value', 'sum', 'money'],
  out: ['expense', 'expenses', 'debit', 'withdrawal', 'money out', 'spent', 'paid out'],
  into: ['income', 'credit', 'deposit', 'money in', 'received', 'paid in'],
  currency: ['currency', 'currency code'],
  account: ['account', 'wallet', 'account name', 'from account', 'from', 'accounts', 'payment method'],
  to: ['to', 'to account', 'to account / to category', 'transfer to'],
  category: ['category', 'category name', 'categories'],
  sub: ['subcategory', 'sub category', 'sub-category'],
  note: ['note', 'notes', 'description', 'comment', 'memo', 'details', 'title', 'payee'],
};
const columnsOf = (row) => {
  const names = row.map((c) => c.toLowerCase().replace(/\s+/g, ' ')), out = {};
  for (const [k, list] of Object.entries(NAMES)) for (const n of list) { const at = names.indexOf(n); if (at >= 0) { out[k] = at; break; } }
  return out.date != null && (out.amount != null || out.out != null || out.into != null) ? out : null;
};

const MONTHS = ['jan', 'feb', 'mar', 'apr', 'may', 'jun', 'jul', 'aug', 'sep', 'oct', 'nov', 'dec'];
const digits = (s) => s.replace(/[০-৯]/g, (d) => String('০১২৩৪৫৬৭৮৯'.indexOf(d)));
/** The numbers of a date: { y, m, d }, or { a, b, y } when it isn't said which one is the day. */
function dateParts(text) {
  const s = digits(text).toLowerCase(); let m;
  const year = (y) => (y.length === 2 ? 2000 + Number(y) : Number(y));
  if ((m = /^(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})(?!\d)/.exec(s)) || (m = /^(\d{4})(\d{2})(\d{2})(?!\d)/.exec(s))) return { y: +m[1], m: +m[2], d: +m[3] };
  if ((m = /^(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})(?!\d)/.exec(s))) return { a: +m[1], b: +m[2], y: year(m[3]) };
  if ((m = /^(?:[a-z]+,? )?(\d{1,2})[ -]([a-z]{3})[a-z]*\.?,?[ -](\d{4}|\d{2})(?!\d)/.exec(s))) return { y: year(m[3]), m: MONTHS.indexOf(m[2]) + 1, d: +m[1] };
  if ((m = /^(?:[a-z]+, )?([a-z]{3})[a-z]*\.? (\d{1,2}),? (\d{4})(?!\d)/.exec(s))) return { y: +m[3], m: MONTHS.indexOf(m[1]) + 1, d: +m[2] };
  return null;
}
function isoOf(p, dayFirst) {
  if (!p) return null;
  const { y } = p, m = p.m ?? (dayFirst ? p.b : p.a), d = p.d ?? (dayFirst ? p.a : p.b);
  if (y < 1970 || y > 2100 || m < 1 || m > 12 || d < 1 || d > new Date(Date.UTC(y, m, 0)).getUTCDate()) return null;
  return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

/** "৳ 1,234.50", "(120)", "1.234,50", "1,00,000": the number, or null. */
export function amountOf(text) {
  let s = digits(text || '').replace(/−/g, '-');
  const minus = /^\s*\(.*\)\s*$/.test(s) || /^[^\d]*-/.test(s) || /-\s*$/.test(s);
  s = s.replace(/[^\d.,]/g, '').replace(/^[.,]+(?=\d{3,})|[.,]+$/g, '');
  if (!/\d/.test(s)) return null;
  const comma = s.lastIndexOf(','), dot = s.lastIndexOf('.');
  if (comma >= 0 && dot >= 0) s = comma > dot ? s.replaceAll('.', '').replace(',', '.') : s.replaceAll(',', '');
  else if (comma >= 0) s = /^\d+,\d{1,2}$/.test(s) ? s.replace(',', '.') : s.replaceAll(',', '');
  else if (s.split('.').length > 2) s = s.replaceAll('.', '');
  const v = round2(Number(s));
  return Number.isFinite(v) && v < 1e12 ? (minus ? -v : v) : null;
}

function kindOf(text) {
  const s = text.toLowerCase();
  if (/transfer|moved/.test(s)) return 'transfer';
  if (/inc|got|credit|deposit/.test(s)) return 'income';
  if (/exp|spen|debit|withdraw/.test(s)) return 'expense';
  return null;
}

// other apps' names for Porch's own categories
const SAME = { expense: { Food: ['food & drinks', 'food & drink', 'food & dining', 'food and drinks', 'foods', 'eating out', 'restaurant', 'restaurants', 'dining', 'meals'], Transport: ['transportation', 'bus', 'taxi', 'fuel', 'cng', 'rickshaw', 'commute'],
  Bills: ['bill', 'utilities', 'utility', 'electricity', 'bills & utilities'], 'Mobile & internet': ['phone', 'internet', 'telephone', 'mobile', 'communications', 'mobile recharge'], Shopping: ['clothes', 'clothing', 'apparel'],
  Rent: ['house rent'], Health: ['medical', 'healthcare', 'medicine', 'doctor'], Education: ['study', 'books'], Fun: ['entertainment', 'movies', 'leisure'], Gifts: ['gift'], Charity: ['donation', 'donations', 'zakat'], Groceries: ['grocery', 'bazar'],
  'Snacks & tea': ['snacks', 'tea', 'coffee'], Fees: ['fee', 'charges', 'bank fees'], Other: ['others', 'misc', 'miscellaneous', 'uncategorized'] },
income: { Salary: ['wage', 'wages', 'paycheck'], Gift: ['gifts'], Other: ['others', 'misc', 'miscellaneous', 'uncategorized'] } };
function categoryFor(name, kind, mine) {
  const n = name.trim().replace(/\s+/g, ' ').slice(0, 40).trim(), low = n.toLowerCase();
  if (!n) return 'Other';
  return categoriesOf(kind, mine, true).find((c) => c.name.toLowerCase() === low)?.name || Object.entries(SAME[kind]).find(([, l]) => l.includes(low))?.[0] || n;
}
/** The sign an account gets: what it was said to be, unless its name clearly says a bank or card was left as "Cash". */
export function lookKind(a) {
  const said = ['cash', 'other'].includes(a.kind) ? accountKind(a.name || '') : 'other';
  return said === 'other' || said === 'cash' ? a.kind : said;
}
export function accountKind(name) {
  const n = name.toLowerCase();
  return /bkash|nagad|rocket|upay|mobile/.test(n) ? 'mobile' : /card|visa|amex/.test(n) ? 'card' : /sav/.test(n) ? 'savings' : /bank/.test(n) ? 'bank' : /cash|wallet|hand/.test(n) ? 'cash' : 'other';
}

/**
 * What a file holds: { rows, skipped, unsure, hasAccounts, saysCurrency }, or null when it isn't a table of entries.
 * Rows: { date, kind, amount, account, to, currency, category, note }. `unsure`: 03/04 could be
 * either way round: [the day first, the month first] of one such date.
 */
export function readEntries(text, { mine = [], currency = 'BDT', dayFirst = null } = {}) {
  const table = readTable(text);
  const at = table.slice(0, 15).findIndex((r) => columnsOf(r));
  if (at < 0) return null;
  const col = columnsOf(table[at]), data = table.slice(at + 1);
  const get = (r, k) => (col[k] == null ? '' : r[col[k]] || '');
  const dates = data.map((r) => dateParts(get(r, 'date')));
  const open = dates.filter((p) => p?.a != null);
  const mustDay = open.some((p) => p.a > 12), mustMonth = open.some((p) => p.b > 12);
  const odd = open.find((p) => p.a !== p.b), unsure = odd && !mustDay && !mustMonth ? [isoOf(odd, true), isoOf(odd, false)] : null;
  const first = unsure ? dayFirst ?? true : !mustMonth;
  const minus = col.amount != null && data.some((r) => amountOf(get(r, 'amount')) < 0);
  const clean = (s) => (/^'[=+\-@]/.test(s) ? s.slice(1) : s).replace(/\s+/g, ' ').trim(); // Porch's own table marks a cell that looks like a formula
  const rows = []; let skipped = 0;
  data.forEach((r, i) => {
    const date = isoOf(dates[i], first);
    let amount, kind = kindOf(get(r, 'kind'));
    if (col.amount != null) { amount = amountOf(get(r, 'amount')); kind ||= minus ? (amount < 0 ? 'expense' : 'income') : 'expense'; }
    else { const o = amountOf(get(r, 'out')), n = amountOf(get(r, 'into')); amount = o || n; kind ||= o ? 'expense' : 'income'; }
    if (!date || !amount) { skipped++; return; }
    let account = clean(get(r, 'account')), to = clean(get(r, 'to')), category = clean(get(r, 'category'));
    if (kind === 'transfer') {
      const two = account.split(/\s*(?:->|→|=>)\s*/);
      if (two.length === 2) [account, to] = two;
      to ||= category;
      if (!to || !account || to.toLowerCase() === account.toLowerCase()) { skipped++; return; }
    } else { if (col.category == null) category = to; to = ''; }
    const cur = get(r, 'currency').toUpperCase();
    const note = [clean(get(r, 'note')), clean(get(r, 'sub'))].filter(Boolean).join(' · ');
    rows.push({ date, kind, amount: Math.abs(amount), account: account.slice(0, 40).trim(), to: to.slice(0, 40).trim(), currency: /^[A-Z]{3}$/.test(cur) ? cur : currency,
      category: kind === 'transfer' ? '' : categoryFor(category, kind, mine), note: note.slice(0, 300).trim() });
  });
  return { rows, skipped, unsure, hasAccounts: rows.some((r) => r.account), saysCurrency: col.currency != null };
}

const idOf = async (key) => {
  const h = [...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(key)))].map((b) => b.toString(16).padStart(2, '0')).join('');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20, 32)}`;
};

/** Accounts people already have, changed so that they go on showing the amount they show now. */
export function keepAmounts(accounts, added) {
  const change = {}, add = (id, by) => { if (id) change[id] = round2((change[id] || 0) + by); };
  for (const e of added) { add(e.account_id, e.kind === 'income' ? e.amount : -e.amount); add(e.to_account_id, e.amount); }
  return accounts.filter((a) => change[a.id]).map((a) => ({ ...a, opening: round2(Number(a.opening) - change[a.id]) }));
}

/**
 * What would be added: { entries, newAccounts, kept, categories, already }. `fallback` is the account for rows
 * that don't say one (null: Cash). Every row has a fixed id, so the same file twice adds nothing twice. Accounts people already
 * have keep the amount they show (`kept`: only what they started with changes); new ones hold what the file adds up to.
 */
export async function planImport(found, { who, accounts, entries, mine, fallback }) {
  const newAccounts = [], ids = new Map(), seen = new Map();
  const account = async (name, currency, strict) => {
    if (!name && fallback?.currency === currency) return fallback;
    name ||= 'Cash';
    const key = `${name.toLowerCase()}/${currency}`;
    if (!ids.has(key)) {
      const id = await idOf(`${who}\naccount\n${key}`), named = accounts.filter((a) => !a.deleted && a.name.trim().toLowerCase() === name.toLowerCase());
      // brought in before and renamed since: still the same one
      const have = named.find((a) => a.currency === currency) || accounts.find((a) => a.id === id) || (!strict && !found.saysCurrency && named[0]);
      if (!have) newAccounts.push({ id, name, kind: accountKind(name), currency, opening: 0, archived: false, deleted: false });
      ids.set(key, have || newAccounts.at(-1));
    }
    return ids.get(key);
  };
  const same = (a, to, e) => [a, to || '', e.kind, Math.round(Number(e.amount) * 100), e.happened_on || e.date, (e.category || '').toLowerCase(), (e.note || '').trim()].join('\n');
  const have = new Map(), known = new Set(entries.map((e) => e.id));
  for (const e of entries) { const k = same(e.account_id, e.to_account_id, e); have.set(k, (have.get(k) || 0) + 1); }
  const out = []; let already = 0;
  for (const r of found.rows) {
    const a = await account(r.account, r.currency), to = r.kind === 'transfer' ? await account(r.to, a.currency, true) : null;
    const key = same(a.id, to?.id, r), n = (seen.get(key) || 0) + 1; seen.set(key, n);
    const id = await idOf(`${who}\n${key}\n${n}`);
    if (known.has(id) || n <= (have.get(key) || 0)) { already++; continue; }
    out.push({ id, account_id: a.id, to_account_id: to?.id || null, kind: r.kind, amount: r.amount, category: r.category, note: r.note, happened_on: r.date, deleted: false });
  }
  const used = new Set(out.flatMap((e) => [e.account_id, e.to_account_id]));
  const categories = [];
  for (const e of out) if (e.kind !== 'transfer' && !categoriesOf(e.kind, mine, true).some((c) => c.name.toLowerCase() === e.category.toLowerCase()) && !categories.some((c) => c.kind === e.kind && c.name.toLowerCase() === e.category.toLowerCase())) categories.push({ kind: e.kind, name: e.category });
  return { entries: out, newAccounts: newAccounts.filter((a) => used.has(a.id)), kept: keepAmounts(accounts, out), categories, already };
}
