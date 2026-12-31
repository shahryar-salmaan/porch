import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';

// Run the real batching code against a controlled network, without mounting the app.
const source = fs.readFileSync(new URL('../src/lib/looks.js', import.meta.url), 'utf8')
  .replace(/^import .*$/gm, '');
function batch(read) {
  const db = { from: table => ({ select: () => ({ in: (_, ids) => read(table, ids) }) }) };
  return new Function('supabase', 'setTimeout', 'useSyncExternalStore', 'useEffect',
    source.replace(/^export /gm, '') + '\nreturn { want, flush, setLook, useWorn };'
  )(db, () => 1, (_, snapshot) => snapshot(), () => {});
}

test('a change before batching skips that lookup and preserves other profiles', async () => {
  const calls = [];
  const cache = batch((table, ids) => {
    calls.push([table, ids]);
    return { data: table === 'profile_looks' ? [{ profile_id: 'b', wears: { frame: 'ice' } }] : [{ id: 'ice' }] };
  });
  cache.want('a');
  cache.want('b');
  cache.setLook('a', { frame: 'gold' }, [{ id: 'gold' }]);
  await cache.flush();
  assert.deepEqual(calls, [['profile_looks', ['b']], ['shop_items', ['ice']]]);
  assert.equal(cache.useWorn('a', 'frame').id, 'gold');
  assert.equal(cache.useWorn('b', 'frame').id, 'ice');
});

test('an empty stale response cannot erase a new selection', async () => {
  const { promise, resolve } = Promise.withResolvers();
  const cache = batch(() => promise);
  cache.want('a');
  const load = cache.flush();
  cache.setLook('a', { frame: 'new' }, [{ id: 'new' }]);
  resolve({ data: [] });
  await load;
  assert.equal(cache.useWorn('a', 'frame').id, 'new');
});

test('taking off an effect while the old artwork loads keeps it off', async () => {
  const art = Promise.withResolvers();
  const started = Promise.withResolvers();
  const cache = batch(table => {
    if (table === 'profile_looks') return { data: [{ profile_id: 'a', wears: { effect: 'rain' } }] };
    started.resolve();
    return art.promise;
  });
  cache.want('a');
  const load = cache.flush();
  await started.promise;
  cache.setLook('a', {});
  art.resolve({ data: [{ id: 'rain' }] });
  await load;
  assert.equal(cache.useWorn('a', 'effect'), null);
});
