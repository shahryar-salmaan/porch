import { useEffect, useState } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, showError } from '../../lib/feedback.jsx';
import { computerMove, empty, landing, other, play, result, winLine } from '../../lib/apps/games.js';
import { AppHead, Sheet } from './Shared.jsx';
import * as chess from '../../lib/apps/chess.js';
import { Chess } from './Chess.jsx';
import { Ludo, soloLudo } from './Ludo.jsx';
import './games.css';

const kinds = ['ludo', 'chess', 'tictactoe', 'four'];
const home = '#/apps/games';
const fields = 'x:profiles!game_matches_x_id_fkey(display_name),o:profiles!game_matches_o_id_fkey(display_name)';
const matches = (columns = '*') => supabase.from('game_matches').select(columns + ',' + fields);
async function read(query) {
  const { data, error } = await query;
  if (error) throw error;
  return data;
}
const rpc = (name, args) => read(supabase.rpc(name, args));
const ludos = (columns = '*') => supabase.from('ludo_games').select(columns);
async function withNames(rows) {
  if (!rows.length) return [];
  const ids = [...new Set(rows.flatMap(g => g.players))];
  const people = await read(supabase.from('profiles').select('id,display_name').in('id',ids));
  const names = Object.fromEntries(people.map(p => [p.id,p.display_name]));
  return rows.map(g => ({ ...g, kind:'ludo', names }));
}
async function openMatch(id) {
  const match = await read(matches().eq('id', id).maybeSingle());
  if (match) return match;
  return (await withNames(await read(ludos().eq('id', id))))[0];
}
async function listGames(me) {
  const latest = (query,n) => read(query.order('updated_at', { ascending:false }).limit(n));
  // Leave boards, pieces and the full chess history out of the lobby.
  const common = 'id,turn,status,winner,hidden_by,updated_at';
  const [games, ludo] = await Promise.all([
    latest(matches(common + ',kind,x_id,o_id'),60),
    latest(ludos(common + ',players,out_players'),40),
  ]);
  return [...games, ...await withNames(ludo)].filter(g => !g.hidden_by.includes(me))
    .sort((a,b) => rank(a,me) - rank(b,me) || b.updated_at.localeCompare(a.updated_at));
}
const playing = g => g.status === 'playing';
const mine = (g, me) => g.players ? g.players[g.turn] === me : g[g.turn + '_id'] === me;
const side = (g, me) => g.x_id === me ? 'x' : 'o';
const rank = (g, me) => !playing(g) || g.out_players?.includes(me) ? 2 : mine(g, me) ? 0 : 1;
const opponent = (g, me, t) => g.players
  ? g.players.filter(p => p !== me).map(p => g.names[p] || t('gm_friend')).join(', ')
  : g[other(side(g, me))]?.display_name || t('gm_friend');

function status(g, me, t) {
  if (playing(g) && g.out_players?.includes(me)) return t('gm_left');
  const name = g.players ? g.names[g.winner || g.players[g.turn]] || t('gm_friend') : opponent(g, me, t);
  if (playing(g)) return t(mine(g, me) ? 'gm_turn' : 'gm_wait', { name });
  if (g.winner) return t(g.winner === me ? 'gm_won' : 'gm_lost', { name });
  return t(g.status === 'draw' ? 'gm_draw' : 'gm_cancelled');
}

export default function Games({ sub }) {
  const { me } = useApp();
  return sub ? <Match key={sub} id={sub} me={me.id} /> : <Lobby me={me.id} />;
}

