import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { APP } from '../config.js';
import { fetchBadges } from '../lib/util.js';
import { acceptRequest, declineRequest, relationTo, removeFriendship, sendRequest } from '../lib/friends.js';
import { Avatar, BadgeIcons, NameBadges, ProfileLink, StatusLine } from './Bits.jsx';
import { showError } from '../lib/feedback.jsx';

// Switch between People, Groups and Pages.
export function ExploreTabs({ active }) {
  const t = useT();
  return (
    <div className="segmented">
      <a className={active === 'people' ? 'on' : ''} href="#/people">{t('people')}</a>
      <a className={active === 'groups' ? 'on' : ''} href="#/groups">{t('groupsTab')}</a>
      <a className={active === 'pages' ? 'on' : ''} href="#/pages">{t('pagesTab')}</a>
    </div>
  );
}

export default function People() {
  const [friendBusy, setFriendBusy] = useState(false);
  const { me, rel, refreshRel, version } = useApp();
  const t = useT();
  const [people, setPeople] = useState(null);
  const [badges, setBadges] = useState({});
  const [query, setQuery] = useState('');

  useEffect(() => {
    (async () => {
      const { data } = await supabase
        .from('profiles')
        .select('id, username, display_name, avatar_url, created_at, is_bot, verified, is_page')
        .eq('is_page', false)
        .order('display_name')
        .limit(500);
      const rows = data || [];
      setPeople(rows);
      setBadges(await fetchBadges(rows.map((p) => p.id)));
    })();
  }, [version]);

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

  if (!people) return <p className="muted center">{t('loading')}</p>;

  const byId = Object.fromEntries(people.map((p) => [p.id, p]));
  const incoming = rel.incoming.map((id) => byId[id]).filter(Boolean);
  const friends = people.filter((p) => rel.friends.has(p.id));
  const q = query.trim().toLowerCase();
  const others = people.filter(
    (p) =>
      p.id !== me.id &&
      !rel.friends.has(p.id) &&
      (!q || p.username.includes(q) || p.display_name.toLowerCase().includes(q)),
  );

  const person = (p, actions) => (
    <div key={p.id} className="person">
      <ProfileLink profile={p}>
        <Avatar profile={p} />
      </ProfileLink>
      <div className="grow">
        <ProfileLink profile={p}>
          <strong>{p.display_name}</strong>
        </ProfileLink>{' '}
        <NameBadges profile={p} />
        <BadgeIcons badges={badges[p.id]} />
        <div className="muted small">@{p.username}</div>
        <StatusLine id={p.id} />
      </div>
      <div className="row">{actions}</div>
    </div>
  );

  return (
    <>
      <ExploreTabs active="people" />
      {incoming.length > 0 && (
        <section className="card">
          <h3>{t('friendRequests')}</h3>
          {incoming.map((p) =>
            person(p, (
              <>
                <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => acceptRequest(me.id, p.id))}>{t('accept')}</button>
                <button className="btn small" disabled={friendBusy} onClick={() => act(() => declineRequest(me.id, p.id))}>{t('decline')}</button>
              </>
            )),
          )}
        </section>
      )}

      <section className="card">
        <h3>{t('friendsCount', { n: friends.length })}</h3>
        {friends.length === 0 && <p className="muted small">{t('noFriends')}</p>}
        {friends.map((p) => person(p, null))}
      </section>

      <section className="card">
        <h3>{t('everyoneOn', { app: APP.name })}</h3>
        <input placeholder={t('search')} value={query} onChange={(e) => setQuery(e.target.value)} />
        {others.map((p) => {
          const r = relationTo(rel, p.id);
          return person(
            p,
            r === 'sent' ? (
              <button className="btn small" disabled={friendBusy} onClick={() => act(() => removeFriendship(me.id, p.id))}>{t('requested')}</button>
            ) : r === 'received' ? (
              <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => acceptRequest(me.id, p.id))}>{t('accept')}</button>
            ) : (
              <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => sendRequest(me.id, p.id))}>{t('addFriend')}</button>
            ),
          );
        })}
        {others.length === 0 && <p className="muted small">{t('noMatch')}</p>}
      </section>
    </>
  );
}
