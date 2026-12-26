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
