// The website's mini apps count the same as the Android app (their tests use the same examples).
import test from 'node:test';
import assert from 'node:assert/strict';
import { addMonths, clock, dayLabel, monthGrid } from '../src/lib/apps/dates.js';
import { birthdaysOn, happensOn, noteEmpty, taskGroup, taskOrder } from '../src/lib/apps/planner.js';
import { balance, categoriesOf, monthSums, money, parseMoney, withOlderAccounts } from '../src/lib/apps/wallet.js';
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
