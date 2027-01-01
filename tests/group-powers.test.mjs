import test from 'node:test';
import assert from 'node:assert/strict';
import { groupPowers, leaveWords } from '../src/lib/groupPowers.js';

// The same examples as GroupPowersTest.kt
const m = (id, role, creator = false, is_bot = false) => ({ role, creator, profile: { id, is_bot } });
const [nadia, rafi, mitu, tania, helper] = [m('nadia', 'admin', true), m('rafi', 'admin'), m('mitu', 'admin'), m('tania', 'member'), m('helper', 'admin', false, true)];
const all = [nadia, rafi, mitu, tania, helper];

test('the creator', () => {
  assert.deepEqual(groupPowers('nadia', rafi, all), ['takeAdmin', 'makeCreator', 'remove']);
  assert.deepEqual(groupPowers('nadia', tania, all), ['makeAdmin', 'makeCreator', 'remove']);
  assert.deepEqual(groupPowers('nadia', helper, all), ['takeAdmin', 'remove']);
  assert.deepEqual(groupPowers('nadia', nadia, all), []);
});
test('an admin', () => {
  assert.deepEqual(groupPowers('rafi', nadia, all), []);
  assert.deepEqual(groupPowers('rafi', mitu, all), []);
  assert.deepEqual(groupPowers('rafi', tania, all), ['makeAdmin', 'remove']);
  assert.deepEqual(groupPowers('rafi', helper, all), ['takeAdmin', 'remove']);
  assert.deepEqual(groupPowers('rafi', rafi, all), ['stepDown']);
  // alone with a bot: a person must stay
  assert.deepEqual(groupPowers('rafi', rafi, [rafi, tania, helper]), []);
});
test('a member, and before the database knows a creator', () => {
  assert.deepEqual(groupPowers('tania', rafi, all), []);
  assert.deepEqual(groupPowers('rafi', mitu, [rafi, mitu, tania]), ['takeAdmin', 'remove']);
});
test('leaving', () => {
  assert.equal(leaveWords('nadia', all), 'leaveCreatorAdmin');
  assert.equal(leaveWords('nadia', [nadia, tania, helper]), 'leaveCreatorPerson');
  assert.equal(leaveWords('nadia', [nadia, helper]), 'confirmLeave');
  assert.equal(leaveWords('rafi', all), 'confirmLeave');
});
