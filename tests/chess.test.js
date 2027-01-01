import test from 'node:test';
import assert from 'node:assert/strict';
import { START, parse, fen, legal, play, playUci, result, uci, bestMove, slides, taken, lead, inCheck } from '../src/lib/apps/chess.js';

function count(p,d) {
  return d ? legal(p).reduce((sum,m) => sum + count(play(p,m),d-1), 0) : 1;
}
const at = moves => moves.split(' ').reduce(playUci, parse(START));

test('Android move counts including Kiwipete and the rook endgame', () => {
  for (const [position, counts] of [
    [START, [20,400,8902]],
    ['r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1', [48,2039,97862]],
    ['8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1', [14,191,2812]],
  ]) assert.deepEqual([1,2,3].map(d => count(parse(position),d)), counts);
});

test('FEN, checkmate, stalemate, illegal moves and draw', () => {
  assert.ok(legal(parse(START)).length > 0);
  assert.equal(fen(parse(START)), START);
  assert.equal(fen(at('e2e4')), 'rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1');
  assert.equal(result(at('f2f3 e7e5 g2g4 d8h4')), 'checkmate');
  assert.equal(result(parse('7k/5Q2/6K1/8/8/8/8/8 b - - 0 1')), 'stalemate');
  assert.equal(at('e2e5'), null);
  assert.equal(result(parse('8/8/4k3/8/8/3K4/8/8 w - - 0 1')), 'draw');
});

test('computer takes a free queen and mates', () => {
  assert.ok(bestMove(parse('4k3/8/8/3q4/4R3/8/8/4K3 w - - 0 1')));
  assert.equal(uci(bestMove(parse('4k3/8/8/3q4/8/8/3R4/4K3 w - - 0 1'))), 'd2d5');
  assert.equal(uci(bestMove(parse('6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1'))), 'a1a8');
});

test('castling slides, take-back, captures, lead and check', () => {
  const a = at('e2e4 e7e5 g1f3 b8c6 f1c4 f8c5'), b = playUci(a,'e1g1');
  assert.deepEqual(slides(a,b,'e1g1'), {62:60,61:63});
  assert.deepEqual(slides(null,b,'e1g1'), {});
  assert.deepEqual(slides(at('e2e4 e7e5 g1f3'),at('e2e4'),'e2e4'), {});
  const p = at('e2e4 d7d5 e4d5 d8d5 b1c3 a7a6 c3d5');
  assert.deepEqual(taken(p,true), ['q','p']);
  assert.deepEqual(taken(p,false), ['P']);
  assert.equal(lead(p,true),9);
  assert.ok(inCheck(at('e2e4 f7f6 d1h5')));
});
