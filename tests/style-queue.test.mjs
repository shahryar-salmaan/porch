import test from 'node:test';
import assert from 'node:assert/strict';
import { styleQueue } from '../src/lib/styleQueue.js';

test('a late refresh cannot undo a newer selection, even after the write finishes', async () => {
  const queue = styleQueue();
  const old = queue.beginRead();
  await queue.save(async () => ({}), assert.fail, assert.fail);
  assert.equal(old(), false);
  const first = queue.beginRead();
  const last = queue.beginRead();
  assert.equal(first(), false);
  assert.equal(last(), true);
});

test('a failed frame and a rejected name save do not swallow the next tap', async () => {
  const queue = styleQueue();
  const events = [];
  const failed = e => events.push(e.message);
  const reload = () => events.push('refresh');
  queue.save(async () => ({ error: Error('frame') }), failed, reload);
  queue.save(async () => { throw Error('name'); }, failed, reload);
  await queue.save(async () => { events.push('effect'); return {}; }, failed, reload);
  assert.deepEqual(events, ['frame', 'name', 'effect', 'refresh']);
});

test('a new save can run during recovery and supersedes its result', async () => {
  const queue = styleQueue();
  let valid;
  await queue.save(async () => ({ error: Error('lost') }), () => {}, () => { valid = queue.beginRead(); });
  assert.equal(valid(), true);
  await queue.save(async () => ({}), assert.fail, assert.fail);
  assert.equal(valid(), false);
});
