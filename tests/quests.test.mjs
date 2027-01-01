import test from 'node:test';
import assert from 'node:assert/strict';
import { endsIn, questPlace, supplySays, weekEnds } from '../src/lib/quests.js';

// The same examples as QuestsTest.kt.
const at = (d, h = 12) => new Date(2027, 0, d, h);

test('when the week ends', () => {
  assert.equal(weekEnds(at(4, 0).toISOString(), at(1)), 'until Sunday');
  assert.equal(weekEnds(at(4, 0).toISOString(), at(2)), 'until tomorrow');
  assert.equal(weekEnds(at(4, 0).toISOString(), at(3)), 'until tonight');
  assert.equal(weekEnds(null), '');
});

test('how long a gift can be claimed', () => {
  assert.equal(endsIn(at(3).toISOString(), at(1)), 'ends in 2 days');
  assert.equal(endsIn(at(2).toISOString(), at(1)), 'ends in 24 hours');
  assert.equal(endsIn(at(1, 13).toISOString(), at(1)), 'ends in 1 hour');
  assert.equal(endsIn(new Date(at(1).getTime() + 60000).toISOString(), at(1)), 'ends within the hour');
  assert.equal(endsIn(at(1).toISOString(), at(1)), 'over');
});

test('whether coins pile up', () => {
  assert.match(supplySays({ made: 0, shop: 0, taken: 0 }), /^No coins/);
  assert.match(supplySays({ made: 5000, shop: 900, taken: 100 }), /^Many more/);
  assert.match(supplySays({ made: 900, shop: 100, taken: 0 }), /^A few more/);
  assert.match(supplySays({ made: 500, shop: 600, taken: 0 }), /^People spend/);
});

test('where to do it', () => { assert.equal(questPlace('play'), '#/apps/games'); assert.equal(questPlace('post'), '#/'); });
