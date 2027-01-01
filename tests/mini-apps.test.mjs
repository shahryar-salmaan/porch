// The website's mini apps count the same as the Android app (their tests use the same examples).
import test from 'node:test';
import assert from 'node:assert/strict';
import { addMonths, clock, dayLabel, monthGrid } from '../src/lib/apps/dates.js';
import { birthdaysOn, happensOn, nextDue, noteEmpty, parseQuick, taskGroup, taskOrder, ticked } from '../src/lib/apps/planner.js';
import { balance, billAfter, billEntry, billsUntil, budgetLeft, calc, categoriesOf, debtLeft, goalEachMonth, nextTime, reportOf, walletCsv, withoutDebts, worthByMonth, entryMatches, monthSums, money, paceOf, parseMoney, shortMoney, spentByMonth, usuals, withOlderAccounts } from '../src/lib/apps/wallet.js';
import * as S from '../src/lib/apps/streaks.js';
import { CITIES, avoidTimes, currentWaqt, nextPrayer, timesOf, wallClock, waqts } from '../src/lib/apps/prayer.js';
import { changed, readAll } from '../src/lib/apps/rows.js';

const t = Object.assign((k, v) => `${k}${v ? ':' + v.n : ''}`, { lang: 'en', num: String });

test('dates', () => {
  assert.equal(addMonths('2026-12', 1), '2027-01');
  assert.equal(addMonths('2026-01', -1), '2025-12');
  const g = monthGrid('2026-12');
  assert.equal(g[0], '2026-11-29'); assert.equal(g.length, 35); assert.equal(g.at(-1), '2027-01-02');
  assert.equal(clock('00:05:00'), '12:05 AM'); assert.equal(clock('15:38'), '3:38 PM');
  assert.equal(dayLabel('2026-12-24', t, '2026-12-23'), 'ma_tomorrow');
  assert.equal(dayLabel('2026-12-29', t, '2026-12-23'), 'Tue');
  assert.equal(dayLabel('2027-01-12', t, '2026-12-23'), '12 Jan 2027');
});

test('events and tasks', () => {
  const e = { starts_on: '2026-12-23', repeat: 'weekly' };
  assert.ok(happensOn(e, '2026-12-30')); assert.ok(!happensOn(e, '2026-12-29')); assert.ok(!happensOn(e, '2026-12-16'));
  assert.ok(happensOn({ ...e, repeat: 'none', ends_on: '2026-12-25' }, '2026-12-24'));
  assert.ok(happensOn({ ...e, repeat: 'monthly' }, '2027-02-23')); assert.ok(happensOn({ ...e, repeat: 'yearly' }, '2028-12-23'));
  assert.deepEqual([null, '2026-12-22', '2026-12-23', '2026-12-24', '2026-12-29', '2026-12-30'].map((d) => taskGroup(d, '2026-12-23')),
    ['nodate', 'overdue', 'today', 'tomorrow', 'week', 'later']);
  assert.deepEqual([{ id: 1, priority: 0, due_on: 'x' }, { id: 2, priority: 2, due_on: 'x' }].sort(taskOrder).map((x) => x.id), [2, 1]);
  assert.equal(birthdaysOn([{ next_birthday: '2027-03-01' }], '2026-03-01').length, 1);
  assert.ok(noteEmpty({ title: ' ', body: '', checklist: [{ t: '', d: false }] }));
});

test('wallet', () => {
  const a = { id: 'a', opening: 100 }, entries = [
    { account_id: 'a', kind: 'expense', amount: 30.1, category: 'Food', happened_on: '2026-12-01' },
    { account_id: 'a', kind: 'income', amount: 50, category: 'Salary', happened_on: '2026-12-02' },
    { account_id: 'a', to_account_id: 'b', kind: 'transfer', amount: 20, category: '', happened_on: '2026-11-02' }];
  assert.equal(balance(a, entries), 99.9); assert.equal(balance({ id: 'b', opening: 0 }, entries), 20);
  const m = monthSums(entries, '2026-12');
  assert.deepEqual([m.spent, m.earned, m.byCategory], [30.1, 50, [['Food', 30.1]]]);
  assert.equal(money(1234.5), '1,234.50'); assert.equal(money(1234), '1,234');
  assert.equal(parseMoney('1,200.5'), 1200.5); assert.equal(parseMoney('-50'), -50); assert.equal(parseMoney('1.2.3'), null); assert.equal(parseMoney(''), null);
  const cats = categoriesOf('expense', [{ kind: 'expense', name: 'food', emoji: '🍕', hidden: true, budget: '500', position: 0 }, { kind: 'expense', name: 'Tea', emoji: '', position: 1 }], true);
  assert.equal(cats[0].emoji, '🍕'); assert.ok(cats[0].hidden); assert.equal(cats[0].budget, 500);
  assert.equal(cats.at(-1).name, 'Other'); assert.equal(cats.at(-2).name, 'Tea');
  assert.equal(withOlderAccounts([a], entries, 'Older account')[1].name, 'Older account');
});

