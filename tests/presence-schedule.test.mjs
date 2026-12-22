import test from 'node:test';
import assert from 'node:assert/strict';
import { watchPresenceVisibility } from '../src/lib/presenceSchedule.js';

function setup(hidden = false, publish) {
  const timers = new Map();
  const events = [];
  const doc = { hidden, addEventListener(_, f) { this.changed = f; }, removeEventListener() { this.changed = null; } };
  const schedule = watchPresenceVisibility({
    doc, publish: publish || (away => events.push(away ? 'away' : 'online')),
    read: () => events.push('read'),
    every: (f, interval) => { timers.set(interval, f); return interval; },
    clear: (interval) => timers.delete(interval),
  });
  return { schedule, events, doc, timers, setHidden(value) { doc.hidden = value; doc.changed?.(); } };
}
const settle = async () => { await Promise.resolve(); await Promise.resolve(); };

test('hidden tabs publish away once, then stop both network timers', async () => {
  const f = setup();
  assert.deepEqual(f.events, ['online', 'read']);
  await settle();
  f.setHidden(true);
  await settle();
  f.timers.get(25000)();
  f.timers.get(60000)();
  f.schedule.refresh();
  assert.deepEqual(f.events, ['online', 'read', 'away']);
  f.setHidden(false);
  assert.deepEqual(f.events, ['online', 'read', 'away', 'online', 'read']);
  f.schedule.stop();
  assert.equal(f.timers.size, 0);
});

test('a tab opened behind another tab stays silent until shown', () => {
  const f = setup(true);
  f.timers.get(25000)();
  f.timers.get(60000)();
  assert.deepEqual(f.events, []);
  f.setHidden(false);
  assert.deepEqual(f.events, ['online', 'read']);
});

test('rapid visibility changes cannot overwrite a newer status with an older write', async () => {
  const events = [];
  const pending = [];
  const f = setup(false, (hidden) => new Promise(resolve => { events.push(hidden); pending.push(resolve); }));
  f.setHidden(true);
  f.setHidden(false);
  f.setHidden(true);
  assert.deepEqual(events, [false]);
  pending.shift()();
  await settle();
  assert.deepEqual(events, [false, true]);
  f.setHidden(false);
  f.schedule.stop();
  pending.shift()();
  await settle();
  assert.deepEqual(events, [false, true]);
});