function Lobby({ me }) {
  const t = useT();
  const [games, setGames] = useState(null);
  const [pick, setPick] = useState(null);
  const [reload, setReload] = useState(0);
  useEffect(() => {
    let active = true;
    listGames(me).then(rows => {
      if (active) setGames(rows);
    }).catch(error => { if (active) { setGames(false); showError(error); } });
    return () => { active = false; };
  }, [me, reload]);

  async function hide(g) {
    try {
      if (g.players) await rpc('ludo_hide', { p_game:g.id, p_hide:true });
      else await rpc('game_hide', { p_match: g.id, p_hide: true });
      setGames(rows => rows.filter(row => row.id !== g.id));
    } catch (error) { showError(error); }
  }

  return <>
    <AppHead title={t('ma_games')}><button className="btn small" onClick={() => setReload(n => n + 1)}>{t('gm_refresh')}</button></AppHead>
    {[false, true].map(solo => <section key={String(solo)}>
      <h3>{t(solo ? 'gm_solo' : 'gm_friends')}</h3>
      <div className="gm-cards">{kinds.map(kind =>
        <button key={kind} className="card" onClick={() => solo ? location.hash = home + '/solo:' + kind : setPick(kind)}>
          <Mini kind={kind} />{t('gm_' + kind)}
        </button>)}</div>
    </section>)}
    <h3>{t('gm_matches')}</h3>
    {games === false ? t('gm_missing') : !games ? t('loading') : !games.length ? <p className="muted">{t('gm_none')}</p> : games.map(g =>
      <div className="row card" key={g.id}>
        <a className="grow row gm-summary" href={home + '/' + g.id}><Mini kind={g.kind} />
          <div><strong>{opponent(g, me, t)}</strong><div className="small">{t('gm_' + g.kind)} · {status(g, me, t)}</div></div>
        </a>
        {rank(g,me) === 2 && <button className="btn small" onClick={() => hide(g)}>{t('gm_hide')}</button>}
      </div>)}
    {pick && <Invite kind={pick} close={() => setPick(null)} />}
  </>;
}

function Invite({ kind, close }) {
  const t = useT();
  const { rel } = useApp();
  const multi = kind === 'ludo';
  const [chosen, setChosen] = useState([]);
  const [friends, setFriends] = useState(null);
  const [search, setSearch] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    const ids = [...rel.friends];
    if (!ids.length) { setFriends([]); return; }
    read(supabase.from('profiles').select('id,display_name,username,is_bot').in('id', ids).order('display_name'))
      .then(rows => setFriends(rows.filter(p => !p.is_bot)))
      .catch(error => { setFriends(false); showError(error); });
  }, [rel.friends]);
  async function start(id) {
    setBusy(true);
    try {
      const match = multi ? await rpc('ludo_start', { p_friends:chosen })
        : await rpc('game_start', { p_other: id, p_kind: kind });
      location.hash = home + '/' + match;
    } catch (error) { setBusy(false); showError(error); }
  }
  function toggle(id) {
    if (!multi) start(id);
    else setChosen(chosen.includes(id) ? chosen.filter(p => p !== id) : [...chosen,id]);
  }
  return <Sheet title={t('gm_' + kind)} onClose={close} className="gm-picker">
    {multi && <button className="btn primary" disabled={busy || !chosen.length} onClick={() => start()}>{t('gm_invite',{ n:chosen.length })}</button>}
    <input autoFocus placeholder={t('search')} value={search} onChange={e => setSearch(e.target.value)} />
    {friends === false ? t('gm_unavailable') : !friends ? t('loading') : !friends.length ? t('gm_noFriends') : friends.filter(p =>
      (p.display_name + ' @' + p.username).toLowerCase().includes(search.toLowerCase())).map(p =>
      <button className="btn" aria-pressed={multi ? chosen.includes(p.id) : undefined}
        disabled={busy || (chosen.length === 3 && !chosen.includes(p.id))} key={p.id} onClick={() => toggle(p.id)}>{p.display_name} @{p.username}</button>)}
  </Sheet>;
}

