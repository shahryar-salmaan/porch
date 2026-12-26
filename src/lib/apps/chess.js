// ChessEngine.kt uses a8 = 0, h1 = 63 and capitals for White.
export const START = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
const row = i => Math.floor(i / 8);
export const name = i => 'abcdefgh'[i % 8] + (8 - row(i));
const square = s => s === '-' ? -1 : (8 - Number(s[1])) * 8 + 'abcdefgh'.indexOf(s[0]);
export const white = c => c >= 'A' && c <= 'Z';
const piece = (c, w) => w ? c.toUpperCase() : c;
export const uci = m => name(m.from) + name(m.to) + (m.promo || '');

export function parse(fen) {
  const [ranks, turn, castle, ep, half, full] = fen.split(' ');
  const board = [...ranks.replaceAll('/', '').replace(/[1-8]/g, n => '.'.repeat(Number(n)))];
  return { board, w: turn === 'w', castle: castle.replace('-', ''), ep: square(ep), half: +half, full: +full };
}

export function fen(p) {
  const ranks = p.board.join('').match(/.{8}/g).join('/').replace(/\.+/g, dots => dots.length);
  return [ranks, p.w ? 'w' : 'b', p.castle || '-', p.ep < 0 ? '-' : name(p.ep), p.half, p.full].join(' ');
}

const straight = [[1,0],[-1,0],[0,1],[0,-1]];
const diagonal = [[1,1],[-1,1],[1,-1],[-1,-1]];
const rays = [...straight, ...diagonal];
const jumps = diagonal.flatMap(([r,c]) => [[2*r,c],[r,2*c]]);
function offset(i, dr, dc) {
  const r = row(i) + dr, c = i % 8 + dc;
  return r >= 0 && r < 8 && c >= 0 && c < 8 ? r * 8 + c : -1;
}

// Look out from the target, including attacks from pinned pieces.
function attacked(board, i, byWhite) {
  for (const dc of [-1,1]) {
    if (board[offset(i, byWhite ? 1 : -1, dc)] === piece('p', byWhite)) return true;
  }
  for (const [r,c] of jumps) if (board[offset(i,r,c)] === piece('n', byWhite)) return true;
  for (const [r,c] of rays) {
    for (let j = offset(i,r,c); j >= 0; j = offset(j,r,c)) {
      const v = board[j];
      if (v === '.') continue;
      if (white(v) === byWhite) {
        const k = v.toLowerCase();
        if (k === 'q' || k === (r && c ? 'b' : 'r') || (k === 'k' && j === offset(i,r,c))) return true;
      }
      break;
    }
  }
  return false;
}

export function inCheck(p, w = p.w) {
  return attacked(p.board, p.board.indexOf(piece('k', w)), !w);
}

function candidates({ board, w, castle, ep }) {
  const moves = [];
  for (let from = 0; from < 64; from++) {
    const v = board[from];
    if (v === '.' || white(v) !== w) continue;
    const k = v.toLowerCase();
    function add(to) {
      if (k === 'p' && (to < 8 || to >= 56)) {
        for (const promo of 'qrbn') moves.push({ from, to, promo });
      } else moves.push({ from, to });
    }
    if (k === 'p') {
      const dir = w ? -1 : 1;
      const one = offset(from,dir,0);
      if (board[one] === '.') {
        add(one);
        const two = one + dir * 8;
        if (row(from) === (w ? 6 : 1) && board[two] === '.') add(two);
      }
      for (const dc of [-1,1]) {
        const to = offset(from,dir,dc);
        if (to >= 0 && (to === ep || (board[to] !== '.' && white(board[to]) !== w))) add(to);
      }
      continue;
    }
    const dirs = k === 'n' ? jumps : k === 'r' ? straight : k === 'b' ? diagonal : rays;
    for (const [r,c] of dirs) {
      for (let to = offset(from,r,c); to >= 0; to = offset(to,r,c)) {
        if (board[to] !== '.' && white(board[to]) === w) break;
        add(to);
        if (board[to] !== '.' || k === 'n' || k === 'k') break;
      }
    }
    if (k !== 'k' || from !== (w ? 60 : 4) || attacked(board,from,!w)) continue;
    for (const d of [-1,1]) {
      const rook = from + (d > 0 ? 3 : -4);
      if (!castle.includes(piece(d > 0 ? 'k' : 'q',w)) || board[rook] !== piece('r',w)) continue;
      if (board[from+d] !== '.' || board[from+2*d] !== '.' || (d < 0 && board[from-3] !== '.')) continue;
      if (!attacked(board,from+d,!w)) add(from+2*d);
    }
  }
  return moves;
}

