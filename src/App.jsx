import { Component, useCallback, useEffect, useMemo, useState } from 'react';
import { supabase, isConfigured } from './supabase.js';
import { notificationRoute, profileScope, watchSession } from './lib/sessionScope.js';
import { APP } from './config.js';
import { AppContext, useLiveVersion, usePresence } from './lib/live.js';
import { useBrowserNotifications } from './lib/browserNotify.js';
import { fetchFriendships, friendlyError } from './lib/util.js';
import { translate, useT } from './lib/i18n.jsx';
import Auth, { NewPassword } from './components/Auth.jsx';
import Header from './components/Header.jsx';
import Feed from './components/Feed.jsx';
import Profile from './components/Profile.jsx';
import People from './components/People.jsx';
import Search from './components/Search.jsx';
import Settings from './components/Settings.jsx';
import Admin, { AnnouncementBar } from './components/Admin.jsx';
import Notifications from './components/Notifications.jsx';
import { SinglePost } from './components/Feed.jsx';
import { ChatList, ChatView } from './components/Chat.jsx';
import { GroupsList, GroupView } from './components/Groups.jsx';
import { PagesList } from './components/Pages.jsx';
import { FeedbackHost } from './lib/feedback.jsx';
import Download, { GetAppBar } from './components/Download.jsx';
import { Privacy, Terms } from './components/Legal.jsx';

export default function App() {
  return (
    <ErrorBoundary>
      {isConfigured ? <Root /> : <SetupNeeded />}
      <FeedbackHost />
    </ErrorBoundary>
  );
}

// Shows a friendly message instead of a blank screen if something crashes.
class ErrorBoundary extends Component {
  constructor(props) {
    super(props);
    this.state = { error: null };
  }
  static getDerivedStateFromError(error) {
    return { error };
  }
  componentDidCatch(error, info) {
    console.error('[Porch] crash', error, info?.componentStack);
  }
  render() {
    if (!this.state.error) return this.props.children;
    return (
      <div className="center-page">
        <div className="card narrow">
          <h2>{translate('somethingWrong')}</h2>
          <p className="muted small">{translate('crashHelp')}</p>
          <button className="btn primary" onClick={() => window.location.reload()}>{translate('reload')}</button>
        </div>
      </div>
    );
  }
}

function SetupNeeded() {
  return (
    <div className="center-page">
      <div className="card narrow">
        <h1>{APP.name} needs its database keys</h1>
        <p>
          Copy <code>.env.example</code> to <code>.env</code>, fill in your Supabase URL and anon key,
          then restart <code>npm run dev</code>. On Vercel, add the same two values under
          Settings → Environment Variables and redeploy.
        </p>
      </div>
    </div>
  );
}

function Root() {
  const route = useHashRoute();
  const [session, setSession] = useState(undefined);
  const [recovery, setRecovery] = useState(false);

  const [offline, setOffline] = useState(false);
  const [retry, setRetry] = useState(0);
  useEffect(() => watchSession(supabase.auth, (next, event) => {
    setOffline(false);
    setSession(next);
    if (!next) setRecovery(false);
    else if (event === 'PASSWORD_RECOVERY') setRecovery(true);
  }, () => setOffline(true)), [retry]);

  useEffect(() => {
    if (!offline) return;
    const reconnect = () => setRetry((n) => n + 1);
    window.addEventListener('online', reconnect);
    return () => window.removeEventListener('online', reconnect);
  }, [offline]);

  if (offline) return (
    <div className="center-page">
      <div className="card narrow">
        <p>{translate('err_network')}</p>
        <button className="btn" onClick={() => setRetry((n) => n + 1)}>{translate('tryAgain')}</button>
      </div>
    </div>
  );
  if (session === undefined) return <div className="center-page muted">{translate('loading')}</div>;
  if (recovery) return <NewPassword onDone={() => setRecovery(false)} />;
  // The download page is public: friends can get the app before they have an account.
  if (!session && route.page === 'download') return <main className="container"><Download /></main>;
  if (!session && route.page === 'terms') return <main className="container"><Terms /></main>;
  if (!session && route.page === 'privacy') return <main className="container"><Privacy /></main>;
  if (!session) return <Auth />;
  return <SignedIn key={session.user.id} accountId={session.user.id} />;
}