test('quick add, repeats and working days (the Android app has the same examples)', () => {
  const wed = '2026-12-23', q = (s) => parseQuick(s, wed, '10:00');
  assert.deepEqual(q('Pay rent tomorrow 5pm !!'), { title: 'Pay rent', due: '2026-12-24', time: '17:00', priority: 2, repeat: 'none' });
  assert.deepEqual(q('Gym every Friday at 7:30 am'), { title: 'Gym', due: '2026-12-25', time: '07:30', priority: 0, repeat: 'weekly' });
  assert.equal(q('Call Ma 9am').due, '2026-12-24'); assert.equal(q('Meet next wednesday').due, '2026-12-30'); assert.equal(q('Medicine every day').repeat, 'daily');
  for (const s of ['Buy 12 eggs', 'Sun cream', 'Read chapter 5', 'Tomorrow', 'Send mon ami card']) assert.deepEqual(q(s), { title: s, due: null, time: null, priority: 0, repeat: 'none' });
  const next = (d, r) => nextDue(d, r, wed);
  assert.deepEqual([next('2026-12-23', 'daily'), next('2026-12-01', 'daily'), next('2026-12-21', 'weekly'), next('2026-12-26', 'weekly'), next('2026-12-31', 'monthly'), next('2026-12-24', 'weekdays'), next(wed, 'none')],
    ['2026-12-24', '2026-12-24', '2026-12-28', '2027-01-02', '2027-01-31', '2026-12-27', null]);
  const [done, again] = ticked({ id: 'a', title: 'Rent', due_on: wed, repeat: 'monthly', done: false, steps: [{ t: 'x', d: true }], created_at: 'c' }, wed, 'now', () => 'b');
  assert.ok(done.done && done.repeat === 'none'); assert.deepEqual(again, { id: 'b', title: 'Rent', due_on: '2027-01-23', repeat: 'monthly', done: false, steps: [{ t: 'x', d: false }] });
  const e = { starts_on: '2026-12-20', repeat: 'weekdays' };
  assert.deepEqual(['2026-12-24', '2026-12-25', '2026-12-26', '2026-12-27'].map((d) => happensOn(e, d)), [true, false, false, true]);
});

test('wallet: months, pace, usual entries and search', () => {
  const e = (amount, happened_on, note = '', kind = 'expense') => ({ account_id: 'a', kind, amount, category: 'Food', note, happened_on });
  const list = [e(30.1, '2026-12-01'), e(40, '2026-11-01'), e(500, '2026-11-28'), e(50, '2026-12-02', '', 'income')];
  assert.deepEqual(spentByMonth(list, '2026-12', 3), [['2026-10', 0], ['2026-11', 540], ['2026-12', 30.1]]);
  assert.deepEqual(paceOf(list, '2026-12-24'), [30.1, 40]);
  const tea = [e(10, '2026-12-01', 'Tea'), e(10, '2026-12-03', 'tea '), e(99, '2026-12-03')];
  assert.deepEqual(usuals(tea, 'expense', '2026-12-24', ['a']).map((x) => x.happened_on), ['2026-12-03']);
  assert.ok(entryMatches(tea[0], 'TEA', {}) && entryMatches(tea[0], '10', {}) && !entryMatches(tea[0], '9', {}));
  assert.deepEqual([950, 1200, 45000, 1300000].map(shortMoney), ['950', '1.2k', '45k', '1.3m']);
});

