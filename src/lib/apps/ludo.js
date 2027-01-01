// As in LudoLogic.kt, each player counts from their own start, with -1 in the yard.
export const HOME = 56;
export const seatsFor = n => n === 2 ? [0,2] : [0,1,2,3].slice(0,n);
const shared = (seat,pos) => pos >= 0 && pos <= 50 ? (seat*13 + pos) % 52 : null;
export const safe = i => i != null && (i % 13 === 0 || i % 13 === 8);

export function movable(pieces, player, dice) {
  if (!dice) return [];
  return [0,1,2,3].filter(k => {
    const p = pieces[player*4+k];
    return p < 0 ? dice === 6 : p + dice <= HOME;
  });
}

export function move(pieces, seats, player, k, dice) {
  const out = pieces.slice();
  const index = player*4+k, from = pieces[index], to = from < 0 ? 0 : from + dice;
  out[index] = to;
  const target = shared(seats[player],to);
  let captured = false;
  if (target != null && !safe(target)) {
    pieces.forEach((pos,i) => {
      const other = Math.floor(i/4);
      if (other !== player && shared(seats[other],pos) === target) {
        out[i] = -1;
        captured = true;
      }
    });
  }
  const won = out.slice(player*4,player*4+4).every(p => p === HOME);
  return { pieces:out, from, to, captured, won, again:dice === 6 || captured || to === HOME };
}

export function pick(pieces, seats, player, dice) {
  function danger(board,k) {
    const here = shared(seats[player],board[player*4+k]);
    if (here == null || safe(here)) return false;
    return board.some((pos,i) => {
      const other = Math.floor(i/4);
      const there = shared(seats[other],pos);
      const gap = (here-there+52)%52;
      return other !== player && there != null && gap > 0 && gap <= 6;
    });
  }
  let best = -Infinity, choice = null;
  for (const k of movable(pieces,player,dice)) {
    const r = move(pieces,seats,player,k,dice);
    let score = r.captured ? 100 : 0;
    if (r.to === HOME) score += 60;
    if (r.from === -1) score += 40;
    if (safe(shared(seats[player],r.to))) score += 15;
    if (danger(pieces,k)) score += 25;
    if (danger(r.pieces,k)) score -= 30;
    if (r.to >= 51 && r.to < HOME) score += 20;
    score = score*100 + r.to;
    if (score > best) { best = score; choice = k; }
  }
  return choice;
}

// Only solo games generate a roll or advance the turn locally.
export function soloTurn(g, k, random = Math.random) {
  const { pieces, seats, turn, dice, players } = g;
  const next = (turn+1)%players.length;
  if (!dice) {
    const d = Math.floor(random()*6)+1;
    const sixes = d === 6 ? g.sixes+1 : 0;
    const pass = sixes === 3 || !movable(pieces,turn,d).length;
    return { ...g, last_roll:d, last_by:turn, dice:pass ? null : d, sixes:pass ? 0 : sixes,
      turn:pass ? next : turn, last_move:null };
  }
  const r = move(pieces,seats,turn,k,dice);
  return { ...g, pieces:r.pieces, dice:null, turn:r.again ? turn : next, sixes:r.again ? g.sixes : 0,
    last_move:[seats[turn],k,r.from,r.to].join(':'), status:r.won ? 'won' : 'playing',
    winner:r.won ? players[turn] : null };
}

// Rotate the first quadrant to get all four paths around the 15x15 board.
function rotate([x,y], seat, size = 14) {
  for (let i = 0; i < seat; i++) [x,y] = [size-y,x];
  return [x,y];
}
const quarter = [[1,6],[2,6],[3,6],[4,6],[5,6],[6,5],[6,4],[6,3],[6,2],[6,1],[6,0],[7,0],[8,0]];
export const track = [0,1,2,3].flatMap(s => quarter.map(cell => rotate(cell,s)));
export const homeColumn = seat => [1,2,3,4,5].map(x => rotate([x,7],seat));
export const yards = [[0,0],[9,0],[9,9],[0,9]];
export function spot(seat,k,pos) {
  const dx = k%2, dy = Math.floor(k/2);
  if (pos < 0) return [yards[seat][0]+2+dx*2, yards[seat][1]+2+dy*2];
  if (pos === HOME) {
    const [x,y] = rotate([6.6,7.5],seat,15);
    return [x+(dx-.5)*.3,y+(dy-.5)*.3];
  }
  const cell = pos >= 51 ? homeColumn(seat)[pos-51] : track[shared(seat,pos)];
  return cell.map(n => n+.5);
}

// Board coordinates rotate, but captures and piece indices always use the original seats.
export const placeOf = (seat, mine) => mine == null ? seat : (seat - mine + 7) % 4;
export const seatAt = (place, mine) => mine == null ? place : (place + mine + 1) % 4;

export function rolledSince(a, b) {
  const by = b.last_by;
  if (by == null || b.last_roll == null) return null;
  const moves = b.moves - a.moves;
  const rolled = a.turn !== by ? a.last_by !== by || moves > 0
    : a.dice == null ? b.dice != null || b.turn !== by || moves > 0
    : moves >= 2 || (moves === 1 && (b.dice != null || (b.turn !== by && b.last_roll !== a.last_roll)));
  return rolled ? by : null;
}

export const mustGiveUp = g => g.coins_state === 'on' && (g.moves > 0 || !!g.rolled || g.last_roll != null);
