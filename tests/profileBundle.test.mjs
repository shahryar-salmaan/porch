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
