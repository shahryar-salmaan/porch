import { Fragment, useCallback, useEffect, useRef, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { createPortal } from 'react-dom';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { acceptRequest, declineRequest, noteFollow, removeFriendship } from '../lib/friends.js';
import { Avatar, LoadFailed } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { followOffers } from '../lib/feedExtras.js';
import { coinNews } from '../lib/coinNews.js';
import { askComment, saidLine, withComments } from '../lib/commentNotes.js';
import { useMutedWords } from '../lib/mutedWords.js';
import { viewAs } from '../lib/viewAs.js';
import { reactionEmoji } from '../lib/posts.js';

// The small coloured sign on each picture, the same as the app.
const SIGNS = {
  like: ['heartFilled', '#ff3040'], comment: ['comment', '#0a84ff'], comment_reply: ['comment', '#0a84ff'], message_reaction: ['heartFilled', '#ff3040'], comment_reaction: ['heartFilled', '#ff3040'], repost: ['repost', '#00ba7c'], story_reaction: ['heartFilled', '#ff3040'],
  friend_request: ['addPerson', '#7c4dff'], friend_accept: ['addPerson', '#7c4dff'], follow: ['addPerson', '#7c4dff'], follow_request: ['lock', '#7c4dff'], follow_accept: ['addPerson', '#7c4dff'],
  mention: ['chat', '#0a84ff'], verified: ['verified', '#1d9bf0'], verify_declined: ['verified', '#1d9bf0'],
  group_approved: ['people', '#e2683a'], page_admin: ['people', '#0a84ff'], team_invite: ['people', '#e2683a'], relationship: ['heartFilled', '#ff3040'], tag: ['tag', '#e2683a'], tag_request: ['tag', '#e2683a'],
};
import { RelationshipRequest } from './ProfileAbout.jsx';
import { SuperHeart } from './SuperHeart.jsx';
import { StoryViewer, storyFromReply, SUPER_HEART } from './Stories.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';


export default function Notifications() {
  const [friendBusy, setFriendBusy] = useState(false);
  const { me, rel, refreshRel, refreshUnread, version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);
  const [failed, setFailed] = useState(null);
  const muted = useMutedWords(me.id);
  const hearting = useRef(new Set());
  // What was unread when you opened the page (it is marked read straight away).
  const [fresh, setFresh] = useState(() => new Set());
  const [everyone, setEveryone] = useState(null); // the people of a grouped row
  const [story, setStory] = useState(null); // your story somebody reacted to, open
  const [back, setBack] = useState(() => new Set()); // new followers you can follow back

  const load = useCallback(async () => {
    const base = 'id, kind, read, created_at, post_id, chat_id, actor:profiles!notifications_actor_id_fkey(id, username, display_name, avatar_url), post:posts!notifications_post_id_fkey(body, image_url)';
    const query = (cols) => supabase.from('notifications').select(cols)
      .eq('user_id', me.id).is('chat_id', null)
      .order('created_at', { ascending: false })
      .limit(100);
    // Messages to everyone need database update 011; without it, load the rest as before.
    // Notices to one person (update 022) come back like broadcasts.
    const full = `${base}, broadcast:broadcasts(title, body, link), notice:notices(kind, title, body, link)`;
    let { data, error } = await query(`${full}, reaction, story_id`);
    if (error?.code === '42703') ({ data, error } = await query(`${full}, reaction`));
    if (error?.code === '42703' || error?.code === 'PGRST200') ({ data, error } = await query(full));
    if (error?.code) ({ data, error } = await query(`${base}, broadcast:broadcasts(title, body, link)`));
    if (error?.code) ({ data, error } = await query(base));
    setFailed(error || null);
    if (error) return; // keep what is already on screen
    const list = (data || []).filter((n) => n.actor);
    const liked = list.filter((n) => n.kind === 'like' && n.post_id);
    // the comments' words and which reaction it was, asked together
    const [rows, { data: found }] = await Promise.all([
      withComments(supabase, me.id, list),
      liked.length ? supabase.from('likes').select('post_id, user_id, kind')
        .in('post_id', [...new Set(liked.map((n) => n.post_id))])
        .in('user_id', [...new Set(liked.map((n) => n.actor.id))]) : { data: [] },
    ]);
    for (const n of rows) if (n.kind === 'notice' && n.notice) { n.kind = 'broadcast'; n.broadcast = n.notice; }
    // "reacted 😂 to your post": which reaction each person left on your post
    const likes = rows.filter((n) => n.kind === 'like' && n.post_id);
    if (likes.length) {
      const map = Object.fromEntries((found || []).map((l) => [`${l.post_id}/${l.user_id}`, l.kind]));
      for (const n of likes) n.reaction = map[`${n.post_id}/${n.actor.id}`] || null;
    }
    setFresh((old) => new Set([...old, ...rows.filter((n) => !n.read).map((n) => n.id)]));
    setItems(rows);
    followOffers(me.id, rows.filter((n) => n.kind === 'follow').map((n) => n.actor)).then(({ back: ids }) => setBack(ids)).catch(() => {});
    // Opening this page marks everything as read.
    if (rows.some((n) => !n.read)) {
      await supabase.from('notifications').update({ read: true }).eq('user_id', me.id).is('chat_id', null).eq('read', false);
      refreshUnread();
    }
  }, [me.id, refreshUnread]);

  useEffect(() => {
    load();
  }, [load, version]);

  /** Your story, while it is still there; afterwards the people. */
  async function openStory(n) {
    try {
      const group = n.story_id && await storyFromReply(me.id, n.story_id);
      if (group) setStory({ group, id: n.story_id });
      else if (n.others.length) setEveryone([n, ...n.others]);
      else window.location.hash = `#/u/${encodeURIComponent(n.actor.username)}`;
    } catch (e) { showError(e); }
  }

  async function clearAll() {
    if (!(await ask(t('confirmClear')))) return;
    const { error } = await supabase.from('notifications').delete().eq('user_id', me.id).is('chat_id', null);
    if (error) return showError(error);
    load();
  }

  // One friend action at a time: the buttons are disabled until it finishes,
  // so a double tap can't send two requests.
  async function act(fn) {
    if (friendBusy) return;
    setFriendBusy(true);
    try {
      const { error } = await fn();
      if (error) showError(error);
    } finally {
      setFriendBusy(false);
      refreshRel();
    }
  }

  // A heart on the comment, shown at once and put back if the database says no.
  async function heart(said) {
    if (hearting.current.has(said.id)) return;
    hearting.current.add(said.id);
    const show = (mine) => setItems((list) => list.map((x) => (x.said?.id === said.id ? { ...x, said: { ...x.said, mine } } : x)));
    show(said.mine ? null : 'love');
    const { error } = said.mine
      ? await supabase.from('comment_reactions').delete().eq('comment_id', said.id).eq('profile_id', me.id)
      : await supabase.from('comment_reactions').insert({ comment_id: said.id, profile_id: me.id, emoji: 'love' });
    hearting.current.delete(said.id);
    if (error) { show(said.mine); showError(error); }
  }

  async function followBack(who) {
    const without = (old) => new Set([...old].filter((id) => id !== who.id));
    setBack(without);
    const { error } = await supabase.from('follows').insert({ follower: me.id, followee: who.id });
    if (error) { setBack((old) => new Set([...old, who.id])); return showError(error); }
    noteFollow(who.id, 'following');
    toast(t('followedBack', { name: who.display_name }));
    refreshRel();
  }

  // Tag requests: show the post on your profile, or take your name off it.
  async function followAnswer(n, accept) {
    const { error } = await supabase.rpc('respond_follow_request', { p_profile: me.id, p_follower: n.actor.id, p_accept: accept });
    if (error) return showError(error);
    setItems((list) => list.filter((x) => x.id !== n.id));
  }

  async function tagAnswer(n, accept) {
    const { error } = await supabase.rpc('respond_tag', { p_post: n.post_id, p_accept: accept });
    if (error) return showError(error);
    toast(t(accept ? 'tagAllowed' : 'tagRemoved'));
    if (!accept) await supabase.from('notifications').delete().eq('id', n.id);
    load();
  }

  if (items === null && failed) return (
    <section className="notifications-page">
      <h1 className="page-title">{t('notifications')}</h1>
      <LoadFailed error={failed} onRetry={load} />
    </section>
  );
  if (items === null) return <ListLoading />;

  const isNew = (n) => fresh.has(n.id) || Date.now() - new Date(n.created_at) < 86400000;
  // Likes, comments and shares on one post, and new followers, become one row
  // ("Rafi, Mim and 3 others liked your post"), like the app and Facebook.
  const groups = [];
  const byKey = new Map();
  for (const n of items) {
    const base = ['like', 'comment', 'repost'].includes(n.kind) && n.post_id ? `${n.kind}:${n.post_id}` : n.kind === 'follow' ? 'follow'
      : n.kind === 'story_reaction' && n.story_id && n.reaction !== SUPER_HEART ? `story:${n.story_id}` : null;
    const key = base && `${isNew(n) ? 'new' : 'old'}:${base}`;
    if (key && byKey.has(key)) { byKey.get(key).others.push(n); continue; }
    const g = { ...n, others: [] };
    groups.push(g);
    if (key) byKey.set(key, g);
  }
  const firstOld = groups.findIndex((n) => !isNew(n));
  return (
    <section className="notifications-page">
      <div className="row between page-head">
        <h1 className="page-title">{t('notifications')}</h1>
        {items.length > 0 && <button className="btn small ghost" onClick={clearAll}>{t('clearAll')}</button>}
      </div>
      {items.length === 0 && <p className="muted center empty">{t('noNotifications')}</p>}
      {items.length > 0 && isNew(items[0]) && <h4 className="list-section">{t('newSection')}</h4>}
      {groups.map((n, i) => {
        const coins = n.kind === 'broadcast' && coinNews(n.notice);
        if (coins) {
          // the sender can be missing if their account is gone: then the words the notice came with
          const sender = !coins.fromPorch && n.actor.id !== me.id ? n.actor : null;
          return (
            <Fragment key={n.id}>
            {i === firstOld && <h4 className="list-section">{t('earlierSection')}</h4>}
            <div className={`notification ${fresh.has(n.id) ? 'unread' : ''}`}>
              {sender ? (
                <a className="note-pic" href={`#/u/${encodeURIComponent(sender.username)}`}>
                  <Avatar profile={{ ...sender, id: null }} size={52} />
                  <span className="note-sign" style={{ background: '#e0a100' }}><Icon name="coins" size={12} /></span>
                </a>
              ) : <span className={`note-pic coin-mark note-coin ${coins.taken ? 'taken' : ''}`}><Icon name="coins" size={26} /></span>}
              <a className="grow note-text" href={n.post_id ? `#/p/${n.post_id}` : '#/coins'}>
                {sender ? <><strong>{sender.display_name}</strong> {t(coins.post ? 'n_coins_post' : 'n_coins')}</>
                  : coins.fromPorch ? <><strong>Porch</strong> {t(coins.taken ? 'n_coins_taken' : 'n_coins_given')}</> : coins.words}
                <span className="muted"> · {t.ago(n.created_at)}</span>
                {coins.quote && <span className="muted small block">“{coins.quote}”</span>}
              </a>
              <strong className={`note-coins ${coins.taken ? 'taken' : ''}`}>{coins.taken ? '−' : '+'}{coins.amount.toLocaleString('en-US')}</strong>
              {fresh.has(n.id) && <span className="unread-dot" />}
            </div>
            </Fragment>
          );
        }
        if (n.kind === 'broadcast' && n.broadcast) {
          return (
            <Fragment key={n.id}>
            {i === firstOld && <h4 className="list-section">{t('earlierSection')}</h4>}
            <div className={`notification broadcast-note ${fresh.has(n.id) ? 'unread' : ''}`}>
              <span className="note-pic broadcast-pic"><img src="/icon.svg" alt="" /></span>
              <div className="grow note-text">
                <strong>{n.broadcast.title}</strong> <span className="pill">{t('fromPorch')}</span>
                <span className="block broadcast-body">{n.broadcast.body}</span>
                {n.broadcast.link === 'https://porch.bd/#/coins' ? <a className="small" href="#/coins">{t('questClaim')}</a>
                  : n.broadcast.link && <a className="small" href={n.broadcast.link} target="_blank" rel="noreferrer noopener">{t('openLink')}</a>}
                <span className="muted small block">{t.ago(n.created_at)}</span>
              </div>
              {fresh.has(n.id) && <span className="unread-dot" />}
            </div>
            </Fragment>
          );
        }
        const link = n.chat_id
          ? `#/c/${n.chat_id}`
          : n.post_id
            ? `#/p/${n.post_id}`
            : n.kind === 'verified'
              ? `#/u/${encodeURIComponent(me.username)}`
              : n.kind === 'verify_declined'
                ? '#/settings/verification'
                : `#/u/${encodeURIComponent(n.actor.username)}`;
        const label = n.kind === 'mention' && !n.chat_id ? 'n_mention_post' : `n_${n.kind}`;
        const reactionLabel = n.reaction && ['comment_reaction', 'message_reaction'].includes(n.kind)
          ? t(`${label}_detail`, { e: reactionEmoji(n.reaction) }) : t(label);
        const snippet = n.post ? n.post.body || (n.post.image_url ? t('photo') : '') : '';
        const pending = n.kind === 'friend_request' && rel.incoming.includes(n.actor.id);
        // the answer to a verification request comes from Porch: never show who in the team decided
        const system = n.kind === 'verified' || n.kind === 'verify_declined';
        const [signIcon, signColor] = SIGNS[n.kind] || ['bell', '#6b6b70'];
        const people = [n.actor, ...n.others.map((o) => o.actor)].filter((a, k, all) => a && all.findIndex((b) => b?.id === a.id) === k);
        const second = people[1];
        // every name opens its own person, and "5 others" shows them all
        const profileLink = (p) => `#/u/${encodeURIComponent(p.username)}`;
        const named = people.length > 3 ? 2 : people.length;
        const names = people.slice(0, named).map((p, k) => (
          <Fragment key={p.id}>
            {k > 0 && <strong>{k === people.length - 1 ? ` ${t('and')} ` : ', '}</strong>}
            <a className="note-name" href={profileLink(p)}>{p.display_name}</a>
          </Fragment>
        ));
        const showAll = () => setEveryone([n, ...n.others]);
        if (people.length > named) names.push(<Fragment key="others"><strong> {t('and')} </strong><button type="button" className="note-name" onClick={showAll}>{t('nOthers', { n: people.length - named })}</button></Fragment>);
        const superHeart = n.kind === 'story_reaction' && n.reaction === SUPER_HEART; // it has a sign and a row of its own
        const mixed = ['like', 'story_reaction'].includes(n.kind) && new Set([n, ...n.others].map((o) => o.reaction)).size > 1;
        return (
          <Fragment key={n.id}>
          {i === firstOld && <h4 className="list-section">{t('earlierSection')}</h4>}
          <div className={`notification ${fresh.has(n.id) ? 'unread' : ''}`}>
            {second ? (
              <button type="button" className="note-pic note-pic-pair" onClick={showAll} aria-label={t('seeEveryone')}>
                <span className="note-pic-back"><Avatar profile={{ ...second, id: null }} size={36} /></span>
                <Avatar profile={{ ...n.actor, id: null }} size={36} />
                <span className="note-sign" style={{ background: signColor }}><Icon name={signIcon} size={12} /></span>
              </button>
            ) : system ? (
              <a className="note-pic broadcast-pic" href={link}>
                <img src="/icon.svg" alt="Porch" />
                <span className="note-sign" style={{ background: signColor }}><Icon name={signIcon} size={12} /></span>
              </a>
            ) : (
              <a className="note-pic" href={profileLink(n.actor)}>
                <Avatar profile={{ ...n.actor, id: null }} size={52} />
                {superHeart ? <SuperHeart /> : <span className="note-sign" style={{ background: signColor }}><Icon name={signIcon} size={12} /></span>}
              </a>
            )}
            <span className="grow note-text">
              {!system && <>{names}{' '}</>}
              {(() => {
                const words = <>{n.kind === 'story_reaction' ? t(superHeart ? 'n_story_super' : mixed || !n.reaction ? 'n_story_reaction' : n.reaction === '❤️' ? 'n_story_like' : 'n_story_react', { e: n.reaction })
                  : n.kind !== 'like' ? reactionLabel
                  : !n.reaction || mixed ? t('n_react_any')
                  : n.reaction === 'like' || n.reaction === 'love' ? t('n_like')
                  : t('n_react', { e: reactionEmoji(n.reaction) })}
                {/* never the post's words where your comment is meant */}
                {!n.said && n.kind !== 'comment_reaction' && snippet && <span className="muted"> "{snippet.length > 60 ? `${snippet.slice(0, 60)}…` : snippet}"</span>}
                <span className="muted"> · {t.ago(n.created_at)}</span>
                {n.said && <span className={`note-said ${n.said.yours ? 'muted small' : ''}`}>{saidLine(n.said, muted)}</span>}</>;
                // the whole row opens it, except the names
                if (n.kind === 'story_reaction') return <button type="button" className="note-open" onClick={() => openStory(n)}>{words}</button>;
                return second && n.kind === 'follow' ? <button type="button" className="note-open" onClick={showAll}>{words}</button> : <a className="note-open" href={link} onClick={() => n.said && askComment(n.post_id, n.said.id)}>{words}</a>;
              })()}
              {n.said && !n.said.yours && people.length === 1 && !viewAs && (
                <span className="note-answer">
                  <button type="button" className={n.said.mine ? 'on' : ''} aria-pressed={!!n.said.mine} aria-label={t('react')} title={t('react')} onClick={() => heart(n.said)}><Icon name={n.said.mine ? 'heartFilled' : 'heart'} size={19} /></button>
                  <button type="button" onClick={() => { askComment(n.post_id, n.said.id, true); window.location.hash = link; }}>{t('reply')}</button>
                </span>
              )}
            </span>
            {fresh.has(n.id) && <span className="unread-dot" />}
            {n.kind === 'relationship' && <RelationshipRequest fromId={n.actor.id} />}
            {(n.kind === 'tag_request' || n.kind === 'tag') && n.post_id && (
              <div className="row">
                {n.kind === 'tag_request' && (
                  <button className="btn small primary" onClick={() => tagAnswer(n, true)}>{t('allowTag')}</button>
                )}
                <button className="btn small" onClick={() => tagAnswer(n, false)}>{t('removeTag')}</button>
              </div>
            )}
            {n.kind === 'follow' && people.length === 1 && back.has(n.actor.id) && (
              <button className="btn small primary" onClick={() => followBack(n.actor)}>{t('followBack')}</button>
            )}
            {n.kind === 'follow_request' && (
              <div className="row">
                <button className="btn small primary" onClick={() => followAnswer(n, true)}>{t('accept')}</button>
                <button className="btn small" onClick={() => followAnswer(n, false)}>{t('decline')}</button>
              </div>
            )}
            {pending && (
              <div className="row">
                <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => acceptRequest(me.id, n.actor.id))}>{t('accept')}</button>
                <button className="btn small" disabled={friendBusy} onClick={() => act(() => declineRequest(me.id, n.actor.id))}>{t('decline')}</button>
              </div>
            )}
          </div>
          </Fragment>
        );
      })}
      {story && createPortal(<StoryViewer groups={[story.group]} start={0} startStory={story.id} onClose={() => setStory(null)} />, document.body)}
      {everyone && <PeopleSheet rows={everyone} back={back} onFollowBack={followBack} onClose={() => setEveryone(null)} />}
    </section>
  );
}

