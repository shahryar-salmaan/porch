import test from 'node:test';
import assert from 'node:assert/strict';
import { historyKey, readHistory, saveHistory, searchPager } from '../src/lib/searchState.js';

function storage(t) {
  const old = Object.getOwnPropertyDescriptor(globalThis, 'localStorage');
  const map = new Map();
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, value: {
    getItem: k => map.get(k), setItem: (k,v) => map.set(k,v), removeItem: k => map.delete(k),
  } });
  t.after(() => {
    if (old) Object.defineProperty(globalThis, 'localStorage', old);
    else delete globalThis.localStorage;
  });
  return map;
}

test('profiles never inherit shared searches or clear another profile’s list', t => {
  const map = storage(t);
  map.set('porch.searchHistory', '["old"]');
  const a = historyKey('a', false), b = historyKey('b', false);
  assert.deepEqual(readHistory(a), []);
  saveHistory(a, ['alpha']);
  assert.deepEqual(readHistory(b), []);
  saveHistory(b, ['beta']);
  saveHistory(a, []);
  assert.deepEqual(readHistory(b), ['beta']);
  assert.equal(map.has(a), false);
});

test('viewing another profile never reads or writes search history', t => {
  const map = storage(t);
  saveHistory(historyKey('a'), ['private']);
  for (const key of [historyKey('a', true), historyKey(null)]) {
    assert.deepEqual(readHistory(key), []);
    assert.deepEqual(saveHistory(key, ['ignored']), []);
  }
  assert.equal(map.size, 1);
  assert.deepEqual(readHistory(historyKey('a')), ['private']);
});

test('malformed history and denied storage do not break search', t => {
  const map = storage(t);
  map.set('key', '["abc", 4, "abc", null, ""]');
  assert.deepEqual(readHistory('key'), ['abc']);
  map.set('key', '{');
  assert.deepEqual(readHistory('key'), []);
  Object.defineProperty(globalThis, 'localStorage', { configurable: true, get() { throw Error('denied'); } });
  assert.deepEqual(readHistory('key'), []);
  assert.equal(saveHistory('key', Array.from({ length: 15 }, (_, i) => String(i))).length, 10);
});

const post = id => ({ kind: 'post', id });
test('a cancelled second page cannot replace newer results even if the transport ignores abort', async () => {
  const delayed = Promise.withResolvers();
  let view, signal;
  const show = page => { view = page; };
  const old = searchPager((offset, limit, s) => {
    signal = s;
    return offset ? delayed.promise : { data: [post(1)] };
  }, show, 1);
  await old.load();
  const loading = old.load();
  old.cancel();
  assert.ok(signal.aborted);
  await searchPager(() => ({ data: [post(9)] }), show).load();
  delayed.resolve({ data: [post(2)] });
  await loading;
  assert.deepEqual(view.rows, [post(9)]);
});

test('overlaps advance by raw page size and keep different kinds with the same ID', async () => {
  const pages = [[post(1),post(2)], [post(2),post(3)], [{ kind:'person', id:3 }]];
  const offsets = [];
  let view;
  const pager = searchPager(offset => { offsets.push(offset); return { data: pages.shift() }; }, p => { view = p; }, 2);
  for (let i=0; i<4; i++) await pager.load();
  assert.deepEqual(offsets, [0,2,4]);
  assert.deepEqual(view.rows, [post(1),post(2),post(3),{ kind:'person', id:3 }]);
  assert.equal(view.more, false);
});

test('failure preserves results, retry uses same offset, repeated clicks do not queue extra loads', async () => {
  const offsets = [];
  let view;
  const pager = searchPager(async offset => {
    offsets.push(offset);
    if (offsets.length === 2) throw Error('offline');
    return { data: [post(offset)] };
  }, p => { view = p; }, 1);
  await pager.load();
  await Promise.all([pager.load(), pager.load()]);
  assert.equal(view.busy, false);
  assert.equal(view.error.message, 'offline');
  assert.deepEqual(view.rows, [post(0)]);
  await pager.load();
  assert.deepEqual(offsets, [0,1,1]);
  assert.deepEqual(view.rows, [post(0),post(1)]);
});
