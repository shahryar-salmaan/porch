import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { followedNow, sendRequest } from '../lib/friends.js';
import { suggestionReason } from '../lib/feedExtras.js';
import { mutedMatch, useMutedWords } from '../lib/mutedWords.js';
import { plainNames, useMentionNames } from '../lib/mentionNames.js';
import { viewAs } from '../lib/viewAs.js';
import { Icon } from './Icons.jsx';
import { Avatar, NameBadges, ProfileLink } from './Bits.jsx';

// "Interested in posts from Nadia?" under a post in For You. answer: undefined not yet, 1 yes, -1 no.
export function AskInterest({ name, answer, onAnswer }) {
  const t = useT();
  if (answer) {
    return (
      <div className="ask-interest done" role="status">
        <span className="muted small">{t(answer > 0 ? 'interestMore' : 'interestLess', { name })}</span>
        <button type="button" className="link-btn" onClick={() => onAnswer(null)}>{t('undo')}</button>
      </div>
    );
  }
  return (
    <div className="ask-interest" role="group" aria-label={t('interestAsk', { name })}>
      <div className="row between">
        <strong className="small">{t('interestAsk', { name })}</strong>
        <button type="button" className="icon-btn small" aria-label={t('close')} onClick={() => onAnswer(0)}><Icon name="close" size={16} /></button>
      </div>
      <div className="ask-buttons">
        <button type="button" className="btn small" onClick={() => onAnswer(1)}><Icon name="thumbUp" size={16} /> {t('interested')}</button>
        <button type="button" className="btn small" onClick={() => onAnswer(-1)}><Icon name="thumbDown" size={16} /> {t('notInterested')}</button>
      </div>
    </div>
  );
}

// One quiet line under a post in the feeds (update 183): a comment to read, or somebody you follow who liked it.
export function PostTalk({ post, likes, onLikes, onComments }) {
  const t = useT();
  const { me } = useApp();
  const words = useMutedWords(me?.id);
  useMentionNames();
  const { peek, likedBy: by } = post;
  if (peek) return mutedMatch(peek.text, words) ? null : (
    <button type="button" className="post-talk" onClick={onComments} title={t('comments')}>
      <Avatar profile={{ id: peek.author_id, username: peek.username, display_name: peek.name, avatar_url: peek.avatar }} size={22} />
      <span className="ellipsis"><strong>{peek.name}</strong> {plainNames(peek.text)}</span>
    </button>
  );
  if (!by || likes < 1) return null;
  return <button type="button" className="post-talk" onClick={onLikes} title={t('whoReacted')}><span className="ellipsis">{t(likes === 1 ? 'likedBy1' : likes === 2 ? 'likedBy2' : 'likedByMany', { name: by.display_name, n: t.num(likes - 1) })}</span></button>;
}

// People to follow partway down For You, for who follows few (update 183): once a day, and it stays while the page is open.
const PEOPLE_AFTER = 5;
let offered = null;
export function peopleAbove(posts, me) {
  if (viewAs || !posts[PEOPLE_AFTER] || !posts[0].fewFollowed || posts.slice(0, PEOPLE_AFTER + 1).some((p) => p.again)) return null;
  if (offered !== me) {
    const key = `porch-people-${me}`;
    try { if (Date.now() - Number(localStorage.getItem(key) || 0) < 20 * 3600000) return null; localStorage.setItem(key, Date.now()); } catch { return null; }
    offered = me;
  }
  return posts[PEOPLE_AFTER].id;
}

// Where the new posts end: what's below was seen before, so first a few people to follow.
export function CaughtUp({ people = true }) {
  const t = useT();
  return (
    <>
      <div className="caught-up" role="separator">
        <Icon name="check" size={20} />
        <strong>{t('caughtUp')}</strong>
        <span className="muted small">{t('caughtUpText')}</span>
      </div>
      {people && !viewAs && <SomePeople />}
    </>
  );
}

let picked = { me: null, list: null }; // the same three while the page is open
export function SomePeople() {
  const { me, refreshRel } = useApp();
  const t = useT();
  // coming back: who you followed meanwhile (here or on their profile) makes room for someone new
  const [people, setPeople] = useState(() => (picked.me === me.id ? picked.list.filter((p) => !followedNow(p.id)) : null));
  const [sent, setSent] = useState({});
  useEffect(() => {
    if (picked.me === me.id) return undefined;
    let active = true;
    supabase.rpc('people_suggestions', { p_limit: 12 }).then(({ data }) => {
      const list = (data || []).filter((p) => !followedNow(p.id)).map((p) => [Math.random(), p]).sort((a, b) => a[0] - b[0]).map(([, p]) => p);
      picked = { me: me.id, list };
      if (active) setPeople(list);
    });
    return () => { active = false; };
  }, [me.id]);
  const keep = (list) => { picked = { me: me.id, list }; setPeople(list); };

  async function follow(p) {
    setSent((old) => ({ ...old, [p.id]: 'busy' }));
    const { data, error } = await sendRequest(me.id, p.id);
    if (error) showError(error); else refreshRel();
    setSent((old) => ({ ...old, [p.id]: error ? undefined : data === 'requested' ? 'requested' : 'following' }));
  }
  function hide(p) {
    keep(people.filter((x) => x.id !== p.id));
    supabase.from('suggestion_hides').insert({ profile_id: me.id, hidden: p.id }).then(() => {});
  }
  if (!people?.length) return null;
  return (
    <section className="card some-people">
      <div className="row between"><h3>{t('suggestionsForYou')}</h3><a className="link-btn" href="#/people">{t('seeAll')}</a></div>
      {people.slice(0, 3).map((p) => (
        <div key={p.id} className="person">
          <ProfileLink profile={p}><Avatar profile={p} /></ProfileLink>
          <div className="grow">
            <ProfileLink profile={p}><strong>{p.display_name}</strong></ProfileLink> <NameBadges profile={p} />
            <div className="muted small ellipsis">{suggestionReason(p, t) || `@${p.username}`}</div>
          </div>
          {sent[p.id] && sent[p.id] !== 'busy' ? <span className="btn small static">{t(sent[p.id] === 'requested' ? 'requestedBtn' : 'followingBtn')}</span>
            : <button type="button" className="btn small primary" disabled={sent[p.id] === 'busy'} onClick={() => follow(p)}>{t(p.reason === 'follows_you' ? 'followBack' : 'follow')}</button>}
          <button type="button" className="icon-btn small" aria-label={t('sg_remove')} title={t('sg_remove')} onClick={() => hide(p)}><Icon name="close" size={16} /></button>
        </div>
      ))}
    </section>
  );
}
