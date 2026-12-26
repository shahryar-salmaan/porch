import test from 'node:test';
import assert from 'node:assert/strict';
import { coverMoves, coverPlace, placeFrom, placePan, placeWords, plainCover } from '../src/lib/coverPlace.js';

// The same examples are in CoverPlaceTest.kt.
const gif = 'https://a.supabase.co/storage/v1/object/public/photos/me/1.gif';
const at = (x, y, zoom) => ({ x, y, zoom });

test('the place of a moving cover is written behind its address', () => {
  assert.equal(placeWords(at(50, 50, 1)), '');
  assert.equal(placeWords(at(50, 20, 1.5)), '?at=50,20,1.5');
  assert.equal(placeWords(at(33.33, 0, 1)), '?at=33.33,0,1');
  assert.deepEqual(coverPlace(`${gif}?at=50,20,1.5`), at(50, 20, 1.5));
  for (const u of [null, gif, `${gif}?at=`, `${gif}?at=1,2`, `${gif}?at=1.1.1,2,3`]) assert.deepEqual(coverPlace(u), at(50, 50, 1));
  assert.deepEqual(coverPlace(`${gif}?at=900,0,99`), at(100, 0, 4));
  assert.equal(plainCover(`${gif}?at=50,20,1.5`), gif);
  assert.ok(coverMoves(`${gif}?at=50,20,1.5`));
  assert.ok(!coverMoves(gif.replace('gif', 'jpg')) && !coverMoves(null));
});
test('from the positioning screen and back', () => {
  assert.deepEqual(placeFrom(540, 540, 1, { x: 0, y: 0 }, 270, 100), at(50, 50, 1));
  assert.deepEqual(placeFrom(540, 540, 1, { x: 0, y: 85 }, 270, 100), at(50, 0, 1));
  assert.deepEqual(placeFrom(540, 540, 2, { x: 135, y: -220 }, 270, 100), at(0, 100, 2));
  assert.deepEqual(placePan(at(0, 100, 2), 540, 540, 270, 100), { x: 135, y: -220 });
});
