import test from 'node:test';
import assert from 'node:assert/strict';
import { shopGroups } from '../src/lib/shopGroups.js';

const say = (packs, together) => shopGroups(packs.map((pack, id) => ({ id, pack })), together).map((g) => `${g.pack}:${g.items.map((i) => i.id)}`);

// The same examples as ShopGroupsTest.kt
test('single things of neighbouring sets stand together, everything else keeps its heading', () => {
  assert.deepEqual(say(['After Hours', 'Polar Glass', 'Red Silk', 'Anime', 'Anime']), ['null:0,1,2', 'Anime:3,4']);
  assert.deepEqual(say(['Palestine', 'Anime', 'Anime', '']), ['Palestine:0', 'Anime:1,2', ':3']);
  assert.deepEqual(say(['Anime', 'Dark'], false), ['Anime:0', 'Dark:1']);
  assert.deepEqual(say([]), []);
});
