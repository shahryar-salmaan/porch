import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { normalize } from '../lib/posts.js';
import { fetchBadges, friendlyError } from '../lib/util.js';
import { useLook } from '../lib/looks.js';
import { Avatar, BadgeList, FeedPresenceContext, NameBadges, PersonName, StatusLine, avatarColor, CoverPhoto } from './Bits.jsx';
import { About } from './ProfileAbout.jsx';
import { testBadges } from '../lib/tests.js';
import HighlightsRow from './Highlights.jsx';
import PostCard from './PostCard.jsx';
import { PostsOrReposts } from './Feed.jsx';
import ShopEffect from './ShopEffect.jsx';
import { Icon } from './Icons.jsx';

const PAGE = 20;
const toItem = (r, x = {}) => ({ key: `p${r.id}`, post: { ...normalize(r), quoteOf: r.quote_hidden ? -1 : r.quote_of || null }, at: r.created_at, repostedBy: null, ...x });

/**
 * "View as": your own profile the way other people see it (database update 135). The database picks what is
 * shown; nothing can be pressed in it. (The owner's "See as them" is another thing: src/lib/viewAs.js.)
 */
export default function ProfilePreview({ profile, counts, onClose }) {
  const t = useT();
  const { rel } = useApp();
  const look = useLook(profile.id);
  const [as, setAs] = useState('public');       // 'public', 'friend' or 'person'
  const [person, setPerson] = useState(null);   // the friend picked
  const [picking, setPicking] = useState(false);
  const closePicker = useCallback(() => setPicking(false), []);
  const [view, setView] = useState(null);       // { info, items, more }
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [badges, setBadges] = useState({});
  const [retry, setRetry] = useState(0);
  const [reposts, setReposts] = useState(false);
  const who = as === 'person' ? person?.id : null;

  useEffect(() => {
    let active = true;
    setView(null); setError('');
    const args = { p_as: as, p_person: who };
    Promise.all([supabase.rpc('profile_preview', args), supabase.rpc('profile_preview_posts', args), fetchBadges([profile.id]).catch(() => ({}))])
      .then(([a, b, badge]) => {
        if (!active) return;
        const failed = a.error || b.error;
        if (failed) return setError(friendlyError(failed));
        const { pinned, posts, reposts } = b.data;
        const rest = posts.map((r) => toItem(r));
        setBadges(badge);
        setView({ info: a.data, items: pinned ? [toItem(pinned, { pinned: true }), ...rest] : rest, reposts: reposts.map((r) => toItem(r, { key: `r${r.id}`, at: r.reposted_at, repostedBy: r.reposter })), before: posts.at(-1)?.created_at, more: posts.length === PAGE });
      }, (e) => active && setError(friendlyError(e)));
    return () => { active = false; };
  }, [as, who, profile.id, retry]);

  async function more() {
    setBusy(true);
    const { data, error: failed } = await supabase.rpc('profile_preview_posts', { p_as: as, p_person: who, p_before: view.before });
    setBusy(false);
    if (failed) return setError(friendlyError(failed));
    setView((old) => old === view ? { ...old, items: [...old.items, ...data.posts.map((r) => toItem(r))], before: data.posts.at(-1)?.created_at, more: data.posts.length === PAGE } : old);
  }

  const { info } = view || {};
  const open = info?.can_see;
  const shown = (reposts ? view?.reposts : view?.items) || [];
  const name = person?.display_name;
  const hidden = open && !profile.is_page ? [!info.friends_list && 'pv_friendsHidden', !info.follows_list && 'pv_followsHidden'].filter(Boolean) : [];
  return (
    <div className="profile-top">
      <div className="card preview-bar">
        <div className="row between">
          <strong>{t('viewAsMine')}</strong>
          <button type="button" className="btn small" onClick={onClose}><Icon name="close" size={16} /> {t('close')}</button>
        </div>
        <div className="preview-who" role="group" aria-label={t('viewAsMine')}>
          <button type="button" className={as === 'public' ? 'on' : ''} aria-pressed={as === 'public'} onClick={() => setAs('public')}><Icon name="globe" size={16} /> {t('pv_public')}</button>
          {!profile.is_page && <button type="button" className={as === 'friend' ? 'on' : ''} aria-pressed={as === 'friend'} onClick={() => setAs('friend')}><Icon name="friends" size={16} /> {t('pv_friend')}</button>}
          {!profile.is_page && <button type="button" className={as === 'person' ? 'on' : ''} aria-pressed={as === 'person'} onClick={() => setPicking(true)}>
            {as === 'person' ? <Avatar profile={person} size={18} /> : <Icon name="person" size={16} />} <span className="ellipsis">{as === 'person' ? name : t('pv_person')}</span></button>}
        </div>
        <p className="small muted">{t(`pv_${as}Help`, { name })}</p>
        {hidden.map((k) => <p key={k} className="small muted"><Icon name="lock" size={14} /> {t(k)}</p>)}
      </div>
      {picking && <FriendPicker ids={rel.friends} onClose={closePicker} onPick={(p) => { setPerson(p); setAs('person'); setPicking(false); }} />}
      {error ? (
        <section className="card center">
          <p className="error" role="alert">{error}</p>
          <button className="btn" onClick={() => setRetry((n) => n + 1)}>{t('tryAgain')}</button>
        </section>
      ) : !view ? <p className="muted center" role="status">{t('loading')}</p> : (
        <>
          <div className={look.profile ? 'themed-profile' : ''} style={look.profile && { '--pa': look.profile.colors[0], '--pb': look.profile.colors[1] }}>
            <FeedPresenceContext.Provider value={info.status ? false : 'none'}>
              <div inert>
              <div className={`profile-cover ${profile.cover_url && open ? '' : 'empty'}`}
                style={profile.cover_url && open ? undefined : { '--tint': look.profile?.colors[0] || avatarColor(profile.display_name) }}>
                {profile.cover_url && open && <CoverPhoto url={profile.cover_url} />}
              </div>
              {look.effect && <ShopEffect item={look.effect} tall />}
              <div className="card profile-head with-cover">
                <Avatar profile={profile} size={88} />
                <div className="grow">
                  <h2 className="profile-name">
                    <PersonName profile={profile} big /> <NameBadges profile={profile} />
                    {profile.is_private && <span className="private-lock"><Icon name="lock" size={16} /></span>}
                  </h2>
                  <p className="muted profile-handle">@{profile.username}{profile.verified && profile.verified !== 'staff' ? ` · ${t(`verified_${profile.verified}`)}` : ''}</p>
                  {profile.bio && <p className="bio">{profile.bio}</p>}
                  {info.status && <StatusLine id={profile.id} />}
                  <p className="follow-counts">
                    <strong>{t.num(counts.followers)}</strong> {counts.followers === 1 ? t('followerWord') : t('followersWord')}
                    <span className="sep"> · </span><strong>{t.num(counts.following)}</strong> {t('followingWord')}
                    {!profile.is_page && <><span className="sep"> · </span><strong>{t('list_friends')}</strong></>}
                  </p>
                  <BadgeList badges={badges[profile.id] || []} tests={testBadges(open ? info.about : null)} />
                  <p className="small muted joined-line"><Icon name="clock" size={15} /> {t('joined', { date: t.date(profile.created_at) })}</p>
                  <div className="row wrap profile-actions">
                    <span className={`btn ${as === 'public' ? 'primary' : ''}`}>{t(as === 'public' ? 'follow' : 'followingBtn')}</span>
                    {info.message && <span className="btn primary">{t('message')}</span>}
                    {as !== 'public' && <span className="btn static"><Icon name="friends" size={18} /> {t('friendsWord')}</span>}
                  </div>
                </div>
              </div>
              {open && <HighlightsRow profile={profile} isMe={false} given={info.highlights} />}
              {!open && (
                <section className="card private-card">
                  <span className="private-card-icon"><Icon name="lock" size={26} /></span>
                  <h3>{t('privateTitle')}</h3>
                  <p className="muted">{t('privateHelp', { name: profile.display_name })}</p>
                </section>
              )}
              {open && <About profileId={profile.id} given={info.about} />}
              </div>
              {open && <PostsOrReposts reposts={reposts} onPick={setReposts} />}
              <div inert>
              {open && shown.length === 0 && <p className="muted center empty">{t(reposts ? 'pv_noReposts' : 'pv_noPosts')}</p>}
              {shown.map((i) => <PostCard key={i.key} post={i.post} repostedBy={i.repostedBy} pinned={i.pinned} badges={i.post.author_id === profile.id ? badges[profile.id] : undefined} preview />)}
              </div>
            </FeedPresenceContext.Provider>
          </div>
          {view.more && !reposts && <button type="button" className="btn small ghost center-btn" disabled={busy} onClick={more}>{busy ? t('loading') : t('pv_more')}</button>}
        </>
      )}
    </div>
  );
}