// Poll only the open row. A hidden tab cancels the timer and any pending read.
function useOpponent(g, enabled, setGame) {
  useEffect(() => {
    if (!enabled) return;
    let timer, controller, delay = 5000;
    function schedule() {
      clearTimeout(timer);
      controller?.abort();
      if (!document.hidden) timer = setTimeout(check, delay);
    }
    async function check() {
      const request = controller = new AbortController();
      try {
        const row = await read(supabase.from(g.players ? 'ludo_games' : 'game_matches').select('*').eq('id', g.id).abortSignal(request.signal).single());
        if (request.signal.aborted) return;
        if (row.updated_at !== g.updated_at) {
          setGame({ ...g, ...row });
          return;
        }
      } catch (error) {
        if (request.signal.aborted) return;
        if (delay === 5000) showError(error);
      }
      delay = Math.min(30000, delay * 2);
      schedule();
    }
    schedule();
    document.addEventListener('visibilitychange', schedule);
    return () => {
      document.removeEventListener('visibilitychange', schedule);
      clearTimeout(timer);
      controller?.abort();
    };
  }, [g, enabled, setGame]);
}

function practice(kind, me, t, first = true) {
  if (kind === 'ludo') return soloLudo(me,t);
  return { kind, board: kind === 'chess' ? chess.START : empty(kind), turn: 'x', status: 'playing',
    x_id: first ? me : 'cpu', o_id: first ? 'cpu' : me,
    [first ? 'o' : 'x']: { display_name: t('gm_cpu') } };
}

// Migration 074 needs the new position and end condition from both clients.
function chessMove(g, text) {
  const after = chess.playUci(chess.parse(g.board), text);
  return { p_uci: text, p_fen: chess.fen(after), p_result: chess.result(after) };
}

function localMove(g, move) {
  if (g.kind === 'chess') {
    const { p_fen, p_result } = chessMove(g, move);
    const mate = p_result === 'checkmate';
    return { ...g, board: p_fen, history: [g.history, move].filter(Boolean).join(' '), previous: g,
      turn: other(g.turn), winner: mate ? g[g.turn + '_id'] : null,
      status: mate ? 'won' : p_result ? 'draw' : 'playing' };
  }
  const board = play(g.kind, g.board, move, g.turn);
  const end = result(g.kind, board);
  return { ...g, board, turn: other(g.turn), last_cell: landing(g.kind, g.board, move),
    status: !end ? 'playing' : end === 'draw' ? 'draw' : 'won', winner: end && g[end + '_id'] };
}

