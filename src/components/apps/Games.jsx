import { useEffect, useState } from 'react';
import { supabase } from '../../supabase.js';
import { useApp } from '../../lib/live.js';
import { useT } from '../../lib/i18n.jsx';
import { ask, showError } from '../../lib/feedback.jsx';
import { Avatar, NameBadges } from '../Bits.jsx';
import { mustGiveUp, rolledSince } from '../../lib/apps/ludo.js';
import { chessRequest, claimTime, coinsOpen, lines, computerMove, empty, landing, other, play, result, winLine } from '../../lib/apps/games.js';
import { AppHead, Sheet } from './Shared.jsx';
import * as chess from '../../lib/apps/chess.js';
import { Chess } from './Chess.jsx';
import { Ludo, soloLudo } from './Ludo.jsx';
import './games.css';

const kinds = ['ludo', 'chess', 'tictactoe', 'four'];
const home = '#/apps/games';
const fields = 'x:profiles!game_matches_x_id_fkey(id,display_name,avatar_url,verified),o:profiles!game_matches_o_id_fkey(id,display_name,avatar_url,verified)';
const matches = (me, columns = '*') => supabase.from('game_matches').select(columns + ',' + fields)
  .or(`x_id.eq.${me},o_id.eq.${me}`);
async function read(query) {
  const { data, error } = await query;
  if (error) throw error;
  return data;
}
const rpc = (name, args) => read(supabase.rpc(name, args));
const ludos = (me, columns = '*') => supabase.from('ludo_games').select(columns).contains('players', [me]);
async function withNames(rows) {
  if (!rows.length) return [];
  const ids = [...new Set(rows.flatMap(g => g.players))];
  const people = await read(supabase.from('profiles').select('id,display_name,avatar_url,verified').in('id',ids));
  const profiles = Object.fromEntries(people.map(p => [p.id,p]));
  const names = Object.fromEntries(people.map(p => [p.id,p.display_name]));
  return rows.map(g => ({ ...g, kind:'ludo', profiles, names }));
}
async function openMatch(id, me) {
  const match = await read(matches(me).eq('id', id).maybeSingle());
  if (match) return match;
  return (await withNames(await read(ludos(me).eq('id', id))))[0];
}
async function listGames(me) {
  const latest = (query,n) => read(query.order('updated_at', { ascending:false }).limit(n));
  // Leave boards, pieces and the full chess history out of the lobby.
  const common = 'id,moves,coins,coins_state,turn,status,winner,hidden_by,updated_at';
  const [games, ludo] = await Promise.all([
    latest(matches(me, common + ',kind,x_id,o_id'),60),
    latest(ludos(me, common + ',players,out_players,rolled,last_roll'),40),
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

function Rival({ g, me }) {
  const t = useT();
  const profile = g.players ? g.profiles[g.players.find(id => id !== me)] : g[other(side(g, me))];
  if (!profile?.id) return <strong>{opponent(g, me, t)}</strong>;
  return <div className="row grow gm-rival">
    <Avatar profile={profile} size={36} />
    <strong className="ellipsis">{g.players?.length > 2 ? opponent(g, me, t) :
      <>{profile.display_name}<NameBadges profile={profile} /></>}</strong>
  </div>;
}

export default function Games({ sub }) {
  const { me } = useApp();
  return sub ? <Match key={sub} id={sub} me={me.id} /> : <Lobby me={me.id} />;
}

function Lobby({ me }) {
  const t = useT();
  const { setGameSearch, gameSearch } = useApp();
  const [invite, setInvite] = useState(null);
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
    <section className="gm-cards">{kinds.map(kind =>
      <button key={kind} className="card" onClick={() => setPick(kind)}>
        <Mini kind={kind} />{t('gm_' + kind)}
      </button>)}</section>
    {pick && <Sheet title={t('gm_' + pick)} onClose={() => setPick(null)} className="gm-picker">
      <button autoFocus className="btn" onClick={() => { setInvite(pick); setPick(null); }}>{t('gm_friends')}</button>
      <a className="btn" href={home + '/solo:' + pick}>{t('gm_solo')}</a>
      <button className="btn" disabled={!!gameSearch} onClick={() => {
        setGameSearch({ kind:pick, profile:me, began:Date.now() });
        setPick(null);
      }}>{t('gm_quick')}</button>
    </Sheet>}
    <h3>{t('gm_matches')}</h3>
    {games === false ? t('gm_missing') : !games ? t('loading') : !games.length ? <p className="muted">{t('gm_none')}</p> : games.map(g =>
      <div className="row card" key={g.id}>
        <a className="grow row gm-summary" href={home + '/' + g.id}>
          <div className="grow"><Rival g={g} me={me} /><div className="small">{t('gm_' + g.kind)} · {status(g, me, t)}</div><Coins g={g} me={me} /></div>
        </a>
        {rank(g,me) === 2 && <button className="btn small" onClick={() => hide(g)}>{t('gm_hide')}</button>}
      </div>)}
    {invite && <Invite kind={invite} close={() => setInvite(null)} />}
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
    read(supabase.from('profiles').select('id,display_name,username,is_bot,avatar_url,verified').in('id', ids).order('display_name'))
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
    <input aria-label={t('search')} autoFocus placeholder={t('search')} value={search} onChange={e => setSearch(e.target.value)} />
    {friends === false ? t('gm_unavailable') : !friends ? t('loading') : !friends.length ? t('gm_noFriends') : friends.filter(p =>
      (p.display_name + ' @' + p.username).toLowerCase().includes(search.toLowerCase())).map(p =>
      <button className="btn" aria-pressed={multi ? chosen.includes(p.id) : undefined}
        disabled={busy || (chosen.length === 3 && !chosen.includes(p.id))} key={p.id} onClick={() => toggle(p.id)}><Avatar profile={p} size={32} />{p.display_name}<NameBadges profile={p} /> @{p.username}</button>)}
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
        // Most checks find no change. Don't download the board or chess history again then.
        const table = g.players ? 'ludo_games' : 'game_matches';
        const fetchRow = columns => read(supabase.from(table).select(columns).eq('id', g.id)
          .abortSignal(request.signal).single());
        const change = await fetchRow(g.quick ? 'updated_at,said,coins_state,coins' : 'updated_at,coins_state,coins');
        if (request.signal.aborted) return;
        const changed = (g.quick && change.said?.at !== g.said?.at) ||
          change.coins_state !== g.coins_state || change.coins !== g.coins;
        if (change.updated_at !== g.updated_at || changed) {
          const row = change.updated_at === g.updated_at ? change : await fetchRow('*');
          if (request.signal.aborted) return;
          if (g.players && change.updated_at !== g.updated_at && rolledSince(g, row) != null) {
            setGame({ ...g, tumbling: row });
            return;
          }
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

function localMove(g, move) {
  if (g.kind === 'chess') {
    const after = chess.playUci(chess.parse(g.board), move);
    const end = chess.result(after);
    const mate = end === 'checkmate';
    return { ...g, board: chess.fen(after), history: [g.history, move].filter(Boolean).join(' '), previous: g,
      turn: other(g.turn), winner: mate ? g[g.turn + '_id'] : null,
      status: mate ? 'won' : end ? 'draw' : 'playing' };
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
    openMatch(id, me).then(row => {
      if (active) row ? setGame(row) : setMissing(true);
    }).catch(error => { setMissing(true); showError(error); });
    return () => { active = false; };
  }, [id, solo, me]);
  const [level, setLevel] = useState(2);
  const waiting = g && rank(g,me) === 1;
  const updating = busy || !!g?.tumbling;
  const locked = updating || coinsOpen(g);
  useOpponent(g, !solo && g && rank(g,me) !== 2 && !updating, setGame);
  useEffect(() => {
    if (!g?.tumbling) return;
    const timer = setTimeout(() => setGame({ ...g, ...g.tumbling, tumbling:null }), 550);
    return () => clearTimeout(timer);
  }, [g]);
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
        ? await rpc('game_chess_move', chessRequest(id, cell))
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
  const giveUp = g?.players && mustGiveUp(g);
  const leave = t(giveUp ? 'gm_giveUp' : g?.players ? 'gm_leave' : 'gm_resign');
  async function resign() {
    if (!await ask(t(giveUp ? 'gm_forfeit' : 'gm_sure'), { confirm: leave })) return;
    setBusy(true);
    try {
      if (g.players) await rpc(giveUp ? 'ludo_give_up' : 'ludo_leave', { p_game:id });
      else await rpc('game_resign', { p_match: id });
      setGame(await openMatch(id, me));
      setBusy(false);
    } catch (error) { setBusy(false); showError(error); }
  }

  return <>
    <AppHead title={t(g ? 'gm_' + g.kind : 'ma_games')} back={home} />
    {!g ? t(missing ? 'gm_missing' : 'loading') : <section className="card gm-match">
      {!g.players && <div className="row"><Rival g={g} me={me} />
        {t('gm_you', { side: pieceName(g.kind, side(g, me), t) })}</div>}
      <Coins g={g} me={me} />
      <h3 role="status">{status(g, me, t)}</h3>
      {g.players ? <Ludo g={g} me={me} solo={solo} busy={locked} send={sendLudo} setGame={setGame} /> :
        <Board me={me} g={g} move={playing(g) && !waiting && !locked ? move : null} />}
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
      {!solo && g.quick && <QuickLines g={g} me={me} />}
      {!solo && waiting && !locked && <Claim g={g} me={me} onChange={setGame} />}
      {!solo && rank(g,me) !== 2 && <button className="btn danger" disabled={updating} onClick={resign}>{leave}</button>}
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

// coin_match_info() contains account limits and balance only. Settlement is on the match itself.
function Coins({ g, me }) {
  const t = useT();
  if (!g.coins || !g.coins_state || (g.coins_state === 'asked' && !coinsOpen(g))) return null;
  const n = t.num(g.coins);
  const name = g.winner === me ? t('gm_self') : opponent(g,me,t);
  return <div className="gm-coins small">
    {t(g.coins_state === 'asked' ? 'gm_pending' : 'gm_coins', { n })}
    {g.coins_state === 'won' && <strong>{t('gm_paid', { name, n:t.num(2*g.coins) })}</strong>}
    {g.coins_state === 'back' && <strong>{t('gm_back', { n })}</strong>}
  </div>;
}

function Claim({ g, me, onChange }) {
  const t = useT();
  const at = claimTime(g);
  const [now, setNow] = useState(Date.now);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!at || at <= now) return;
    const timer = setTimeout(() => setNow(Date.now()), Math.max(1, at - Date.now()));
    return () => clearTimeout(timer);
  }, [at, now]);
  async function claim() {
    setBusy(true);
    try {
      await rpc('game_claim', { p_game:g.id });
      onChange(await openMatch(g.id, me));
    } catch (error) { showError(error); }
    finally { setBusy(false); }
  }
  return at && now >= at ? <button className="btn" disabled={busy} onClick={claim}>{t('gm_claim')}</button> : null;
}

function QuickLines({ g, me }) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  const [sent, setSent] = useState(null);
  const label = line => t(line === 'again' ? 'gm_rematch' : 'gm_' + line);
  const last = sent && sent.previous === g.said?.at ? sent : g.said;
  async function say(line) {
    setBusy(true);
    try {
      await rpc('game_say', { p_game:g.id, p_say:line });
      setSent({ by:me, say:line, previous:g.said?.at });
    } catch (error) { showError(error); }
    finally { setBusy(false); }
  }
  return <div className="gm-lines">
    <div role="status">{lines.includes(last?.say) &&
      <><strong>{last.by === me ? t('gm_self') : opponent(g,me,t)}</strong> · {label(last.say)}</>}</div>
    <details>
      <summary>{t('gm_say')}</summary>
      <div className="row">{lines.map(line =>
        <button key={line} disabled={busy} className="btn small" onClick={() => say(line)}>{label(line)}</button>)}</div>
    </details>
  </div>;
}
