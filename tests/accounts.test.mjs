import assert from 'node:assert/strict';
import { test } from 'node:test';
import { expectLink, keepBeforeLink, makeAccounts } from '../src/lib/accounts.js';

const me = { display_name: 'Salma', username: 'salma', avatar_url: null };
const session = (id, n = 1) => ({ access_token: `a-${id}-${n}`, refresh_token: `r-${id}-${n}`, expires_at: 9, user: { id } });
const memory = () => { const m = new Map(); return { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k) }; };

// A pretend sign-in server: every key works once, like the real one.
function world({ current = 'one', refuse = null } = {}) {
  const store = memory(); let now = current ? session(current) : null; let n = 1;
  const spent = new Set(); const log = [];
  const main = { auth: {
    getSession: async () => ({ data: { session: now } }),
    setSession: async (s) => { log.push(`now ${s.refresh_token}`); now = { ...s, user: { id: s.refresh_token.split('-')[1] } }; return { error: null }; },
  } };
  const beside = () => ({ auth: {
    signInWithPassword: async ({ email, password }) => (password === 'right' ? { data: { session: session(email.split('@')[0]) }, error: null } : { data: {}, error: new Error('Invalid login credentials') }),
    refreshSession: async ({ refresh_token: r }) => {
      if (refuse) return { data: {}, error: refuse };
      if (spent.has(r)) return { data: {}, error: Object.assign(new Error('gone'), { status: 400 }) };
      spent.add(r); n += 1; return { data: { session: session(r.split('-')[1], n) }, error: null };
    },
    signOut: async () => { log.push('signed out beside'); },
  } });
  const accounts = makeAccounts({ store, main, beside });
  return { accounts, store, log, spent, who: () => now?.user.id, out: () => { now = null; } };
}

test('adding keeps the account in use, and you can go back and forth', async () => {
  const w = world();
  await w.accounts.add('two@x', 'right', me);
  assert.equal(w.who(), 'two');
  assert.deepEqual(w.accounts.others('two').map((a) => [a.id, a.username]), [['one', 'salma']]);
  for (const [to, from] of [['one', 'two'], ['two', 'one'], ['one', 'two']]) {
    await w.accounts.use(to, { username: from });
    assert.equal(w.who(), to);
    assert.deepEqual(w.accounts.others(to).map((a) => a.id), [from]);
  }
});

test('a wrong password or the same account changes nothing', async () => {
  const w = world();
  await assert.rejects(w.accounts.add('two@x', 'wrong', me));
  await assert.rejects(w.accounts.add('one@x', 'right', me), { code: 'account_same' });
  assert.equal(w.who(), 'one'); assert.deepEqual(w.accounts.others('one'), []);
});

test('if yours cannot be saved first, nothing is replaced', async () => {
  const w = world(); w.store.setItem = () => { throw new Error('full'); };
  await assert.rejects(w.accounts.add('two@x', 'right', me));
  assert.equal(w.who(), 'one');
});

test('if yours cannot be read just now, nothing is replaced', async () => {
  const w = world();
  await w.accounts.add('two@x', 'right', me); w.out();
  await assert.rejects(w.accounts.use('one', { username: 'two' }), { code: 'account_not_kept' });
  assert.equal(w.who(), undefined); assert.equal(w.accounts.others('two').length, 1);
});

test('an ended sign-in is taken off the list; a bad connection keeps it', async () => {
  const w = world();
  await w.accounts.add('two@x', 'right', me);
  w.spent.add('r-one-1');
  await assert.rejects(w.accounts.use('one', me), { code: 'account_expired' });
  assert.equal(w.who(), 'two'); assert.deepEqual(w.accounts.others('two'), []);
  for (const refuse of [new Error('Failed to fetch'), Object.assign(new Error('busy'), { status: 503 }), Object.assign(new Error('slow down'), { status: 429 })]) {
    const o = world({ refuse });
    await o.accounts.add('two@x', 'right', me);
    await assert.rejects(o.accounts.use('one', me), refuse);
    assert.equal(o.accounts.others('two').length, 1);
  }
});

test('signed out, a saved account can still be continued; removing signs it out', async () => {
  const w = world();
  await w.accounts.add('two@x', 'right', me);
  w.out();
  await w.accounts.use('one', null);
  assert.equal(w.who(), 'one'); assert.deepEqual(w.accounts.others('one'), []);
  const o = world();
  await o.accounts.add('two@x', 'right', me);
  await o.accounts.forget('one');
  assert.deepEqual(o.accounts.others(null), []); assert.ok(o.log.includes('signed out beside')); assert.equal(o.who(), 'two');
});

test('confirming a new account from its email keeps the one in use', () => {
  const store = memory();
  store.setItem('key', JSON.stringify(session('one')));
  keepBeforeLink(store, '#access_token=x', 'key');              // no account was being added: untouched
  assert.equal(store.getItem('porch.accounts'), null);
  expectLink(store, 'one', me);
  keepBeforeLink(store, '#/settings', 'key');                    // an ordinary page
  assert.equal(store.getItem('porch.accounts'), null);
  keepBeforeLink(store, '#access_token=x&type=signup', 'key');
  assert.equal(JSON.parse(store.getItem('porch.accounts'))[0].username, 'salma');
  assert.equal(store.getItem('porch.accounts.link'), null);
});
