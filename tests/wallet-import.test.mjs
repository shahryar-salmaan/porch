import test from 'node:test';
import assert from 'node:assert/strict';
import { amountOf, planImport, readEntries, readTable } from '../src/lib/apps/walletImport.js';
import { balance, walletCsv } from '../src/lib/apps/wallet.js';

// The same examples as WalletImportTest.kt.
const line = (r) => `${r.date} ${r.kind} ${r.amount} ${r.account}>${r.to} ${r.currency} ${r.category} "${r.note}"`;
const lines = (text, more) => readEntries(text, more).rows.map(line);

test('amounts as other apps write them', () => {
  assert.deepEqual(['৳ 1,234.50', '(120)', '1.234,50', '1,00,000', '-45', '12,5', '১২০', '$5.00', 'free', '', '1.000.000', '20-'].map(amountOf), [1234.5, -120, 1234.5, 100000, -45, 12.5, 120, 5, null, null, 1000000, -20]);
  assert.deepEqual(readTable('a;"b;1";"say ""hi"""\n\n1;2;3'), [['a', 'b;1', 'say "hi"'], ['1', '2', '3']]);
});

test('tables of different apps', () => {
  assert.deepEqual(lines('TIME,TYPE,AMOUNT,CATEGORY,ACCOUNT,NOTES\n"Jan 05, 2026 10:11 AM",(-) Expense,250,Foods,Cash,Lunch\n"Jan 06, 2026 1:00 PM",(*) Transfer,500,,Cash -> Bank,'),
    ['2026-01-05 expense 250 Cash> BDT Food "Lunch"', '2026-01-06 transfer 500 Cash>Bank BDT  ""']);
  assert.deepEqual(lines('date,account,category,amount,currency,converted amount,currency,description\n13/02/2026,Cash,Taxi,-90,BDT,-90,BDT,home\n01/03/2026,Cash,Salary,45000,BDT,45000,BDT,'),
    ['2026-02-13 expense 90 Cash> BDT Transport "home"', '2026-03-01 income 45000 Cash> BDT Salary ""']);
  assert.deepEqual(lines('Statement of account\nDate;Details;Debit;Credit\n05-Jan-26;ATM;2.000,00;\n06-Jan-26;Pay;;30.000,00\nTotal;;2.000,00;30.000,00'),
    ['2026-01-05 expense 2000 > BDT Other "ATM"', '2026-01-06 income 30000 > BDT Other "Pay"']);
  assert.deepEqual(lines('Date\tAccount\tCategory\tSubcategory\tNote\tIncome/Expense\tAmount\n02/25/2026\tCash\tPets\tVet\tMiu\tExp.\t300'), ['2026-02-25 expense 300 Cash> BDT Pets "Miu · Vet"']);
  assert.equal(readEntries('name,age\nRafi,20'), null);
});

test('a day that could be either way round is asked', () => {
  const text = 'Date,Amount\n03/04/2026,10';
  assert.equal(readEntries(text).unsure.join(), '2026-04-03,2026-03-04');
  assert.deepEqual([readEntries(text).rows[0].date, readEntries(text, { dayFirst: false }).rows[0].date], ['2026-04-03', '2026-03-04']);
  assert.equal(readEntries('Date,Amount\n31/02/2026,10').skipped, 1);
});

test('what is added, and nothing twice', async () => {
  const cash = { id: 'a', name: 'Cash', currency: 'BDT', opening: 500 }, old = [{ id: 'x', account_id: 'a', kind: 'expense', amount: 100, category: 'Food', note: '', happened_on: '2026-03-01' }];
  const found = readEntries('Date,Type,Amount,Account,To,Category,Note\n2026-01-01,Expense,20,Cash,,Food,tea\n2026-01-01,Expense,20,Cash,,Food,tea\n2026-01-02,Transfer,50,Cash,City Bank,,\n2026-03-01,Expense,100,cash,,Food,\n2026-01-03,Income,70,City Bank,,Cat shop,');
  const plan = await planImport(found, { who: 'me', accounts: [cash], entries: old, mine: [], fallback: cash });
  assert.equal(plan.entries.length, 4); assert.equal(plan.already, 1); assert.equal(new Set(plan.entries.map((e) => e.id)).size, 4);
  assert.equal(plan.entries[0].id, '4e8c1b7a-40b9-b062-c547-76fbacfad42f', 'the same id as the phone gives');
  assert.deepEqual(plan.newAccounts.map((a) => [a.name, a.kind]), [['City Bank', 'bank']]);
  assert.deepEqual(plan.categories, [{ kind: 'income', name: 'Cat shop' }]);
  // what the account says now stays as it was; the new one holds what the file adds up to
  const all = [...old, ...plan.entries];
  assert.equal(balance(plan.kept[0], all), balance(cash, old)); assert.equal(balance(plan.newAccounts[0], all), 120);
  // renamed since: still the same account, and nothing twice
  const renamed = await planImport(found, { who: 'me', accounts: [...plan.kept, { ...plan.newAccounts[0], name: 'My bank' }], entries: all, mine: [], fallback: cash });
  assert.deepEqual([renamed.entries.length, renamed.newAccounts.length], [0, 0]);
  const dollars = { id: 'd', name: 'Cash', currency: 'USD', opening: 0 }, plain = 'Date,Amount,Account\n2026-01-01,5,Cash', said = 'Date,Amount,Account,Currency\n2026-01-01,5,Cash,PKR';
  const where = async (text, accounts) => { const p = await planImport(readEntries(text), { who: 'me', accounts, entries: [], mine: [], fallback: null }); return p.newAccounts.map((a) => a.name + a.currency).join() || p.entries[0].account_id; };
  assert.deepEqual([await where(plain, [dollars]), await where(said, [dollars]), await where('Date,Amount\n2026-01-01,5', [])], ['d', 'CashPKR', 'CashBDT']);
  const again = await planImport(found, { who: 'me', accounts: [...plan.kept, ...plan.newAccounts], entries: all, mine: [], fallback: cash });
  assert.deepEqual([again.entries.length, again.already, again.kept.length], [0, 5, 0]);
});

test("Porch's own table can be read back", () => {
  const csv = walletCsv([{ kind: 'transfer', amount: 12.5, happened_on: '2026-12-01', account_id: 'a', to_account_id: 'b', category: '', note: '=1+1, "tea"' }], { a: { name: 'Cash', currency: 'BDT' }, b: { name: 'bKash', currency: 'BDT' } });
  assert.deepEqual(lines(csv), ['2026-12-01 transfer 12.5 Cash>bKash BDT  "=1+1, "tea""']);
});