test('wallet: bills, debts, goals and reports (the Android app has the same examples)', () => {
  assert.deepEqual(['120+45*2', '(1,000−200)÷4', '-5+10', '.5×3'].map(calc), [210, 200, 5, 1.5]);
  assert.deepEqual(['', '12+', '1/0', '1.2.3', '5)', 'abc'].map(calc), [null, null, null, null, null, null]);
  assert.deepEqual([nextTime('2027-01-31', 'month', 31), nextTime('2027-02-28', 'month', 31), nextTime('2026-12-31', 'week'), nextTime('2026-11-30', 'quarter', 30), nextTime('2028-02-29', 'year', 29), nextTime('2027-01-01', 'none')],
    ['2027-02-28', '2027-03-31', '2027-01-07', '2027-02-28', '2029-02-28', null]);
  const id = '11112222-3333-4444-5555-666677778888';
  const rent = { id, kind: 'bill', name: 'Rent', amount: '9000', flow: 'expense', category: 'Rent', repeats: 'month', day: 31, next_on: '2026-12-31', saved: 0 };
  assert.deepEqual(billsUntil([rent, { ...rent, id: 'x', name: 'Gym', repeats: 'week', next_on: '2027-01-20' }], '2027-01-31').map(([p, d]) => p.name + d), ['Rent2026-12-31', 'Gym2027-01-20', 'Gym2027-01-27', 'Rent2027-01-31']);
  const paid = billEntry(rent, '2026-12-31', 'a');
  assert.deepEqual([paid.id, paid.amount, paid.plan_id, paid.category], ['11112222-3333-4444-5555-666620261231', 9000, id, 'Rent']);
  assert.equal(billAfter(rent).next_on, '2027-01-31'); assert.ok(billAfter({ ...rent, repeats: 'none' }).done);
  const e = (kind, amount, happened_on, plan_id = null, category = 'Food') => ({ account_id: 'a', kind, amount, category, note: '', happened_on, plan_id });
  const lent = { id: 'd', kind: 'lent', amount: 500, saved: 100 };
  const list = [e('expense', 500, '2026-12-01', 'd', 'Lent'), e('income', 150, '2026-12-05', 'd', 'Lent'), e('expense', 310, '2026-12-10'), e('expense', 200, '2026-11-10'), e('expense', 60, '2026-11-11', null, 'Fun'), e('income', 1000, '2026-12-02', null, 'Salary')];
  assert.equal(debtLeft(lent, list), 250); assert.equal(withoutDebts(list, [lent]).length, 4);
  const r = reportOf(withoutDebts(list, [lent]), '2026-12', '2026-12-31');
  assert.deepEqual([r.spent, r.earned, r.aDay, r.biggest.amount, r.changes], [310, 1000, 10, 310, [['Food', 310, 200], ['Fun', 0, 60]]]);
  assert.deepEqual(budgetLeft(3100, 1000, '2026-12-11'), [2100, 100]); assert.deepEqual(budgetLeft(100, 150, '2026-12-11'), [-50, 0]);
  assert.equal(goalEachMonth({ amount: 12000, next_on: '2027-06-01' }, 2000, '2026-12-31'), 1666.67); assert.equal(goalEachMonth({ amount: 5, next_on: '2027-06-01' }, 5, '2026-12-31'), null);
  const all = [...list, { ...e('transfer', 1220, '2026-12-20'), to_account_id: 'usd', to_amount: 10 }];
  assert.equal(balance({ id: 'usd', opening: 1 }, all), 11);
  assert.deepEqual(worthByMonth([{ id: 'a', opening: 2000 }], all, '2026-12', 3), [['2026-10', 2000], ['2026-11', 1740], ['2026-12', 860]]);
  assert.equal(walletCsv([{ ...e('expense', 12.5, '2026-12-01'), note: '=1+1, "tea"' }], { a: { name: 'Cash', currency: 'BDT' } }), '\uFEFFDate,Type,Amount,Currency,Account,To,Category,Note\r\n2026-12-01,Spent,12.50,BDT,Cash,,Food,"\'=1+1, ""tea"""\r\n');
});

