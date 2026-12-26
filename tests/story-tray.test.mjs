import test from 'node:test';
import assert from 'node:assert/strict';
import { groupStories, isStale, ringOf, storiesOf } from '../src/lib/storyGroups.js';

const story = (id, who, at, x = {}) => ({ id, profile_id: who, created_at: `2026-12-26T0${at}:00:00Z`, audience: 'friends', author: { id: who, display_name: who }, ...x });
const groups = groupStories([story(1, 'rafi', 1), story(2, 'nadia', 2), story(3, 'me', 3), story(4, 'mim', 1, { audience: 'close_friends' }), story(5, 'gone', 1, { author: null })], [1], 'me');

test('yours first, then unseen, then seen', () => assert.deepEqual(groups.map((g) => g.profile.id), ['me', 'nadia', 'mim', 'rafi']));
test('the colour of the circle', () => {
  assert.deepEqual(groups.map(ringOf), ['seen', 'unseen', 'unseen close', 'seen']);
});
test('whose circle, and when to ask again', () => {
  const state = { me: 'me', at: 1000000, groups };
  assert.equal(storiesOf(state, 'me', 'nadia').profile.id, 'nadia');
  assert.equal(storiesOf(state, 'me', 'tania'), null);
  assert.equal(storiesOf(state, 'me', null), null);
  assert.equal(storiesOf(state, 'me', 'me'), null);
  assert.equal(storiesOf(state, 'page', 'nadia'), null);
  assert.equal(isStale(state, 'me', 1100000), false);
  assert.equal(isStale(state, 'me', 1200000), true);
  assert.equal(isStale(state, 'page', 1100000), true);
});
