import test from 'node:test';
import assert from 'node:assert/strict';
import { isNewPerson, usernamesFrom, welcomeSteps } from '../src/lib/welcome.js';

const now = Date.parse('2027-01-01T12:00:00Z');
const fresh = (made, more = [], days = 3) => { const me = { created_at: made }; return isNewPerson(me, [me, ...more], days, now); };

test('who is new', () => {
  assert.deepEqual(['2027-01-01T11:59:00+00:00', '2026-12-30T12:00:00+00:00', '2026-12-28T12:00:00+00:00', null].map((m) => fresh(m)), [true, true, false, false]);
  assert.equal(fresh('2026-12-30T12:00:00+00:00', [], 1), false);
  assert.equal(fresh('2027-01-01T11:00:00+00:00', [{}]), false);
  assert.equal(fresh('2027-01-01T11:00:00+00:00', [{ is_page: true }]), true);
});

test('what is shown', () => {
  assert.deepEqual(welcomeSteps(false, 0), ['picture', 'people']);
  assert.deepEqual(welcomeSteps(true, 2), ['people']);
  assert.deepEqual(welcomeSteps(true, 3), []);
});

test('usernames from a name', () => {
  assert.deepEqual(usernamesFrom('Nadia Rahman', 42), ['nadia.rahman', 'nadiarahman', 'nadia.rahman42', 'nadia42']);
  assert.deepEqual(usernamesFrom('  Zoë ', 42), ['zoe', 'zoe42']);
  assert.deepEqual(usernamesFrom('Mehedi Hasan Chowdhury Bijoy', 42), ['mehedi.hasan.chow', 'mehedihasanchowdh', 'mehedi.hasan.chow42', 'mehedi42']);
  assert.deepEqual(usernamesFrom('নাদিয়া', 42), []);
  assert.deepEqual(usernamesFrom('Robot', 42), ['robot42']);
});