test('streaks', () => {
  const day = 86400000, now = Date.parse('2026-12-23T12:00:00Z');
  const s = { id: 's', started_at: new Date(now - 10 * day).toISOString(), daily_cost: 100 };
  const logs = [{ streak_id: 's', kind: 'relapse', happened_at: new Date(now - 3 * day).toISOString() }, { streak_id: 'other', kind: 'relapse', happened_at: new Date(now).toISOString() }];
  assert.equal(S.current(s, logs, now), 3 * day); assert.equal(S.longest(s, logs, now), 7 * day); assert.equal(S.relapseCount(s, logs), 1);
  assert.equal(S.cleanDays(s, logs, '2026-12-23'), 10); assert.equal(S.saved(s, logs, now), 300);
  assert.equal(S.dayKind(s, logs, '2026-12-20', '2026-12-23'), 'relapse'); assert.equal(S.dayKind(s, logs, '2026-12-24', '2026-12-23'), 'future');
  assert.deepEqual([0, 6, 7, 365, 800].map(S.nextMilestone), [1, 7, 14, 730, 1095]); assert.deepEqual([0, 6, 400].map(S.previousMilestone), [0, 3, 365]);
  assert.equal(S.long(400 * day, t), 'ma_1year:1 ma_1month:1'); assert.equal(S.short(5 * 3600000, t), 'ma_nhour:5');
});

test('prayer times', () => {
  const dhaka = CITIES[0], at = (d, c = dhaka, sh) => timesOf(d, c, sh).map((m) => wallClock(m));
  const near = (got, want) => got.forEach((g, i) => assert.ok(Math.abs(Date.parse(`2026-01-01T${g}Z`) - Date.parse(`2026-01-01T${want[i]}Z`)) <= 180000, `${got} vs ${want}`));
  near(at('2026-12-22'), ['05:14', '06:37', '11:57', '15:39', '17:17', '18:38']); // the Android app's test
  const w = waqts('2026-12-23', dhaka);
  assert.equal(currentWaqt({ day: '2026-12-23', wall: w[2].start + 5 }, dhaka).name, 'Asr');
  assert.equal(currentWaqt({ day: '2026-12-23', wall: w[0].start - 60 }, dhaka).name, 'Isha');
  assert.equal(currentWaqt({ day: '2026-12-23', wall: w[0].end + 5 }, dhaka), null);
  assert.equal(nextPrayer({ day: '2026-12-23', wall: w[4].start + 5 }, dhaka).name, 'Fajr');
  assert.equal(avoidTimes('2026-12-23', dhaka)[2].end, w[3].start);
  assert.ok(timesOf('2026-12-23', dhaka, true)[3] < timesOf('2026-12-23', dhaka)[3]);
  // (the world list has its own tests in prayer.test.mjs)
  for (const c of CITIES) for (const d of ['2026-06-21', '2026-12-21']) waqts(d, c).forEach((x) => assert.ok(x.end >= x.start, `${c.name} ${d} ${x.name}`));
});

test('rows: only what changed is sent, and every page is read', async () => {
  const old = { id: 1, title: 'a', body: 'b', checklist: null, updated_at: 1 };
  assert.deepEqual(changed(old, { ...old, title: 'c', updated_at: 2 }, 'me'), { title: 'c' });
  assert.deepEqual(changed(old, { ...old, deleted: true }, 'me'), { deleted: true });
  assert.deepEqual(changed(null, { id: 1, title: 'x' }, 'me'), { title: 'x', profile_id: 'me' });
  const all = Array.from({ length: 2300 }, (_, i) => i);
  assert.equal((await readAll(async (a, b) => ({ data: all.slice(a, b + 1), error: null }))).length, 2300);
  await assert.rejects(readAll(async () => ({ data: null, error: new Error('x') })));
});

test('notes: arranged by hand, labels', async () => {
  const { placeOf, placeBetween, relabel } = await import('../src/lib/apps/planner.js');
  const n = (id, created_at, labels = []) => ({ id, created_at, position: null, labels });
  const old = n('old', '2026-12-01T00:00:00+00:00'), mid = n('mid', '2026-12-02T00:00:00+00:00'), fresh = n('new', '2026-12-03T00:00:00+00:00', ['Work', 'Home']);
  const order = (...x) => x.sort((a, b) => placeOf(b) - placeOf(a)).map((y) => y.id).join(' ');
  assert.equal(order(old, mid, fresh), 'new mid old');
  assert.equal(order({ ...old, position: placeBetween(fresh, mid) }, mid, fresh), 'new old mid');
  assert.equal(order({ ...old, position: placeBetween(undefined, fresh) }, mid, fresh), 'old new mid');
  assert.equal(order(old, mid, { ...fresh, position: placeBetween(old, undefined) }), 'mid old new');
  assert.deepEqual(relabel([old, fresh], 'Work', 'Home').map((x) => x.labels), [['Home']]);
  assert.deepEqual(relabel([old, fresh], 'Work', null).map((x) => x.labels), [['Home']]);
});

