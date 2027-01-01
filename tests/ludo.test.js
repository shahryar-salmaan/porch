import test from 'node:test';
import assert from 'node:assert/strict';
import { track, homeColumn, seatsFor, move, movable, pick, soloTurn } from '../src/lib/apps/ludo.js';

const two = seatsFor(2);
test('52 distinct neighbouring squares join each home column', () => {
  assert.equal(track.length,52);
  assert.equal(new Set(track.map(String)).size,52);
  track.forEach(([x,y],i) => {
    const [a,b] = track[(i+1)%52];
    assert.equal(Math.max(Math.abs(a-x),Math.abs(b-y)),1);
  });
  for (let s = 0; s < 4; s++) {
    const [x,y] = track[(13*s+50)%52], [a,b] = homeColumn(s)[0];
    assert.equal(Math.abs(x-a)+Math.abs(y-b),1);
  }
});

test('a six brings a piece out, a third six loses the turn', () => {
  const p = Array(8).fill(-1);
  assert.deepEqual(movable(p,0,5),[]);
  assert.deepEqual(movable(p,0,6),[0,1,2,3]);
  const r = move(p,two,0,0,6);
  assert.equal(r.pieces[0],0);
  assert.ok(r.again);
  const g = soloTurn({ players:['a','b'], pieces:p, turn:0, sixes:2 },null,()=>.99);
  assert.equal(g.turn,1);
  assert.equal(g.dice,null);
});

test('capture and extra turn except on a star, computer prefers a capture', () => {
  const r = move([5,-1,-1,-1,29,-1,-1,-1],two,1,0,2);
  assert.equal(r.pieces[0],-1);
  assert.ok(r.captured && r.again);
  const s = move([8,-1,-1,-1,31,-1,-1,-1],two,1,0,3);
  assert.equal(s.pieces[0],8);
  assert.ok(!s.captured && !s.again);
  assert.equal(pick([5,-1,-1,-1,29,10,-1,-1],two,1,2),0);
});

test('exact roll home wins', () => {
  const p = [-1,-1,-1,-1,54,56,56,56];
  assert.deepEqual(movable(p,1,3),[]);
  assert.ok(move(p,two,1,0,2).won);
});

import { placeOf, seatAt, rolledSince, mustGiveUp, spot } from '../src/lib/apps/ludo.js';

test('every seat sees its own yard at bottom left while seat numbers stay fixed', () => {
  for (let mine = 0; mine < 4; mine++) {
    assert.deepEqual(spot(placeOf(mine,mine),0,-1), [2,11]);
    for (let seat = 0; seat < 4; seat++) assert.equal(seatAt(placeOf(seat,mine),mine),seat);
  }
});

test('show a roll once, including a combined roll and move, and a pass', () => {
  const before = { turn:0, moves:0, dice:null };
  const rolled = { ...before, last_by:0, last_roll:6, dice:6 };
  const moved = { ...rolled, moves:1, dice:null };
  assert.equal(rolledSince(before,rolled),0);
  assert.equal(rolledSince(rolled,moved),null);
  assert.equal(rolledSince(before,moved),0);
  assert.equal(rolledSince(moved,moved),null);
  assert.equal(rolledSince(moved,{ ...moved, turn:1, last_roll:1 }),0);
  assert.equal(rolledSince(moved,{ ...moved, last_by:1, dice:6 }),1);
  assert.equal(rolledSince(rolled,{ ...moved, dice:6 }),0);
});

test('a Coin match starts at the first roll, including a pass and older rows', () => {
  const g = { coins_state:'on', moves:0, rolled:0, last_roll:null };
  assert.equal(mustGiveUp(g),false);
  for (const change of [{ rolled:2 }, { last_roll:1 }, { moves:1 }]) {
    assert.equal(mustGiveUp({ ...g, ...change }),true);
    assert.equal(mustGiveUp({ ...g, ...change, coins_state:null }),false);
  }
});
