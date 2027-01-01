import { useEffect, useRef, useState } from 'react';
import { useApp } from '../../lib/live.js';
import { translate, useT } from '../../lib/i18n.jsx';
import { showError, toast } from '../../lib/feedback.jsx';
import { supabase } from '../../supabase.js';
import { startSearch } from '../../lib/apps/quickSearch.js';
import './games.css';

const home = '#/apps/games/';
async function read(request) {
  const { data, error } = await request;
  if (error) throw error;
  return data;
}

// A different tab or phone can have used this profile's queue. Never resign
// a Coin match, a game already entered, or an unrelated match returned by Stop.
async function leaveOffer(kind, profile, id, opened) {
  const ludo = kind === 'ludo';
  const row = await read(supabase.from(ludo ? 'ludo_games' : 'game_matches')
    .select(ludo ? 'players,rolled' : 'x_id,o_id,moves,kind')
    .eq('id', id).eq('quick', true).eq('status', 'playing').eq('coins', 0).maybeSingle());
  if (!row || opened.has(id) || location.hash === home + id) return;
  if (ludo) {
    const seat = row.players.indexOf(profile);
    if (seat < 0 || (row.rolled & (1 << seat))) return;
    await read(supabase.rpc('ludo_leave', { p_game:id }));
  } else {
    if (row.kind !== kind || (row.x_id !== profile && row.o_id !== profile)) return;
    if (row.moves > (row.x_id === profile ? 0 : 1)) return;
    await read(supabase.rpc('game_resign', { p_match:id }));
  }
}

// Mounted above the current page so Back does not end a search.
export default function QuickSearch() {
  const { gameSearch, setGameSearch } = useApp();
  const { kind, began } = gameSearch;
  const t = useT();
  const [found, setFound] = useState(null);
  const controls = useRef(null);
  const drag = useRef(null);

  useEffect(() => {
    const search = startSearch({
      began,
      find: (fresh, signal) => read(supabase.rpc('game_find', { p_kind:kind, p_new:fresh }).abortSignal(signal)),
      stop: () => read(supabase.rpc('game_find_stop')),
      leave: (id, opened) => leaveOffer(kind, gameSearch.profile, id, opened),
      offer: setFound,
      hidden: () => document.hidden,
      error: showError,
      close(reason, id) {
        if (reason === 'timeout') toast(translate('gm_timeout'));
        if (reason === 'play' && id) location.hash = home + id;
        setGameSearch(null);
      },
    });
    const opened = () => {
      if (location.hash.startsWith(home)) search.opened(location.hash.slice(home.length));
    };
    opened();
    controls.current = play => search.finish(play ? 'play' : 'stop');
    const { visibility } = search;
    document.addEventListener('visibilitychange', visibility);
    window.addEventListener('hashchange', opened);
    return () => {
      search.dispose();
      document.removeEventListener('visibilitychange', visibility);
      window.removeEventListener('hashchange', opened);
    };
  }, [kind, began, gameSearch.profile, setGameSearch]);

  function move(e) {
    if (!drag.current) return;
    const panel = e.currentTarget.parentElement;
    const x = Math.min(window.innerWidth - panel.offsetWidth, e.clientX - drag.current.x);
    const y = Math.min(window.innerHeight - panel.offsetHeight, e.clientY - drag.current.y);
    Object.assign(panel.style, { left: Math.max(0,x)+'px', top:Math.max(0,y)+'px', bottom:'auto', right:'auto' });
  }
  return <aside className="gm-search card">
    <div role="status" onPointerDown={e => {
      const rect = e.currentTarget.parentElement.getBoundingClientRect();
      drag.current = { x:e.clientX-rect.left, y:e.clientY-rect.top };
      e.currentTarget.setPointerCapture(e.pointerId);
    }} onPointerMove={move} onLostPointerCapture={() => { drag.current = null; }}>
      <strong>{t('gm_' + kind)}</strong>
      <div className="small">{t(found ? 'gm_found' : 'gm_looking')}</div>
    </div>
    {found && <button className="btn primary small" onClick={() => controls.current(true)}>{t('gm_play')}</button>}
    <button className="btn small" onClick={() => controls.current()}>{t(found ? 'close' : 'gm_stop')}</button>
  </aside>;
}