// the same examples in MiniLinksTest.kt
test('apps together: a note becomes a task, the Wallet stands in the Calendar', async () => {
  const { taskFrom } = await import('../src/lib/apps/planner.js');
  const { moneyDays } = await import('../src/lib/apps/wallet.js');
  const pick = (n) => { const x = taskFrom(n, 'i'); return x && [x.title, x.notes, x.steps?.map((s) => s.t) || null]; };
  assert.deepEqual(pick({ title: 'Trip', body: ' Pack\nBuy tickets ' }), ['Trip', 'Pack\nBuy tickets', null]);
  assert.deepEqual(pick({ title: '', body: 'Call Abbu\nabout Eid' }), ['Call Abbu', 'about Eid', null]);
  assert.deepEqual(pick({ title: 'Shopping', body: '', checklist: [{ t: 'Rice', d: true }, { t: ' ', d: false }, { t: 'Oil', d: false }] }), ['Shopping', '', ['Rice', 'Oil']]);
  assert.deepEqual(pick({ title: '', body: '', checklist: [{ t: 'Rice', d: false }, { t: 'Oil', d: false }] }), ['Rice', '', ['Oil']]);
  assert.equal(pick({ title: ' ', body: ' ' }), null);
  const p = (id, kind, next_on, x = {}) => ({ id, kind, name: id, next_on, repeats: 'none', day: null, done: false, deleted: false, ...x });
  const days = moneyDays([p('rent', 'bill', '2026-12-31', { repeats: 'month', day: 31 }), p('tanvir', 'lent', '2026-12-31'), p('phone', 'goal', '2026-12-31'), p('old', 'borrowed', '2026-12-31', { done: true })], '2027-02-28');
  assert.deepEqual(Object.entries(days).map(([d, l]) => `${d} ${l.map((x) => x.id)}`), ['2026-12-31 rent,tanvir', '2027-01-31 rent', '2027-02-28 rent']);
});

test('wallet: every built-in category has an icon, and all that can be chosen do', async () => {
  const { WALLET_ICONS, WALLET_PICKS } = await import('../src/lib/apps/walletIcons.js'), W = await import('../src/lib/apps/wallet.js');
  const has = (e) => WALLET_ICONS[e.replaceAll('\uFE0F', '')]?.length > 0;
  assert.deepEqual([...W.categoriesOf('expense', []), ...W.categoriesOf('income', [])].filter((c) => !has(c.emoji)).map((c) => c.name), []);
  assert.deepEqual([...WALLET_PICKS, '💳', '🎯', '🤝', '🫴', '✅'].filter((e) => !has(e)), []);
});

