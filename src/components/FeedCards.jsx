import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { followedNow, sendRequest } from '../lib/friends.js';
import { suggestionReason } from '../lib/feedExtras.js';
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

// Where the new posts end: what's below was seen before, so first a few people to follow.
export function CaughtUp() {
  const t = useT();
  return (
    <>
      <div className="caught-up" role="separator">
        <Icon name="check" size={20} />
        <strong>{t('caughtUp')}</strong>
        <span className="muted small">{t('caughtUpText')}</span>
      </div>
      {!viewAs && <SomePeople />}
    </>
  );
}

let picked = { me: null, list: null }; // the same three while the page is open
function SomePeople() {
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
