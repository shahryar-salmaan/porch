import { useEffect, useRef, useState } from 'react';
import { useApp } from '../../lib/live.js';
import { translate, useT } from '../../lib/i18n.jsx';
import { showError, toast } from '../../lib/feedback.jsx';
import { supabase } from '../../supabase.js';
import './games.css';

const home = '#/apps/games/';
const longest = 20 * 60_000;

// Mounted above the current page so Back does not end a search.
export default function QuickSearch() {
  const { gameSearch, setGameSearch } = useApp();
  const { kind, began } = gameSearch;
  const t = useT();
  const [found, setFound] = useState(null);
  const controls = useRef(null);
  const drag = useRef(null);

  useEffect(() => {
    let done = false, fresh = true, match, timer, ticket, misses = 0;
    const stopQueue = async () => {
      const { data, error } = await supabase.rpc('game_find_stop');
      if (error && !done) showError(error);
      return data;
    };
    function finish(play = false) {
      if (done) return;
      done = true;
      clearTimeout(timer);
      clearTimeout(deadline);
      ticket?.abort();
      setGameSearch(null);
      if (play && match) location.hash = home + match;
      stopQueue();
    }
    function offer(id) {
      if (done || match) return;
      if (location.hash === home + id) { finish(); return; }
      clearTimeout(timer);
      match = id;
      setFound(id);
      timer = setTimeout(async () => {
        if (done || location.hash === home + id) return;
        match = null;
        setFound(null);
        fresh = true;
        // Only ordinary quick games created by game_find are eligible here.
        const { error } = kind === 'ludo' ? await supabase.rpc('ludo_leave', { p_game:id })
          : await supabase.rpc('game_resign', { p_match:id });
        if (error) { showError(error); finish(); return; }
        find();
      }, 40_000);
    }
    async function find() {
      if (done || document.hidden || match || ticket) return;
      if (Date.now() - began >= longest) { finish(); return; }
      const request = ticket = new AbortController();
      const { data, error } = await supabase.rpc('game_find', { p_kind:kind, p_new:fresh }).abortSignal(request.signal);
      if (request.signal.aborted || done) return;
      ticket = null;
      if (error) {
        if (++misses >= 3) { showError(error); finish(); return; }
      } else {
        fresh = false;
        misses = 0;
        if (data) { offer(data); return; }
      }
      // The queue expires after 12 seconds. Board reads have their own slower backoff.
      timer = setTimeout(find, Date.now() - began < 60_000 ? 5000 : 10000);
    }
    async function visibility() {
      if (done || match) return;
      clearTimeout(timer);
      ticket?.abort();
      ticket = null;
      if (document.hidden) {
        const id = await stopQueue();
        if (id) offer(id);
      } else find();
    }
    function opened() {
      if (match && location.hash === home + match) finish();
    }
    const deadline = setTimeout(() => {
      toast(translate('gm_timeout'));
      finish();
    }, Math.max(0, began + longest - Date.now()));
    controls.current = finish;
    timer = setTimeout(find, 0);
    document.addEventListener('visibilitychange', visibility);
    window.addEventListener('hashchange', opened);
    return () => {
      done = true;
      ticket?.abort();
      clearTimeout(timer);
      clearTimeout(deadline);
      document.removeEventListener('visibilitychange', visibility);
      window.removeEventListener('hashchange', opened);
    };
  }, [kind, began, setGameSearch]);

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
