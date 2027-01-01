import { useEffect, useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { Avatar, PersonName } from '../Bits.jsx';
import { placeOf, seatAt, HOME, homeColumn, movable, pick, safe, seatsFor, soloTurn, spot, track, yards } from '../../lib/apps/ludo.js';

const colors = ['#e5484d','#2fa866','#f5b800','#3e63dd'];
const words = ['gm_red','gm_green','gm_yellow','gm_blue'];
const percent = x => (100*x/15) + '%';

export function soloLudo(me, t, count = 4) {
  const seats = seatsFor(count);
  const players = seats.map(i => i ? 'cpu' + i : me);
  const names = Object.fromEntries(players.map((p,i) => [p, i ? t('gm_bot', { n:i }) : t('gm_self')]));
  return { kind:'ludo', seats, players, names, pieces:Array(count*4).fill(-1), turn:0, sixes:0, status:'playing', out_players:[] };
}

function Table({ g, choices, act, mine }) {
  const t = useT();
  const spots = g.pieces.map((pos,i) => spot(placeOf(g.seats[Math.floor(i/4)], mine),i%4,pos));
  return <div className="gm-board gm-ludo">
    <svg viewBox="0 0 15 15" aria-hidden="true">
      {yards.map(([x,y],s) => <g key={s} fill={colors[seatAt(s,mine)]}>
        <rect x={x} y={y} width="6" height="6" rx=".4" />
        <rect x={x+1} y={y+1} width="4" height="4" rx=".4" fill="white" />
        {[0,1,2,3].map(k => <circle key={k} cx={x+2+k%2*2} cy={y+2+Math.floor(k/2)*2} r=".64" opacity=".23" />)}
        {homeColumn(s).map(([a,b]) => <rect key={a+','+b} x={a+.04} y={b+.04} width=".92" height=".92" rx=".15" />)}
        <path d="M6 6L7.5 7.5L6 9Z" transform={'rotate(' + s*90 + ' 7.5 7.5)'} />
      </g>)}
      {track.map(([x,y],i) => <g key={i} transform={'translate(' + x + ' ' + y + ')'}>
        <rect x=".04" y=".04" width=".92" height=".92" rx=".15" fill={i%13 ? '#fff' : colors[seatAt(i/13,mine)]} stroke="#d6cfc2" strokeWidth=".045" />
        {safe(i) && <path d="M.5 .09L.62 .36L.94 .4L.7 .59L.77 .9L.5 .74L.23 .9L.3 .59L.06 .4L.38 .36Z" fill={i%13 ? '#b2a796' : '#fff'} />}
      </g>)}
    </svg>
    {g.pieces.map((pos,i) => {
      const p = Math.floor(i/4), k = i%4, seat = g.seats[p];
      const [x,y] = spots[i];
      const stack = spots.flatMap(([a,b],j) => a === x && b === y ? [j] : []);
      const shift = (stack.indexOf(i)-(stack.length-1)/2) * Math.min(.26,.7/stack.length);
      const enabled = p === g.turn && choices.includes(k);
      const label = t('gm_piece', { color:t(words[seat]), n:k+1, pos:position(pos,t) });
      return <button className="gm-token" key={seat + ':' + k} aria-label={label} disabled={!enabled} onClick={() => act(k)}
        style={{ left:percent(x+shift), top:percent(y+shift/2), background:colors[seat], width:percent(pos === HOME ? .32 : pos < 0 ? 1.25 : .9) }}>
        {pos !== HOME && k+1}
      </button>;
    })}
  </div>;
}

function position(pos,t) {
  return pos < 0 ? t('gm_yard') : pos === HOME ? t('gm_home') : t('gm_step',{ n:pos });
}

export function Ludo({ g, me, solo, busy, send, setGame }) {
  const t = useT();
  const roll = g.tumbling || g;
  const { turn, players, seats, pieces, dice, names } = g;
  const playing = g.status === 'playing' && !g.out_players.includes(me);
  const mine = players[turn] === me;
  const enabled = playing && mine && !busy;
  const choices = enabled ? movable(pieces,turn,dice) : [];
  const [now, setNow] = useState(Date.now);
  const skipAt = g.quick || g.coins_state === 'on' ? NaN : Date.parse(g.updated_at) + 12*3600000;
  useEffect(() => {
    if (solo || mine || !playing || !Number.isFinite(skipAt) || now >= skipAt) return;
    const timer = setTimeout(() => setNow(Date.now()), Math.max(1,skipAt-Date.now()));
    return () => clearTimeout(timer);
  }, [skipAt, now, solo, mine, playing]);
  useEffect(() => {
    if (!solo || mine || !playing) return;
    const timer = setTimeout(() => setGame(soloTurn(g, pick(pieces,seats,turn,dice))), 450);
    return () => clearTimeout(timer);
  }, [solo, mine, playing, g, setGame, dice, pieces, seats, turn]);
  function act(k) {
    if (!enabled) return;
    if (solo) setGame(soloTurn(g,k));
    else send(dice ? 'ludo_move' : 'ludo_roll', dice ? { p_piece:k } : {});
  }
  return <>
    <div className="gm-seats">{players.map((p,i) =>
      <div className="gm-seat" key={p} style={{ borderColor:colors[seats[i]] }} aria-current={playing && i === turn}>
        {g.profiles?.[p] && <Avatar profile={g.profiles[p]} size={24} />}
        <span className="ellipsis">{p === me ? t('gm_self') : g.profiles?.[p] ? <PersonName profile={g.profiles[p]} /> : names[p] || t('gm_friend')} · {t(words[seats[i]])}</span>
        {g.out_players.includes(p) && t('gm_out')}
      </div>)}</div>
    <Table g={g} mine={seats[players.indexOf(me)]} choices={choices} act={act} />
    <div className="row" aria-live="polite">
      {roll.last_roll && <span className="row">
        <b aria-hidden="true" className={g.tumbling ? 'gm-die rolling' : 'gm-die'}>{'⚀⚁⚂⚃⚄⚅'[roll.last_roll-1]}</b>
        {t('gm_rolled', { color:t(words[seats[roll.last_by]]), n:roll.last_roll })}
      </span>}
      {enabled && !dice && <button className="btn primary" onClick={() => act()}>{t('gm_roll')}</button>}
      {playing && !mine && now >= skipAt && <button disabled={busy} className="btn" onClick={() => send('ludo_skip',{})}>{t('gm_skip')}</button>}
      {choices.map(k => <button className="btn" key={k} onClick={() => act(k)}>
        {t('gm_move', { n:k+1, pos:position(pieces[turn*4+k],t) })}</button>)}
    </div>
    <p className="muted small">{t('gm_rules')}</p>
    {solo && <div className="row">
      <select aria-label={t('gm_players')} value={players.length} onChange={e => setGame(soloLudo(me,t,+e.target.value))}>
        {[2,3,4].map(n => <option key={n} value={n}>{t('gm_count',{ n })}</option>)}
      </select>
      <button className="btn" onClick={() => setGame(soloLudo(me,t,players.length))}>{t('gm_again')}</button>
    </div>}
  </>;
}