const corners = { 0:'q', 7:'k', 56:'Q', 63:'K' };
export function play(p, { from, to, promo }) {
  const { w } = p;
  const board = p.board.slice();
  const v = board[from], pawn = v.toLowerCase() === 'p';
  const half = pawn || board[to] !== '.' ? 0 : p.half + 1;
  let castle = p.castle;
  for (const i of [from,to]) if (corners[i]) castle = castle.replace(corners[i], '');
  if (v.toLowerCase() === 'k') {
    castle = castle.replace(w ? /[KQ]/g : /[kq]/g, '');
    if (Math.abs(to-from) === 2) {
      board[(from+to)/2] = piece('r',w);
      board[to > from ? to+1 : to-2] = '.';
    }
  }
  if (pawn && to === p.ep) board[to + (w ? 8 : -8)] = '.';
  board[from] = '.';
  board[to] = promo ? piece(promo,w) : v;
  const ep = pawn && Math.abs(to-from) === 16 ? (from+to)/2 : -1;
  return { board, w: !w, castle, ep, half, full: p.full + (w ? 0 : 1) };
}

export const legal = p => candidates(p).filter(m => !inCheck(play(p,m), p.w));
export function playUci(p, text) {
  const m = legal(p).find(m => uci(m) === text);
  return m ? play(p,m) : null;
}
export function result(p) {
  if (!legal(p).length) return inCheck(p) ? 'checkmate' : 'stalemate';
  const pieces = p.board.join('').replace(/[.k]/gi, '');
  return p.half >= 100 || /^[bn]?$/i.test(pieces) ? 'draw' : null;
}

export function slides(before, after, last) {
  if (!before || !last) return {};
  const [from,to] = [square(last), square(last.slice(2))];
  const c = before.board[from];
  if (!c || c === '.' || after.board[from] !== '.' || after.board[to] === '.' || white(c) !== white(after.board[to])) return {};
  const moved = { [to]:from };
  if (c.toLowerCase() === 'k' && Math.abs(to-from) === 2) moved[(from+to)/2] = to > from ? to+1 : to-2;
  return moved;
}

export function taken(p,w) {
  const missing = [...piece('qrrbbnnpppppppp', !w)];
  for (const c of p.board) {
    const i = missing.indexOf(c);
    if (i >= 0) missing.splice(i,1);
  }
  return missing;
}
const worth = { p:1, n:3, b:3, r:5, q:9 };
export const lead = (p,w) => p.board.reduce((n,c) => n + (white(c) === w ? 1 : -1) * (worth[c.toLowerCase()] || 0), 0);

const value = { p:100, n:320, b:330, r:500, q:900, k:0, '.':0 };
function score(p) {
  let total = 0;
  p.board.forEach((c,i) => {
    if (c === '.') return;
    const k = c.toLowerCase(), r = row(i), f = i % 8;
    const centre = 6 - Math.abs(3.5-r) - Math.abs(3.5-f);
    let v = value[k];
    if ('nb'.includes(k)) v += centre * 4;
    if (k === 'q') v += centre;
    if (k === 'p') v += (white(c) ? 6-r : r-1)*8 + (f >= 2 && f <= 5 ? centre*2 : 0);
    total += white(c) === p.w ? v : -v;
  });
  return total;
}

function search(p, depth, alpha, beta) {
  const moves = legal(p);
  if (!moves.length) return inCheck(p) ? -100000-depth : 0;
  if (!depth) return score(p);
  const capture = m => value[p.board[m.to].toLowerCase()];
  for (const m of moves.sort((a,b) => capture(b)-capture(a))) {
    alpha = Math.max(alpha, -search(play(p,m), depth-1, -beta, -alpha));
    if (alpha >= beta) break;
  }
  return alpha;
}

export function bestMove(p, level = 2) {
  const moves = legal(p);
  if (!moves.length) return null;
  if (level === 1 && Math.random() < 1/3) return moves[Math.floor(Math.random()*moves.length)];
  let best = -Infinity, choices = [];
  for (const m of moves) {
    const v = -search(play(p,m), level-1, -Infinity, Infinity);
    if (v > best) { best = v; choices = []; }
    if (v === best) choices.push(m);
  }
  return choices[Math.floor(Math.random()*choices.length)];
}
