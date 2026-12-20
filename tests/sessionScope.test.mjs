import { test } from 'node:test';
import assert from 'node:assert/strict';
import { setTimeout as wait } from 'node:timers/promises';
import { AuthRetryableFetchError } from '@supabase/supabase-js';
import { notificationRoute, profileScope, stillActive, watchSession } from '../src/lib/sessionScope.js';

for (const [from, to] of [['personal', 'page'], ['page', 'personal']]) {
  test(`${from} to ${to}: pending work cannot populate the next view`, async () => {
    const old = profileScope();
    const first = old.begin();
    const second = old.begin();
    assert.equal(first(), false);
    assert.ok(old.accept(from));
    assert.equal(old.accept(to), false);
    const reply = Promise.withResolvers();
    const preview = stillActive({ rpc: () => reply.promise }, from, () => !old.closed);
    assert.equal(old.close(), true);
    assert.equal(old.close(), false);
    assert.equal(second(), false);
    reply.resolve({ data: from });
    assert.equal(await preview, false);
    const next = profileScope();
    assert.ok(next.accept(to));
    const link = '#/notice/' + from + '/' + encodeURIComponent('#/c/123');
    assert.equal(notificationRoute(link, to), '#/');
    assert.equal(notificationRoute(link, from), '#/c/123');
    assert.equal(notificationRoute('#/notice/' + to + '/%XX', to), '#/');
    assert.equal(await stillActive({ rpc: async () => ({ data: to }) }, from, () => true), false);
    assert.equal(await stillActive({ rpc: async () => ({ data: to }) }, to, () => true), true);
  });
}

test('missing or unavailable active identity suppresses previews', async () => {
  assert.equal(profileScope().accept(null), false);
  for (const rpc of [async () => ({ error: {} }), async () => { throw Error(); }]) {
    assert.equal(await stillActive({ rpc }, 'personal', () => true), false);
  }
});

function setup(getSession) {
  let emit;
  const seen = [];
  const stop = watchSession({
    getSession,
    onAuthStateChange(fn) {
      emit = fn;
      return { data: { subscription: { unsubscribe() {} } } };
    },
  }, (session) => seen.push(session), () => seen.push('offline'));
  emit('INITIAL_SESSION', null);
  return { emit, stop, seen };
}

test('retryable refresh shows reconnect state until Supabase recovers', async () => {
  const { emit, stop, seen } = setup(async () => ({ error: new AuthRetryableFetchError('offline', 0) }));
  await wait(5);
  assert.deepEqual(seen, ['offline']);
  emit('TOKEN_REFRESHED', 'new');
  assert.deepEqual(seen, ['offline', 'new']);
  stop();
});

test('late initial refresh cannot restore a revoked session or replace a new account', async () => {
  for (const event of ['SIGNED_OUT', 'SIGNED_IN']) {
    const pending = Promise.withResolvers();
    const { emit, stop, seen } = setup(() => pending.promise);
    await wait(5);
    const next = event === 'SIGNED_OUT' ? null : 'new';
    emit(event, next);
    pending.resolve({ data: { session: 'stale' } });
    await pending.promise;
    assert.deepEqual(seen, [next]);
    stop();
  }
});

test('confirmed invalid refresh and ordinary signed-out startup show sign-in', async () => {
  for (const result of [{ error: { code: 'session_not_found' } }, { data: { session: null } }]) {
    const { stop, seen } = setup(async () => result);
    await wait(5);
    assert.deepEqual(seen, [null]);
    stop();
  }
});