function FriendPicker({ ids, onPick, onClose }) {
  const t = useT();
  const [list, setList] = useState(null);
  const [q, setQ] = useState('');
  useEffect(() => {
    supabase.from('profiles').select('id, username, display_name, avatar_url, verified, is_bot, is_page').in('id', [...ids]).order('display_name')
      .then(({ data }) => setList((data || []).filter((p) => !p.is_bot)));
  }, [ids]);
  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onClose]);
  const find = q.trim().toLowerCase().replace(/^@/, '');
  const shown = (list || []).filter((p) => p.display_name.toLowerCase().includes(find) || p.username.includes(find));
  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card" role="dialog" aria-label={t('pv_pick')} onClick={(e) => e.stopPropagation()}>
        <div className="row between"><h3>{t('pv_pick')}</h3><button className="icon-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={20} /></button></div>
        {list?.length > 6 && <input className="people-search" type="search" value={q} placeholder={t('search')} onChange={(e) => setQ(e.target.value.slice(0, 40))} />}
        {!list && <p className="muted center">{t('loading')}</p>}
        {list && !shown.length && <p className="muted center">{t('pv_noFriend')}</p>}
        {shown.map((p) => (
          <button key={p.id} type="button" className="person plain preview-friend" onClick={() => onPick(p)}>
            <Avatar profile={p} size={36} /><span className="grow"><strong>{p.display_name}</strong> <NameBadges profile={p} /><span className="muted small block">@{p.username}</span></span>
          </button>
        ))}
      </div>
    </div>
  );
}