/** The people behind "Sam, Dip and 5 others". */
function PeopleSheet({ rows, back, onFollowBack, onClose }) {
  const t = useT();
  const [first] = rows;
  const people = rows.filter((r, k) => r.actor && rows.findIndex((x) => x.actor?.id === r.actor.id) === k);
  useEffect(() => {
    const key = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', key);
    return () => window.removeEventListener('keydown', key);
  }, [onClose]);
  const title = t({ follow: 'whoFollowed', like: 'whoReacted', story_reaction: 'whoReacted', comment: 'whoCommented', repost: 'whoShared' }[first.kind] || 'people');
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={title}>
        <div className="row between">
          <h3>{title}</h3>
          {first.post_id && <a className="btn small ghost" href={`#/p/${first.post_id}`}>{t('openPost')}</a>}
        </div>
        <div className="note-people">
          {people.map((r) => (
            <div className="row note-person" key={r.id}>
              <a className="row grow" href={`#/u/${encodeURIComponent(r.actor.username)}`}>
                <Avatar profile={{ ...r.actor, id: null }} size={44} />
                <span className="grow"><strong className="block">{r.actor.display_name}</strong><span className="muted small">@{r.actor.username} · {t.ago(r.created_at)}</span></span>
              </a>
              {['like', 'story_reaction'].includes(r.kind) && r.reaction && <span className="note-emoji">{reactionEmoji(r.reaction)}</span>}
              {r.kind === 'follow' && back.has(r.actor.id) && <button className="btn small primary" onClick={() => onFollowBack(r.actor)}>{t('followBack')}</button>}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