test('wallet: accounts, cards and the calendar (the Android app has the same examples)', async () => {
  const W = await import('../src/lib/apps/wallet.js');
  const e = (kind, amount, happened_on, category = 'Food', to_account_id = null) => ({ account_id: 'a', kind, amount, happened_on, category, to_account_id });
  const accounts = [{ id: 'a', kind: 'cash', currency: 'BDT', opening: 30 }, { id: 'v', kind: 'card', currency: 'BDT' }, { id: 'd', kind: 'card', currency: 'BDT' }, { id: 'u', kind: 'cash', currency: 'USD' }];
  assert.deepEqual(W.haveAndOwe(accounts, { a: 100, v: -40, d: 50.5, u: 9 }, 'BDT'), [150.5, 40]);
  assert.deepEqual([W.dueNext(20, '2026-12-20'), W.dueNext(15, '2026-12-20'), W.dueNext(31, '2027-02-03')], ['2026-12-20', '2027-01-15', '2027-02-28']);
  assert.equal(W.withBalance(accounts[0], 100, 200).opening, 130);
  // the last month with something in it, in all accounts or one
  const old = [{ account_id: 'a', happened_on: '2026-09-30' }, { account_id: 'b', to_account_id: 'c', happened_on: '2026-10-02' }, { account_id: 'a', happened_on: '2026-11-30', deleted: true }, { account_id: 'a', happened_on: '2027-01-01' }];
  assert.equal(W.monthBefore(old, '2027-01'), '2026-10');
  assert.equal(W.monthBefore(old, '2027-01', 'a'), '2026-09');
  assert.equal(W.monthBefore(old, '2027-01', 'c'), '2026-10');
  assert.equal(W.monthBefore(old, '2026-09'), null);
  const due = (day, ...paid) => W.cardsDue([{ id: 'v', name: 'Visa', kind: 'card', due_day: 31 }, { id: 'd', kind: 'card', due_day: 31 }, { id: 'n', kind: 'card' }], { v: -40, n: -5 }, paid.map((d) => e('transfer', 5, d, '', 'v')), day).map((p) => [p.next_on, p.amount]);
  assert.deepEqual([due('2026-12-20'), due('2026-12-20', '2026-12-05'), due('2026-12-20', '2026-11-30'), due('2027-02-01', '2027-01-30')], [[['2026-12-31', 40]], [['2027-01-31', 40]], [['2026-12-31', 40]], [['2027-02-28', 40]]]);
  const list = [e('expense', 30, '2026-12-02'), e('expense', 5.5, '2026-12-02', 'Rent'), e('income', 90, '2026-12-02', 'Salary'), e('transfer', 7, '2026-12-03', '', 'b'), e('expense', 1, '2026-11-30', 'Rent'), e('expense', 2, '2026-08-01', 'Fun')];
  assert.deepEqual(W.dayTotals(list, '2026-12'), { 2: [90, 35.5] });
  assert.deepEqual(W.usedFirst(['Food', 'Transport', 'Rent', 'Fun'], list, 'expense', '2026-12-20'), ['Rent', 'Food', 'Transport', 'Fun']);
  assert.deepEqual(W.sharesOf([['a', 9], ['b', 8], ['c', 7], ['d', 6], ['e', 5], ['f', 3], ['g', 2]]), [['a', 9], ['b', 8], ['c', 7], ['d', 6], ['e', 5], ['', 5]]);
  const move = e('transfer', 500, '2026-12-20', '', 'b');
  assert.deepEqual(W.feeEntry(move, 9.25, 'f', 'bKash'), { id: 'f', account_id: 'a', kind: 'expense', amount: 9.25, to_account_id: null, category: 'Fees', note: 'Moved to bKash', happened_on: '2026-12-20' });
  assert.equal(W.feeEntry(move, 0, 'f', 'x'), null); assert.equal(W.feeEntry(e('expense', 5, '2026-12-20'), 9, 'f', 'x'), null);
  assert.equal(W.accountColor({ kind: 'mobile', color: '' }), '#C2185B'); assert.equal(W.accountColor({ kind: 'mobile', color: '#0B7285' }), '#0B7285');
  assert.deepEqual(['Food', ' fees', 'Pets'].map(W.categoryColor), ['#E8743B', '#7A8594', '#E8743B']);
});

test('notes to tap, and the sign of a bank that was left as "Cash" (the same examples as WalletTest.kt)', async () => {
  const W = await import('../src/lib/apps/wallet.js');
  const { lookKind } = await import('../src/lib/apps/walletImport.js');
  const e = (note, category = 'Food', on = '2026-12-01') => ({ kind: 'expense', category, note, happened_on: on });
  const list = [e('Lunch'), e('Tea'), e('tea ', 'Food', '2026-12-03'), e('Bus', 'Transport'), e('Old', 'Food', '2026-01-01')];
  assert.deepEqual(W.noteIdeas(list, 'expense', 'Food', '', '2026-12-24'), ['Tea', 'Lunch']);
  assert.deepEqual(W.noteIdeas(list, 'expense', '', 'lu', '2026-12-24'), ['Lunch']);
  assert.deepEqual(W.noteIdeas(list, 'expense', '', 'bus', '2026-12-24'), []);
  const kind = (name, k) => lookKind({ name, kind: k });
  assert.deepEqual([kind('City Bank', 'cash'), kind('Pocket', 'cash'), kind('bKash', 'other'), kind('City Bank', 'savings')], ['bank', 'cash', 'mobile', 'savings']);
});
