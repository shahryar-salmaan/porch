import test from 'node:test';
import assert from 'node:assert/strict';
import { startSearch } from '../src/lib/apps/quickSearch.js';
import { coinsOpen } from '../src/lib/apps/games.js';

test('a stale or empty proposal never blocks a started game', () => {
  const g = { status:'playing', coins_state:'asked', coins:5, moves:0 };
  assert.ok(coinsOpen(g));
  for (const change of [{ moves:1 }, { rolled:2 }, { last_roll:1 }, { coins:0 },
    { status:'won' }, { coins_state:'on' }]) assert.equal(coinsOpen({ ...g, ...change }), false);
});

async function setup(t, overrides = {}) {
  const timers = t.mock.timers;
  timers.enable({ apis:['Date','setTimeout'], now:1_200_000 });
  const calls = [];
  const search = startSearch({
    began:Date.now(),
    find:async () => 'new',
    stop:async () => { calls.push('stop'); return 'new'; },
    leave:async id => calls.push('leave ' + id),
    close:reason => calls.push(reason),
    offer:id => calls.push('offer ' + id),
    hidden:() => false,
    error:assert.fail,
    ...overrides,
  });
  t.after(search.dispose);
  timers.tick(0);
  await Promise.resolve();
  return { search, calls, timers };
}

test('Close leaves an unopened offer once, Play and direct navigation keep it', async t => {
  for (const action of ['stop','play','navigate']) await t.test(action, async t => {
    const { search, calls, timers } = await setup(t);
    if (action === 'navigate') search.opened('new');
    else await search.finish(action);
    timers.tick(50_000);
    assert.deepEqual(calls.filter(x => x.startsWith('leave')), action === 'stop' ? ['leave new'] : []);
  });
});

test('Stop handles a match found while game_find_stop was in flight', async t => {
  const { search, calls } = await setup(t, { find:async () => null });
  await search.finish('stop');
  assert.ok(calls.includes('leave new'));
});

test('hiding and stopping share one queue removal and protect opened games', async t => {
  let hidden = false;
  const { search, calls } = await setup(t, { find:async () => null, hidden:() => hidden });
  hidden = true;
  search.opened('new');
  await Promise.all([search.visibility(), search.finish('stop')]);
  assert.deepEqual(calls, ['stop','stop']); // RPC, then UI close reason
});

test('the final offer gets 40 seconds, even one second before timeout', async t => {
  const { calls, timers } = await setup(t, { began:1000 });
  timers.tick(39_999);
  assert.deepEqual(calls, ['offer new']);
  timers.tick(1);
  assert.deepEqual(calls, ['offer new','stop','timeout','leave new']);
});

test('timeout without an offer cleans up a last-second match', async t => {
  const { calls, timers } = await setup(t, { began:1000, find:async () => null });
  timers.tick(1000);
  await new Promise(resolve => setImmediate(resolve));
  assert.deepEqual(calls, ['stop','timeout','leave new']);
});

test('a late find response after stop cannot reopen the offer', async t => {
  let resolve;
  const { search, calls } = await setup(t, { find:() => new Promise(ok => { resolve = ok; }) });
  await search.finish('stop');
  resolve('new');
  await Promise.resolve();
  assert.deepEqual(calls, ['stop','stop','leave new']);
});

test('expired offers release once and restart with a fresh search', async t => {
  const fresh = [];
  const { timers, calls } = await setup(t, { find:async first => {
    fresh.push(first);
    return fresh.length === 1 ? 'first' : null;
  } });
  timers.tick(40_000);
  await new Promise(resolve => setImmediate(resolve));
  timers.tick(1);
  assert.deepEqual(fresh, [true,true]);
  assert.deepEqual(calls.filter(x => x.startsWith('leave')), ['leave first']);
});
