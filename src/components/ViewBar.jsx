import { useCallback, useEffect, useRef } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { useIdleTimeout } from '../lib/idleTimeout.js';
import { closeView, viewAs } from '../lib/viewAs.js';
import { Icon } from './Icons.jsx';

const IDLE_MS = 20 * 60 * 1000;
const LONGEST_MS = 2 * 60 * 60 * 1000;

/** Always on top during the owner's read-only view: whose account it is, that it's read-only, and the way out. */
export default function ViewBar() {
  const t = useT();
  const leaving = useRef(false);
  const exit = useCallback(async (reason = 'manual') => {
    if (leaving.current) return;
    leaving.current = true;
    // Leave either way: the database closes the view by itself too.
    await Promise.race([
      supabase.rpc('owner_view_as_end', { p_session: viewAs.session, p_reason: reason }).then(() => {}, () => {}),
      new Promise((done) => { setTimeout(done, 3000); }),
    ]);
    closeView();
  }, []);
  useEffect(() => {
    const timer = setTimeout(() => void exit('idle_timeout'), LONGEST_MS);
    return () => clearTimeout(timer);
  }, [exit]);
  useIdleTimeout(() => void exit('idle_timeout'), IDLE_MS, () => {
    void supabase.rpc('owner_view_as_touch', { p_session: viewAs.session }).then(({ data, error }) => {
      if (!error && data === false) void exit('idle_timeout');
    });
  });
  return (
    <div className="view-bar" role="status">
      <Icon name="eye" size={16} />
      <span>{t('viewAsViewing', { name: viewAs.name })} · {t('viewAsReadOnly')}</span>
      <button type="button" className="btn small" onClick={() => void exit()}>{t('viewAsExit')}</button>
    </div>
  );
}
