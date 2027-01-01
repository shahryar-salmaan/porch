import test from 'node:test';
import assert from 'node:assert/strict';
import { loadProfileBundle } from '../src/lib/profileBundle.js';

test('one request returns main profile, managed pages and selection', async () => {
  let calls = 0;
  const owned = [{ is_main: true, profile: { id: 'a' } }];
  const pages = [{ role: 'admin', page: { id: 'b' } }];
  const db = { rpc(name, args) {
    calls++;
    assert.equal(name, 'my_profile_bundle');
    assert.deepEqual(args, { p_account: 'me' });
    return { data: { owned, pages, active: 'b' } };
  } };
  assert.deepEqual(await loadProfileBundle(db, 'me'), { owned, pages, settings: { active_profile: 'b' } });
  assert.equal(calls, 1);
});

test('permission, transport and malformed responses do not fan out', async () => {
  for (const response of [{error:{code:'42501'}}, {error:{code:'57014'}}, {data:null}]) {
    assert.ok((await loadProfileBundle({rpc: () => response}, 'me')).error);
  }
});

test('legacy servers and read-only views use the previous reads', async () => {
  for (const view of [true, false]) {
    let probes = 0;
    const tables = [];
    const db = {
      rpc() { probes++; return {error:{code:'PGRST202'}}; },
      from(table) {
        tables.push(table);
        return { select: () => ({ eq: (field, id) => {
          assert.equal(field, 'owner_id'); assert.equal(id, 'me');
          return { data: [], maybeSingle: () => ({data:null}) };
        } }) };
      },
    };
    const result = await loadProfileBundle(db,'me',view);
    assert.equal(probes, view ? 0 : 1);
    assert.equal(result.settings, null);
    assert.deepEqual(tables, ['profile_owners','account_settings','page_admins']);
  }
});

test('your profiles are remembered per account, and forgotten on sign-out', async () => {
  const { forgetMe, rememberMe, rememberedMe, whoAmI } = await import('../src/lib/profileBundle.js');
  const store = Object.create({
    getItem(k) { return Object.hasOwn(this, k) ? this[k] : null; }, setItem(k, v) { this[k] = v; }, removeItem(k) { delete this[k]; },
  });
  const p = (id, created_at) => ({ id, created_at });
  const answer = { owned: [{ is_main: false, profile: p('b', '2026-01-02') }, { is_main: true, profile: p('a', '2026-01-03') }, { profile: null }],
    settings: { active_profile: 'b' }, pages: [{ role: 'admin', page: p('pg', '2026-01-01') }] };
  const now = whoAmI(answer);
  assert.deepEqual(now.list.map((x) => x.id), ['a', 'b', 'pg']);
  assert.equal(now.active, 'b');
  assert.equal(whoAmI({ ...answer, settings: null }).active, 'a');
  assert.equal(whoAmI({ owned: [], pages: [] }), null);
  rememberMe('one', now, store); store.setItem('porch-other', 'stays');
  assert.deepEqual(rememberedMe('one', store), now);
  assert.equal(rememberedMe('two', store), null);          // never another account's
  store.setItem('porch:me:two', '{"list":[],"active":"x"}');
  assert.equal(rememberedMe('two', store), null);
  forgetMe(store);
  assert.equal(rememberedMe('one', store), null);
  assert.equal(store.getItem('porch-other'), 'stays');
});
