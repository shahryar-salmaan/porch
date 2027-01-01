import test from 'node:test';
import assert from 'node:assert/strict';
import { empty, play, result, landing, computerMove, other } from '../src/lib/apps/games.js';

test('same lines and drop positions as Android', () => {
  assert.equal(result('tictactoe', 'xxx.oo...'), 'x');
  assert.equal(result('tictactoe', 'xoxxoooxx'), 'draw');
  assert.equal(result('four', '.'.repeat(35) + 'oooo...'), 'o');
  assert.equal(result('four', ['.......','...x...','..x....','.x.....','x......','.......'].join('')), 'x');
  assert.equal(result('four', '.'.repeat(39) + 'xxx'), null);
  assert.equal(result('four', '.'.repeat(5) + 'xxxx' + '.'.repeat(33)), null);
  const b = play('four', empty('four'), 3, 'x');
  assert.equal(b.indexOf('x'), 38);
  assert.equal(landing('four', b, 3), 31);
  assert.equal(play('tictactoe', 'x........', 0, 'o'), null);
});

test('computer wins, blocks and finishes twenty games', () => {
  assert.equal(computerMove('tictactoe', 'oo.xx....', 'o'), 2);
  assert.equal(computerMove('tictactoe', 'o..xx....', 'o'), 5);
  for (let seed = 0; seed < 20; seed++) {
    let b = empty('four'), p = 'x', s = seed;
    const random = () => (s = (s * 16807 + 1) % 2147483647) / 2147483647;
    while (!result('four', b)) {
      b = play('four', b, computerMove('four', b, p, random), p);
      assert.ok(b);
      p = other(p);
    }
  }
});

import { claimTime, lines, chessRequest } from '../src/lib/apps/games.js';

test('online chess sends a move without computing the result', () => {
  assert.deepEqual(chessRequest('match','e2e4'), { p_match:'match', p_uci:'e2e4', p_fen:null });
});

test('claim times follow migration 163 and ready-made replies follow 141', () => {
  const g = { updated_at:new Date(0).toISOString() };
  assert.equal(claimTime(g),null);
  assert.equal(claimTime({ ...g, quick:true }),120000);
  assert.equal(claimTime({ ...g, quick:true, coins_state:'on' }),300000);
  assert.equal(claimTime({ ...g, coins_state:'on' }),86400000);
  assert.deepEqual(lines, 'hi good_luck good_move oops haha wow your_turn good_game again'.split(' '));
});
