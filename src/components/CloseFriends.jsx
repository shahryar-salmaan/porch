import { useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { Avatar, LoadFailed } from './Bits.jsx';
import { Icon } from './Icons.jsx';

// Your Close friends list (stories shared with "Close friends" go only to them).
// Only you can see the list. Tick friends to add them; changes save at once.
export default function CloseFriendsEditor({ onClose }) {
  const { me, rel } = useApp();
  const t = useT();
  const [people, setPeople] = useState(null);
  const [chosen, setChosen] = useState(new Set());
  const [q, setQ] = useState('');
  const [failed, setFailed] = useState(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const ids = [...rel.friends].slice(0, 1000);
    Promise.all([
      ids.length
        ? supabase.from('profiles').select('id, username, display_name, avatar_url, verified').in('id', ids).order('display_name')
        : Promise.resolve({ data: [] }),
      supabase.from('close_friends').select('friend_id').eq('owner_id', me.id),
    ]).then(([p, c]) => {
      setFailed(p.error || c.error || null);
      if (p.error || c.error) return; // never show the list as empty when it isn't
      setPeople(p.data || []);
      setChosen(new Set((c.data || []).map((r) => r.friend_id)));
    });
  }, [me.id, rel.friends, attempt]);

  async function toggle(p) {
    const on = chosen.has(p.id);
    const next = new Set(chosen);
    if (on) next.delete(p.id); else next.add(p.id);
    setChosen(next);
    const { error } = on
      ? await supabase.from('close_friends').delete().match({ owner_id: me.id, friend_id: p.id })
      : await supabase.from('close_friends').insert({ owner_id: me.id, friend_id: p.id });
    if (error) { setChosen(chosen); showError(error); }
  }

  const shown = (people || []).filter((p) => !q || p.display_name.toLowerCase().includes(q.toLowerCase()) || p.username.includes(q.toLowerCase()));
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card send-sheet" role="dialog" aria-label={t('closeFriends')} onClick={(e) => e.stopPropagation()}>
        <div className="row">
          <h3 className="grow">{t('closeFriends')} {chosen.size > 0 && <span className="muted small">· {t.num(chosen.size)}</span>}</h3>
          <button className="btn icon-only" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button>
        </div>
        <p className="muted small">{t('closeFriendsHelp')}</p>
        <input className="input" placeholder={t('searchFriends')} value={q} onChange={(e) => setQ(e.target.value)} />
        <div className="send-list">
          {!people && failed && <LoadFailed error={failed} onRetry={() => setAttempt((n) => n + 1)} />}
          {!people && !failed && <ListLoading />}
          {people?.length === 0 && <p className="muted small">{t('noFriendsYet')}</p>}
          {shown.map((p) => (
            <button type="button" key={p.id} className={`friend-pick ${chosen.has(p.id) ? 'on' : ''}`} onClick={() => toggle(p)}>
              <Avatar profile={{ ...p, id: null }} size={36} /> <span className="grow ellipsis">{p.display_name}</span>
              <Icon name={chosen.has(p.id) ? 'checkCircle' : 'plus'} size={20} />
            </button>
          ))}
        </div>
      </div>
    </div>
  );
}