function useHashRoute() {
  const [hash, setHash] = useState(window.location.hash || '#/');
  useEffect(() => {
    const onChange = () => {
      setHash(window.location.hash || '#/');
      window.scrollTo(0, 0);
    };
    window.addEventListener('hashchange', onChange);
    return () => window.removeEventListener('hashchange', onChange);
  }, []);
  const parts = hash.replace(/^#\/?/, '').split('/').filter(Boolean);
  return { page: parts[0] || 'feed', param: parts[1] ? decodeURIComponent(parts[1]) : null };
}

const SWITCH_SIGNAL = 'porch-profile-changed';

function SignedIn({ accountId }) {
  const [scope] = useState(profileScope);
  const [switching, setSwitching] = useState(false);
  useEffect(() => () => { scope.close(); }, [scope]);

  const resetView = useCallback((keepRoute = false) => {
    if (!keepRoute) window.history.replaceState(null, '', '#/');
    window.location.reload();
  }, []);

  const invalidate = useCallback(() => {
    if (!scope.close()) return false;
    setLoadError(null);
    setSwitching(true);
    return true;
  }, [scope]);
  const [profiles, setProfiles] = useState(null); // all of this account's profiles
  const [activeId, setActiveId] = useState(null);
  // Staff role and permissions. Only used to show or hide buttons: the
  // database checks every action itself.
  const [staff, setStaff] = useState({ role: null, permissions: [] });
  const [missing, setMissing] = useState(false);
  const [loadError, setLoadError] = useState(null);
  const [rel, setRel] = useState({ friends: new Set(), incoming: [], outgoing: new Set() });
  const [unread, setUnread] = useState(0);
  const { version, chatVersion } = useLiveVersion(!switching);
  const [chatUnread, setChatUnread] = useState(0);
  const [banned, setBanned] = useState(false);
  const route = useHashRoute();
  const t = useT();

  const me = switching ? null : profiles?.find((p) => p.id === activeId) || null;
  const can = useCallback((perm) => staff.permissions.includes(perm), [staff]);
  const isAdmin = staff.role === 'owner' || staff.role === 'admin';
  const presence = usePresence(me);
  useBrowserNotifications(me, scope);
  // Unread counts in the browser tab title, like "(3) Porch".
  useEffect(() => {
    const n = !me ? 0 : (unread || 0) + (chatUnread || 0);
    const base = document.title.replace(/^\(\d+\+?\) /, '');
    document.title = n > 0 ? `(${n > 99 ? '99+' : n}) ${base}` : base;
    return () => { document.title = base; };
  }, [unread, chatUnread, me?.id]);
  const myId = me?.id;

  useEffect(() => {
    if (!myId || route.page !== 'notice') return;
    window.location.hash = notificationRoute(window.location.hash, myId);
  }, [myId, route.page, route.param]);

  const refreshMe = useCallback(async () => {
    if (scope.closed) return;
    const current = scope.begin();
    const [ownedResult, staffResult, pagesResult] = await Promise.all([
      supabase.from('profile_owners').select('is_main, profile:profiles(*)').eq('owner_id', accountId),
      supabase.rpc('my_staff'),
      supabase.from('page_admins').select('role, page:profiles!page_admins_page_id_fkey(*)').eq('owner_id', accountId),
    ]);
    if (!current()) return;
    // Match RLS exactly, including revoked page access. Never infer a
    // personal profile from missing settings or a failed page lookup.
    const { data: id, error: identityError } = await supabase.rpc('me');
    if (!current()) return;
    if (scope.active && !identityError && id !== scope.active) {
      if (invalidate()) resetView();
      return;
    }
    const error = identityError || ownedResult.error || pagesResult.error;
    if (error) {
      setLoadError(friendlyError(error));
      return;
    }
    const { data: owned } = ownedResult;
    const { data: pages } = pagesResult;
    const { data: admin } = staffResult;
    setLoadError(null);
    supabase.rpc('is_banned').then(({ data }) => { if (current()) setBanned(Boolean(data)); });
    const list = (owned || [])
      .filter((o) => o.profile)
      .map((o) => ({ ...o.profile, is_main: o.is_main }))
      .sort((a, b) => (b.is_main - a.is_main) || a.created_at.localeCompare(b.created_at));
    // Pages you run come after your profiles, so you can switch into them too.
    for (const pa of pages || []) if (pa.page) list.push({ ...pa.page, is_main: false, page_role: pa.role });
    if (!id && list.length === 0) return setMissing(true);
    if (!list.some((p) => p.id === id)) return setLoadError(translate('loadFailed'));
    if (!scope.accept(id)) {
      if (invalidate()) resetView();
      return;
    }
    setMissing(false);
    setProfiles(list);
    setActiveId(id);
    setStaff({ role: admin?.role || null, permissions: admin?.permissions || [] });
  }, [accountId, scope, invalidate, resetView]);

  const switchProfile = useCallback(async (profileId, keepRoute = false) => {
    if (!invalidate()) return;
    const { error } = await supabase.rpc('set_active_profile', { p: profileId });
    if (error) {
      // Even a lost response may have committed. Recheck before rendering.
      setLoadError(friendlyError(error));
      return;
    }
    try { localStorage.setItem(SWITCH_SIGNAL, crypto.randomUUID()); } catch { /* storage disabled */ }
    resetView(keepRoute);
  }, [invalidate, resetView]);

  const refreshRel = useCallback(async () => {
    if (myId) setRel(await fetchFriendships(myId));
  }, [myId]);

  const refreshUnread = useCallback(async () => {
    if (!myId) return;
    const { count } = await supabase
      .from('notifications')
      .select('id', { count: 'exact', head: true })
      .eq('user_id', myId)
      .eq('read', false);
    setUnread(count || 0);
  }, [myId]);

  useEffect(() => {
    refreshMe();
  }, [refreshMe, version]);

  // A page switch may originate in a different tab or on Android.
  useEffect(() => {
    if (!activeId || switching) return;
    const check = async () => {
      if (scope.closed || document.hidden) return;
      const { data, error } = await supabase.rpc('me');
      if (!error && data !== activeId && invalidate()) resetView();
    };
    const onStorage = (e) => {
      if (e.key === SWITCH_SIGNAL && invalidate()) resetView();
    };
    document.addEventListener('visibilitychange', check);
    window.addEventListener('online', check);
    window.addEventListener('pageshow', check);
    window.addEventListener('storage', onStorage);
    return () => {
      document.removeEventListener('visibilitychange', check);
      window.removeEventListener('online', check);
      window.removeEventListener('pageshow', check);
      window.removeEventListener('storage', onStorage);
    };
  }, [activeId, switching, scope, invalidate, resetView]);

  useEffect(() => {
    refreshRel();
    refreshUnread();
  }, [refreshRel, refreshUnread, version]);

  // Total unread chat messages for the Chats tab.
  useEffect(() => {
    if (!myId) return;
    let live = true;
    supabase.rpc('my_chats').then(async ({ data, error }) => {
      if (!live || scope.closed || error) return;
      const identity = await supabase.rpc('me');
      if (!live || scope.closed || identity.error) return;
      if (identity.data !== myId) {
        if (invalidate()) resetView();
        return;
      }
      setChatUnread((data || []).reduce((n, c) => n + Number(c.unread || 0), 0));
    });
    return () => { live = false; };
  }, [myId, chatVersion, scope, invalidate, resetView]);

  // Live state for a person, or null when their privacy setting hides it
  // (the database only sends the statuses you are allowed to see).
  const statusOf = useCallback(
    (id) => presence[id] || (id === myId ? { state: 'online', activity: me?.activity || '' } : null),
    [presence, myId, me?.activity],
  );

  const ctx = useMemo(
    () => ({
      me, profiles, accountId, isAdmin, staff, can, switchProfile, banned,
      refreshMe, rel, refreshRel, version, chatVersion, chatUnread, statusOf, unread, refreshUnread,
    }),
    [me, profiles, accountId, isAdmin, staff, can, switchProfile, banned, refreshMe, rel, refreshRel, version, chatVersion, chatUnread,
     statusOf, unread, refreshUnread],
  );

  if (missing && !switching) {
    return (
      <div className="center-page">
        <div className="card narrow">
          <p>{t('noProfile')}</p>
          <button className="btn" onClick={() => supabase.auth.signOut({ scope: 'local' })}>{t('signOut')}</button>
        </div>
      </div>
    );
  }
  if (loadError && !me) {
    return (
      <div className="center-page">
        <div className="card narrow">
          <p>{t('loadFailed')}</p>
          <p className="muted small">{loadError}</p>
          <div className="row">
            <button className="btn" onClick={() => { if (switching) resetView(); else { setLoadError(null); refreshMe(); } }}>{t('tryAgain')}</button>
            <button className="btn ghost" onClick={() => supabase.auth.signOut({ scope: 'local' })}>{t('signOut')}</button>
          </div>
        </div>
      </div>
    );
  }
  if (!me) return <div className="center-page muted">{t('loading')}</div>;

  let page;
  if (route.page === 'u' && route.param) page = <Profile username={route.param} />;
  else if (route.page === 'p' && route.param) page = <SinglePost id={route.param} />;
  else if (route.page === 'alerts') page = <Notifications />;
  else if (route.page === 'chats') page = <ChatList />;
  else if (route.page === 'c' && route.param) page = <ChatView key={route.param} chatId={route.param} />;
  else if (route.page === 'people') page = <People />;
  else if (route.page === 'search') page = <Search initial={route.param || ''} />;
  else if (route.page === 'groups') page = <GroupsList />;
  else if (route.page === 'g' && route.param) page = <GroupView key={route.param} slug={route.param} />;
  else if (route.page === 'pages') page = <PagesList />;
  else if (route.page === 'settings') page = <Settings section={route.param} />;
  else if (route.page === 'admin' && staff.role) page = <Admin />;
  else if (route.page === 'download') page = <Download signedIn />;
  else if (route.page === 'terms') page = <Terms signedIn />;
  else if (route.page === 'privacy') page = <Privacy signedIn />;
  else page = <Feed />;

  return (
    <AppContext.Provider value={ctx}>
      <Header page={route.page} />
      {banned && <div className="banned-bar">{t('bannedNotice')}</div>}
      <main className={`container ${route.page === 'c' ? 'chat-page' : ''} ${route.page === 'admin' ? 'admin-page' : ''}`}>
        {route.page !== 'c' && route.page !== 'admin' && <SiteAnnouncement />}
        {route.page === 'feed' && <GetAppBar />}
        {page}
      </main>
    </AppContext.Provider>
  );
}

// The owner's message to everyone (set in the staff dashboard). Closing it hides
// that version of the message on this device; a new message shows again.
function SiteAnnouncement() {
  const [a, setA] = useState(null);
  const [hidden, setHidden] = useState(() => localStorage.getItem('porch.announce.hidden'));
  useEffect(() => {
    const load = () => supabase.from('site_announcement').select('body, link, tone, updated_at').maybeSingle()
      .then(({ data }) => setA(data || null)); // before update 010 the table is missing: show nothing
    load();
    const ch = supabase.channel('site-announcement')
      .on('postgres_changes', { event: '*', schema: 'public', table: 'site_announcement' }, load)
      .subscribe();
    return () => { supabase.removeChannel(ch); };
  }, []);
  if (!a || hidden === a.updated_at) return null;
  return (
    <div className="app-announce">
      <AnnouncementBar a={a} onClose={() => { localStorage.setItem('porch.announce.hidden', a.updated_at); setHidden(a.updated_at); }} />
    </div>
  );
}
