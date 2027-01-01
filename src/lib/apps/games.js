// Row-major boards shared with GameLogic.kt and game_move. Four takes a column.
export const empty = kind => '.'.repeat(kind === 'four' ? 42 : 9);

export function winLine(kind, board) {
  const [width, need] = kind === 'four' ? [7, 4] : [3, 3];
  for (let i = 0; i < board.length; i++) {
    if (board[i] === '.') continue;
    for (const [dr, dc] of [[0, 1], [1, 0], [1, 1], [1, -1]]) {
      const end = i % width + dc * (need - 1);
      if (end < 0 || end >= width) continue;
      const line = Array.from({ length: need }, (_, k) => i + k * (dr * width + dc));
      if (line.every(j => board[j] === board[i])) return line;
    }
  }
  return null;
}

export function result(kind, board) {
  const line = winLine(kind, board);
  return line ? board[line[0]] : board.includes('.') ? null : 'draw';
}

export function landing(kind, board, move) {
  if (!Number.isInteger(move) || move < 0) return null;
  if (kind === 'tictactoe') return board[move] === '.' ? move : null;
  if (move > 6) return null;
  for (let i = move + 35; i >= 0; i -= 7) if (board[i] === '.') return i;
  return null;
}

export function play(kind, board, move, piece) {
  const i = landing(kind, board, move);
  return i == null ? null : board.slice(0, i) + piece + board.slice(i + 1);
}

const moves = (kind, board) => (kind === 'four' ? [3, 2, 4, 1, 5, 0, 6] : [0, 1, 2, 3, 4, 5, 6, 7, 8])
  .filter(m => landing(kind, board, m) != null);
export const other = turn => turn === 'x' ? 'o' : 'x';

export function computerMove(kind, board, me, random = Math.random) {
  const options = moves(kind, board);
  const pick = list => list[Math.floor(random() * list.length)];
  const wins = (b, m, p) => result(kind, play(kind, b, m, p)) === p;
  for (const p of [me, other(me)]) {
    const m = options.find(m => wins(board, m, p));
    if (m != null) return m;
  }
  if (random() < .15) return pick(options);
  if (kind === 'four') {
    const safe = options.filter(m => {
      const after = play(kind, board, m, me);
      return !moves(kind, after).some(n => wins(after, n, other(me)));
    });
    const choices = safe.length ? safe : options;
    return random() < .7 ? choices[0] : pick(choices.slice(0, 3));
  }
  const memo = new Map();
  function score(b, p) {
    if (memo.has(b)) return memo.get(b);
    const end = result(kind, b);
    if (end) return end === 'draw' ? 0 : end === me ? 1 : -1;
    const scores = moves(kind, b).map(m => score(play(kind, b, m, p), other(p)));
    const best = p === me ? Math.max(...scores) : Math.min(...scores);
    memo.set(b, best);
    return best;
  }
  const scores = options.map(m => score(play(kind, board, m, me), other(me)));
  return options[scores.indexOf(Math.max(...scores))];
}

// Migration 150 still requires the legacy argument, but ignores it.
export const chessRequest = (id, move) => ({ p_match: id, p_uci: move, p_fen: null });

export function claimTime(g) {
  const coins = g.coins_state === 'on';
  const minutes = g.quick ? (coins ? 5 : 2) : coins ? 1440 : null;
  return minutes ? Date.parse(g.updated_at) + minutes * 60000 : null;
}

export const lines = ['hi', 'good_luck', 'good_move', 'oops', 'haha', 'wow', 'your_turn', 'good_game', 'again'];

// An old proposal can remain on a row after play starts. Only the first move
// (or the first Ludo roll, even a pass) has to wait for an answer on Android.
export function coinsOpen(g) {
  return g?.status === 'playing' && g.coins_state === 'asked' && g.coins > 0 &&
    !g.moves && !g.rolled && g.last_roll == null;
}
