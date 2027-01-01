import { useEffect, useMemo, useRef, useState } from 'react';
import { useT } from '../../lib/i18n.jsx';
import { parse, name, uci, legal, white, inCheck, slides, taken, lead } from '../../lib/apps/chess.js';
import { Sheet } from './Shared.jsx';

// Original silhouettes in a common 40-unit square.
const shapes = {
  p: 'M12 30 Q17 24 16 19 A7 7 0 1 1 24 19 Q23 24 28 30 Z',
  r: 'M11 30 L13 16 9 13 V6 H14 V10 H18 V6 H22 V10 H26 V6 H31 V13 L27 16 29 30 Z M13 16 H27',
  b: 'M10 30 Q16 26 14 23 Q5 15 20 5 Q35 15 26 23 Q24 26 30 30 Z M15 24 H25 M17 18 L24 10',
  k: 'M20 3 V13 M15 7 H25 M11 30 Q11 25 7 20 Q3 10 14 13 L20 17 26 13 Q37 10 33 20 Q29 25 29 30 Z M11 25 Q20 22 29 25 M20 17 V23',
  q: 'M10 30 L5 11 13 19 12 8 18 17 20 5 22 17 28 8 27 19 35 11 30 30 Z M10 25 Q20 22 30 25',
  n: 'M11 30 Q22 22 20 17 L11 23 6 19 13 9 13 4 19 8 Q31 7 31 30 Z M14 14 H15 M22 10 Q28 14 27 24',
};
function Piece({ c, style }) {
  return <svg viewBox="0 0 40 40" aria-hidden="true" style={style}
    fill={white(c) ? '#fffdf6' : '#282321'} stroke={white(c) ? '#282321' : '#fff5dc'}
    strokeWidth="1.6" strokeLinejoin="round" strokeLinecap="round">
    <path d={shapes[c.toLowerCase()]} /><path d="M10 30 H30 L33 35 H7 Z" />
  </svg>;
}

export function Chess({ g, move, flip }) {
  const t = useT();
  const pos = useMemo(() => parse(g.board), [g.board]);
  const options = useMemo(() => legal(pos), [pos]);
  const [from, select] = useState(null);
  const [promos, promote] = useState(null);
  const previous = useRef(null);
  const last = g.history?.split(' ').at(-1);
  const moved = useMemo(() => slides(previous.current, pos, last), [pos, last]);
  useEffect(() => {
    previous.current = pos;
    select(null);
    promote(null);
  }, [pos]);
  const check = g.status === 'won' || (g.status === 'playing' && inCheck(pos));
  function choose(i) {
    if (!move) return;
    const targets = options.filter(m => m.from === from && m.to === i);
    if (targets.length > 1) promote(targets);
    else if (targets.length) move(uci(targets[0]));
    else select(from === i ? null : i);
  }
  function captures(w) {
    const points = lead(pos,w);
    return <div className="gm-taken">{taken(pos,w).map((c,i) => <Piece c={c} key={i} />)}{points > 0 && '+' + points}</div>;
  }
  return <>
    {check && <strong>{t(g.status === 'won' ? 'gm_mate' : 'gm_check')}</strong>}
    {captures(flip)}
    <div className="gm-board gm-chess">
      {pos.board.map((_, index) => {
        const i = flip ? 63-index : index, c = pos.board[i];
        const target = options.some(m => m.from === from && m.to === i);
        const label = c === '.' ? t('gm_empty') : t(white(c) ? 'gm_white' : 'gm_black') + ' ' + t('gm_' + c.toLowerCase());
        const origin = moved[i], sign = flip ? -100 : 100;
        const style = origin == null ? {} : { '--dx': (origin%8-i%8)*sign+'%', '--dy': (Math.floor(origin/8)-Math.floor(i/8))*sign+'%' };
        return <button key={i} aria-label={name(i) + ' ' + label} aria-pressed={from === i}
          disabled={!move || !(target || options.some(m => m.from === i))}
          onClick={() => choose(i)} data-dark={(i + Math.floor(i/8)) % 2}
          className={check && c === (pos.w ? 'K' : 'k') ? 'check' : last?.includes(name(i)) ? 'recent' : ''}>
          {c !== '.' && <Piece key={g.board} c={c} style={style} />}
          {target && <i className={c === '.' ? 'dot' : 'ring'} />}
          {index%8 === 0 && <small>{name(i)[1]}</small>}
          {index >= 56 && <small className="file">{name(i)[0]}</small>}
        </button>;
      })}
    </div>
    {captures(!flip)}
    {promos && <Sheet title={t('gm_promote')} onClose={() => promote(null)}>
      {promos.map(m => <button className="btn" key={m.promo} onClick={() => { promote(null); move?.(uci(m)); }}>{t('gm_' + m.promo)}</button>)}
    </Sheet>}
  </>;
}
