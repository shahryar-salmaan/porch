import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import { FIRST, WORLD, placeLabel, readPlaces, searchPlaces } from '../src/lib/places.js';

const all = readPlaces(fs.readFileSync('android/app/src/main/assets/places_bd.tsv', 'utf8'));
const first = (q) => { const [p] = searchPlaces(all, q); return p && placeLabel(p); };

// The same examples are in the app's PlacePickerTest.
test('finds places as the app does', () => {
  assert.ok(all.length > 1000);
  assert.equal(first('dhanm'), 'Dhanmondi, Dhaka');
  assert.equal(first('সিলেট'), 'Sylhet');
  assert.equal(first('cox'), "Cox's Bazar");
  assert.equal(first('  '), undefined);
  assert.deepEqual(searchPlaces(all, 'zzzz'), []);
});

test('the first places are all in the list', () => {
  for (const n of FIRST) assert.ok(all.some((p) => p.kind === 'c' && p.name === n), n);
});

test('cities abroad', () => {
  assert.equal(placeLabel(searchPlaces([...all, ...WORLD], 'lond')[0]), 'London');
  assert.equal(new Set(WORLD.map((p) => p.name)).size, WORLD.length);
});
