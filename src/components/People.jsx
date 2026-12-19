import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges } from '../lib/util.js';
import { acceptRequest, declineRequest, relationTo, removeFriendship, sendRequest } from '../lib/friends.js';
import { Avatar, BadgeIcons, NameBadges, ProfileLink, StatusLine } from './Bits.jsx';
import { showError } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';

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

const COLS = 'id, username, display_name, avatar_url, created_at, is_bot, verified, is_page';

export default function People() {
  const [friendBusy, setFriendBusy] = useState(false);
  const { me, rel, refreshRel, version } = useApp();
  const t = useT();
  const [known, setKnown] = useState(null); // your friends and people asking to be friends
  const [suggested, setSuggested] = useState(null);
  const [found, setFound] = useState(null); // search results
  const [badges, setBadges] = useState({});
  const [query, setQuery] = useState('');
  const friendIds = [...rel.friends].join(',');
  const incomingIds = rel.incoming.join(',');

  useEffect(() => {
    (async () => {
      const ids = [...new Set([...(friendIds ? friendIds.split(',') : []), ...(incomingIds ? incomingIds.split(',') : [])])];
      const { data } = ids.length ? await supabase.from('profiles').select(COLS).in('id', ids) : { data: [] };
      const rows = data || [];
      setKnown(rows);
      fetchBadges(rows.map((p) => p.id)).then((b) => setBadges((old) => ({ ...old, ...b }))).catch(() => {});
    })();
  }, [friendIds, incomingIds, version]);

  // People you may know (database update 026); older databases: newest people.
  useEffect(() => {
    (async () => {
      let { data, error } = await supabase.rpc('people_suggestions', { p_limit: 30 });
      if (error) {
        ({ data } = await supabase.from('profiles').select(COLS).eq('is_page', false).eq('is_bot', false)
          .neq('id', me.id).order('created_at', { ascending: false }).limit(30));
      }
      const rows = data || [];
      setSuggested(rows);
      fetchBadges(rows.map((p) => p.id)).then((b) => setBadges((old) => ({ ...old, ...b }))).catch(() => {});
    })();
  }, [me.id, version]);

  // Search everyone, on the server, as you type.
  useEffect(() => {
    const q = query.trim().toLowerCase().replace(/[%,()*]/g, '');
    if (!q) { setFound(null); return undefined; }
    const timer = setTimeout(async () => {
      const { data } = await supabase.from('profiles').select(COLS).eq('is_page', false)
        .or(`username.ilike.%${q}%,display_name.ilike.%${q}%`).neq('id', me.id).order('display_name').limit(30);
      const rows = data || [];
      setFound(rows);
      fetchBadges(rows.map((p) => p.id)).then((b) => setBadges((old) => ({ ...old, ...b }))).catch(() => {});
    }, 250);
    return () => clearTimeout(timer);
  }, [query, me.id]);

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

  async function hide(p) {
    setSuggested((list) => list.filter((x) => x.id !== p.id));
    await supabase.from('suggestion_hides').insert({ profile_id: me.id, hidden: p.id });
  }

  if (!known) return <p className="muted center">{t('loading')}</p>;

  const byId = Object.fromEntries(known.map((p) => [p.id, p]));
  const incoming = rel.incoming.map((id) => byId[id]).filter(Boolean);
  const friends = known.filter((p) => rel.friends.has(p.id)).sort((a, b) => a.display_name.localeCompare(b.display_name));

  const why = (p) => {
    if (p.reason === 'follows_you') return t('sg_followsYou');
    if (p.reason === 'mutual') return p.mutual_count > 1 ? t('sg_mutualMany', { name: p.reason_name, n: p.mutual_count - 1 }) : t('sg_mutualOne', { name: p.reason_name });
    if (p.reason === 'followed_by') return t('sg_followedBy', { name: p.reason_name });
    if (p.reason === 'new') return t('sg_new');
    return null;
  };

  const friendButton = (p) => {
    const r = relationTo(rel, p.id);
    if (r === 'friends') return <span className="btn small static">{t('friendsWord')}</span>;
    if (r === 'sent') return <button className="btn small" disabled={friendBusy} onClick={() => act(() => removeFriendship(me.id, p.id))}>{t('requested')}</button>;
    if (r === 'received') return <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => acceptRequest(me.id, p.id))}>{t('accept')}</button>;
    return <button className="btn small primary" disabled={friendBusy} onClick={() => act(() => sendRequest(me.id, p.id))}>{t('addFriend')}</button>;
  };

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
        {p.reason ? (why(p) && <div className="muted small">{why(p)}</div>) : <StatusLine id={p.id} />}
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
        <h3>{found ? t('searchResults') : t('suggestionsForYou')}</h3>
        <input placeholder={t('search')} value={query} onChange={(e) => setQuery(e.target.value)} />
        {(found || suggested || []).map((p) => person(p, (
          <>
            {friendButton(p)}
            {!found && <button className="icon-btn" aria-label={t('sg_remove')} title={t('sg_remove')} onClick={() => hide(p)}><Icon name="close" size={18} /></button>}
          </>
        )))}
        {found && found.length === 0 && <p className="muted small">{t('noMatch')}</p>}
        {!found && suggested && suggested.length === 0 && <p className="muted small">{t('sg_none')}</p>}
      </section>
    </>
  );
}
