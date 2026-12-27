import { useEffect, useState } from 'react';
import { noteFollow } from '../lib/friends.js';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';

/**
 * Friends, Followers and Following of a profile, in tabs with a search box.
 * Each person's privacy settings decide what shows (the database enforces it;
 * here we only explain why a list is hidden). On your own profile you can
 * remove a follower or unfollow someone.
 */
export function PeopleLists({ profile, start, mine, owned, canSee, isFriend, meId, onChanged, onClose }) {
  const t = useT();
  const tabs = profile.is_page || profile.is_bot ? ['followers', 'following'] : ['friends', 'followers', 'following'];
  const [tab, setTab] = useState(tabs.includes(start) ? start : 'followers');
  const [lists, setLists] = useState({});
  const [failed, setFailed] = useState({});
  const [q, setQ] = useState('');
  const [followed, setFollowed] = useState(null); // whom you follow or asked to; null until known
  const [busy, setBusy] = useState(null);
  useEffect(() => {
    if (!mine) return undefined;
    let alive = true;
    supabase.from('follows').select('followee').eq('follower', meId).order('created_at', { ascending: false }).limit(1000)
      .then(({ data }) => { if (alive && data) setFollowed(new Set(data.map((f) => f.followee))); });
    return () => { alive = false; };
  }, [mine, meId]);
  const followBack = async (person) => {
    setBusy(person.id);
    const { error } = await supabase.from('follows').insert({ follower: meId, followee: person.id });
    setBusy(null);
    if (error) return showError(error, /row-level security/.test(error.message) ? t('cantFollow') : null);
    noteFollow(person.id, person.is_private ? 'requested' : 'following');
    setFollowed((old) => new Set([...old, person.id]));
    setLists((l) => ({ ...l, following: undefined }));
    if (person.is_private) toast(t('followRequested'));
    onChanged?.();
  };
  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onClose]);

  const hidden = (k) => {
    if (owned) return false;
    if (!canSee) return true;
    const v = (k === 'friends' ? profile.friends_list_visibility : profile.follows_list_visibility) || 'everyone';
    return v === 'only_me' || (v === 'friends' && !isFriend);
  };

  useEffect(() => {
    if (hidden(tab) || lists[tab]) return;
    let alive = true;
    (async () => {
      let res;
      if (tab === 'friends') res = await supabase.rpc('profile_friends', { p_profile: profile.id });
      else {
        const other = tab === 'followers' ? 'follower' : 'followee';
        const self = tab === 'followers' ? 'followee' : 'follower';
        const r = await supabase.from('follows').select(`p:profiles!follows_${other}_fkey(*)`)
          .eq(self, profile.id).eq('status', 'accepted').order('created_at', { ascending: false }).limit(1000);
        res = { data: (r.data || []).map((x) => x.p).filter(Boolean), error: r.error };
      }
      if (!alive) return;
      if (res.error) { setFailed((f) => ({ ...f, [tab]: true })); showError(res.error); }
      else setLists((l) => ({ ...l, [tab]: res.data || [] }));
    })();
    return () => { alive = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tab, profile.id]);

  const act = async (person) => {
    const removing = tab === 'followers';
    if (!(await ask(t(removing ? 'removeFollowerQ' : 'unfollowQ', { name: person.display_name }), { confirm: t(removing ? 'remove' : 'unfollowWord') }))) return;
    const { error } = removing
      ? await supabase.from('follows').delete().match({ follower: person.id, followee: meId })
      : await supabase.from('follows').delete().match({ follower: meId, followee: person.id });
    if (error) return showError(error);
    setLists((l) => ({ ...l, [tab]: (l[tab] || []).filter((x) => x.id !== person.id) }));
    if (!removing) noteFollow(person.id, null);
    if (!removing) setFollowed((old) => old && new Set([...old].filter((id) => id !== person.id)));
    onChanged?.();
  };

  const all = lists[tab];
  const needle = q.trim().toLowerCase();
  const shown = all && (needle ? all.filter((p) => p.display_name.toLowerCase().includes(needle) || p.username.toLowerCase().includes(needle)) : all);

  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card people-lists" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={profile.display_name}>
        <div className="row between">
          <h3>{profile.display_name}</h3>
          <button className="icon-btn" onClick={onClose} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
        </div>
        <div className="segmented">
          {tabs.map((k) => (
            <button key={k} className={tab === k ? 'on' : ''} onClick={() => { setTab(k); setQ(''); }}>{t(`list_${k}`)}</button>
          ))}
        </div>
        {hidden(tab) ? (
          <p className="muted people-empty"><Icon name="lock" size={18} /> {t('listPrivate')}<br />
            <span className="small">{canSee ? t('listPrivateChose', { name: profile.display_name }) : t('listPrivateFollow', { name: profile.display_name })}</span></p>
        ) : (
          <>
            <input className="people-search" type="search" value={q} placeholder={t('search')} onChange={(e) => setQ(e.target.value.slice(0, 40))} />
            {!all ? (
              <p className="muted people-empty">{failed[tab] ? t('listFailed') : t('loading')}</p>
            ) : shown.length === 0 ? (
              <p className="muted people-empty">{needle ? t('noOneFound') : t(`listEmpty_${tab}`)}</p>
            ) : shown.map((p) => (
              <div key={p.id} className="person">
                <a className="grow person-link" href={`#/u/${encodeURIComponent(p.username)}`} onClick={onClose}>
                  <Avatar profile={p} size={44} />
                  <span className="grow">
                    <strong>{p.display_name}</strong> <NameBadges profile={p} />
                    <span className="muted small block">@{p.username}</span>
                  </span>
                </a>
                {mine && tab === 'followers' && !p.is_bot && followed && !followed.has(p.id) ? (
                  <>
                    <button className="btn small primary" disabled={busy === p.id} onClick={() => followBack(p)}>{t('followBack')}</button>
                    <button className="icon-btn small" aria-label={t('remove')} title={t('remove')} onClick={() => act(p)}><Icon name="close" size={16} /></button>
                  </>
                ) : mine && tab !== 'friends' && (
                  <button className="btn small" onClick={() => act(p)}>{t(tab === 'followers' ? 'remove' : 'followingBtn')}</button>
                )}
              </div>
            ))}
          </>
        )}
      </div>
    </div>
  );
}
