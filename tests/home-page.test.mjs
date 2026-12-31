import test from 'node:test';
import assert from 'node:assert/strict';
import { callName, greeting, homeChats, homeToday } from '../src/lib/homePage.js';

// The same examples in HomePageTest.kt.
test('Home: hello', () => {
  assert.deepEqual([3, 4, 12, 17].map(greeting), ['home_evening', 'home_morning', 'home_afternoon', 'home_evening']);
  assert.deepEqual(['Salma Khatun', 'Md. Rahim', ' Nadia '].map(callName), ['Salma', 'Md. Rahim', 'Nadia']);
});

test('Home: chats with something new, without muted ones and requests', () => {
  const now = Date.parse('2026-12-31T12:00:00Z');
  const c = (id, unread, last_message_at, muted_until = null, request_state = 'open') => ({ id, unread, last_message_at, muted_until, request_state });
  const h = homeChats([c('a', 1, '2026-12-31T01'), c('b', 2, '2026-12-31T05'), c('c', 9, '2026-12-31T06', '2027-01-01T00:00:00+00:00'), c('d', 1, '2026-12-31T07', null, 'pending'),
    c('e', 1, '2026-12-31T03', '2026-12-30T00:00:00+00:00'), c('f', 1, '2026-12-31T02')], now);
  assert.deepEqual([h.news.map((x) => x.id).join(' '), h.more, h.recent], ['b e f', 1, []]);
  assert.deepEqual(homeChats([c('x', 0, '2026-12-30'), c('y', 0, '2026-12-31'), c('z', 0, null)], now).recent.map((x) => x.id), ['y', 'x']);
});

test('Home: the day in numbers', () => {
  const day = (tasks, late, events, bills) => homeToday(tasks, late, events, '15:00', bills).map(([app, key, x]) => [app, key, x.at || x.late || x.n].join(' '));
  assert.deepEqual(day(0, 0, [], 0), []);
  assert.deepEqual(day(1, 0, ['20:00:00'], 1), ['tasks home_task_today 1', 'calendar home_event_at 20:00', 'wallet home_bill 1']);
  assert.deepEqual(day(3, 1, [null, '09:00', '20:00'], 2), ['tasks home_tasks_some 1', 'calendar home_events_at 20:00', 'wallet home_bills 2']);
  assert.deepEqual(day(2, 2, ['09:00'], 0), ['tasks home_tasks_late 2', 'calendar home_event 1']);
});