function Match({ id, me }) {
  const t = useT();
  const solo = id.startsWith('solo:') && kinds.includes(id.slice(5));
  const [g, setGame] = useState(() => solo ? practice(id.slice(5), me, t) : null);
  const [busy, setBusy] = useState(false);
  const [missing, setMissing] = useState(false);
  useEffect(() => {
    if (solo) return;
    let active = true;
    openMatch(id).then(row => {
      if (active) row ? setGame(row) : setMissing(true);
    }).catch(error => { setMissing(true); showError(error); });
    return () => { active = false; };
  }, [id, solo]);
  const [level, setLevel] = useState(2);
  const waiting = g && rank(g,me) === 1;
  useOpponent(g, !solo && waiting && !busy, setGame);
  useEffect(() => {
    if (!solo || !waiting || g.players) return;
    const timer = setTimeout(() => {
      const choice = g.kind === 'chess' ? chess.uci(chess.bestMove(chess.parse(g.board), level))
        : computerMove(g.kind, g.board, g.turn);
      setGame(localMove(g, choice));
    }, 450);
    return () => clearTimeout(timer);
  }, [solo, waiting, g, level]);

  async function move(cell) {
    if (busy || waiting || !playing(g)) return;
    if (solo) { setGame(localMove(g, cell)); return; }
    setBusy(true);
    try {
      const row = g.kind === 'chess'
        ? await rpc('game_chess_move', { p_match: id, ...chessMove(g, cell) })
        : await rpc('game_move', { p_match: id, p_cell: cell });
      setGame({ ...g, ...row });
    } catch (error) { showError(error); }
    finally { setBusy(false); }
  }
  async function sendLudo(action,args) {
    if (busy) return;
    setBusy(true);
    try {
      const row = await rpc(action, { p_game:id, ...args });
      setGame({ ...g, ...row });
    } catch (error) { showError(error); }
    finally { setBusy(false); }
  }
  const leave = t(g?.players ? 'gm_leave' : 'gm_resign');
  async function resign() {
    if (!await ask(t('gm_sure'), { confirm: leave })) return;
    setBusy(true);
    try {
      if (g.players) await rpc('ludo_leave', { p_game:id });
      else await rpc('game_resign', { p_match: id });
      location.hash = home;
    } catch (error) { setBusy(false); showError(error); }
  }

  return <>
    <AppHead title={t(g ? 'gm_' + g.kind : 'ma_games')} back={home} />
    {!g ? t(missing ? 'gm_missing' : 'loading') : <section className="card gm-match">
      {!g.players && <div className="row"><strong className="grow">{opponent(g, me, t)}</strong>
        {t('gm_you', { side: pieceName(g.kind, side(g, me), t) })}</div>}
      <h3 role="status">{status(g, me, t)}</h3>
      {g.players ? <Ludo g={g} me={me} solo={solo} busy={busy} send={sendLudo} setGame={setGame} /> :
        <Board me={me} g={g} move={playing(g) && !waiting && !busy ? move : null} />}
      {solo && g.kind === 'chess' && <div className="row">
        <select aria-label={t('gm_difficulty')} value={level} onChange={e => setLevel(+e.target.value)}>
          {[1,2,3].map(n => <option key={n} value={n}>{t('gm_level' + n)}</option>)}
        </select>
        <button className="btn" disabled={!(mine(g,me) ? g.previous?.previous : g.previous)}
          onClick={() => setGame(mine(g,me) ? g.previous.previous : g.previous)}>{t('gm_undo')}</button>
      </div>}
      {solo && !g.players && <div className="row">
        <button className="btn primary" onClick={() => setGame(practice(g.kind, me, t, g.x_id === me))}>{t('gm_again')}</button>
        <button className="btn" onClick={() => setGame(practice(g.kind, me, t, g.x_id !== me))}>{t('gm_switch')}</button>
      </div>}
      {!solo && rank(g,me) !== 2 && <button className="btn danger" disabled={busy} onClick={resign}>{leave}</button>}
    </section>}
  </>;
}

function Mini({ kind }) {
  const art = { ludo:'⚄', chess:'♞', four:'●●●●', tictactoe:'×○' };
  return <span aria-hidden="true" className={'gm-mini ' + kind}>{art[kind]}</span>;
}

function pieceName(kind, p, t) {
  if (kind === 'chess') return t(p === 'x' ? 'gm_white' : 'gm_black');
  if (p === '.') return t('gm_empty');
  return kind === 'four' ? t(p === 'x' ? 'gm_yellow' : 'gm_red') : p.toUpperCase();
}

function Board({ g, move, me }) {
  const t = useT();
  const { kind, board } = g;
  if (kind === 'chess') return <Chess g={g} move={move} flip={g.o_id === me} />;
  const line = g.status === 'won' && winLine(kind, board);
  const mark = i => line && line.includes(i) ? 'win' : g.last_cell === i ? 'last' : '';
  if (kind === 'four') return <div className="gm-board gm-four">
    {Array.from({ length: 7 }, (_, c) => {
      const cells = Array.from({ length: 6 }, (_, r) => r * 7 + c);
      return <button key={c} disabled={!move || board[c] !== '.'} onClick={() => move(c)}
        aria-label={t('gm_column', { col: c + 1, pieces: cells.map(i => pieceName(kind, board[i], t)).join(', ') })}>
        {cells.map(i => <span key={i} className={mark(i)} data-piece={board[i]} />)}
      </button>;
    })}
  </div>;
  return <div className="gm-board gm-tic">{[...board].map((p,i) =>
    <button key={i} className={mark(i)} data-piece={p} disabled={!move || p !== '.'} onClick={() => move(i)}
      aria-label={t('gm_cell', { row: 1 + Math.floor(i/3), col: 1 + i%3, piece: pieceName(kind, p, t) })}>
      {p === 'x' ? '×' : p === 'o' ? '○' : ''}
    </button>)}</div>;
}
