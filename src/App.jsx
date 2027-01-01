import { Welcome } from './components/Welcome.jsx';
import { forgetMe, loadProfileBundle, rememberedMe, rememberMe, whoAmI } from './lib/profileBundle.js';
import { Component, Suspense, useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { accounts, supabase, isConfigured } from './supabase.js';
import { afterJoining, atName, chatLinkAt, groupAt } from './lib/publicPage.js';
import { APP } from './config.js';
import { AppContext, useLiveVersion, usePresence } from './lib/live.js';
import { startScrollMemory } from './lib/scrollMemory.js';
import { startTabSwipe } from './lib/tabSwipe.js';
import { CallCorner } from './components/Call.jsx';
import { useStatusClock } from './lib/myStatus.js';
import { useBrowserNotifications } from './lib/browserNotify.js';
import { forgetChatFiles } from './lib/attachment.js';
import { forgetDrafts } from './lib/drafts.js';
import { fetchFriendships, forgetChats, friendlyError, loadMyChats } from './lib/util.js';
import { translate, useT } from './lib/i18n.jsx';
import Auth, { NewPassword } from './components/Auth.jsx';
import Header from './components/Header.jsx';
import Feed from './components/Feed.jsx';
import { AnnouncementBar } from './components/AnnouncementBar.jsx';
import { SinglePost } from './components/Feed.jsx';
import { FeedbackHost, showError } from './lib/feedback.jsx';
import Download, { GetAppBar } from './components/Download.jsx';
import { lazyPage } from './lib/lazyPage.js';
import { closeView, viewAs } from './lib/viewAs.js';
import { countChats, freshChats } from './lib/chatBell.js';
import ViewBar from './components/ViewBar.jsx';
import ChatSkeleton from './components/ChatSkeleton.jsx';

// Not needed for the first screen: downloaded when opened (chats a moment after start, so they open at once).
const chat = () => import('./components/Chat.jsx');
import { callFirst } from './lib/callFirst.js';
import { namesFrom } from './lib/mentionNames.js';
import { SuspendedLine } from './components/Suspended.jsx';

namesFrom(async (list) => (await supabase.rpc('people_by_username', { p_names: list }).throwOnError()).data);
const ChatList = lazyPage(chat, 'ChatList');
const ChatView = lazyPage(chat, 'ChatView');
const RecentCalls = lazyPage(() => import('./components/RecentCalls.jsx'), 'RecentCalls');
const Profile = lazyPage(() => import('./components/Profile.jsx'));
const Notifications = lazyPage(() => import('./components/Notifications.jsx'));
const People = lazyPage(() => import('./components/People.jsx'));
const Search = lazyPage(() => import('./components/Search.jsx'));
const TagPage = lazyPage(() => import('./components/TagPage.jsx'));
const SavedPage = lazyPage(() => import('./components/Saved.jsx'));
const Settings = lazyPage(() => import('./components/Settings.jsx'));
const Admin = lazyPage(() => import('./components/Admin.jsx'));

const GroupsList = lazyPage(() => import('./components/Groups.jsx'), 'GroupsList');
const GroupView = lazyPage(() => import('./components/Groups.jsx'), 'GroupView');
const PagesList = lazyPage(() => import('./components/Pages.jsx'), 'PagesList');
const CoinsPage = lazyPage(() => import('./components/Coins.jsx'));
const CoinShop = lazyPage(() => import('./components/CoinShop.jsx'));
const Apps = lazyPage(() => import('./components/apps/Apps.jsx'));
const JoinChat = lazyPage(() => import('./components/JoinChat.jsx'));
const PublicGroup = lazyPage(() => import('./components/PublicGroup.jsx'));
const PublicPage = lazyPage(() => import('./components/PublicPage.jsx'));
const Terms = lazyPage(() => import('./components/Legal.jsx'), 'Terms');
const Privacy = lazyPage(() => import('./components/Legal.jsx'), 'Privacy');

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

  useEffect(() => {
    let last = null; // whose sign-in this tab shows
    supabase.auth.getSession().then(({ data }) => { last ||= data.session?.user.id; setSession(data.session); });
    const { data } = supabase.auth.onAuthStateChange((event, s) => {
      // Another account took over, here or in another tab: start fresh, so nothing of the one before is on screen.
      if (s && last && s.user.id !== last) {
        if (viewAs) return closeView();
        try { sessionStorage.clear(); } catch { /* blocked */ }
        window.location.hash = '#/';
        return window.location.reload();
      }
      if (event === 'SIGNED_OUT') { forgetMe(); forgetChats(); forgetChatFiles(); forgetDrafts(); accounts?.drop(last); }
      last = s?.user.id || null;
      setSession(s);
      if (event === 'PASSWORD_RECOVERY') setRecovery(true);
    });
    return () => data.subscription.unsubscribe();
  }, []);

  if (session === undefined) return <div className="center-page muted">{translate('loading')}</div>;
  if (recovery) return <NewPassword onDone={() => setRecovery(false)} />;
  // The download page is public: friends can get the app before they have an account.
  if (!session && route.page === 'download') return <main className="container"><Download /></main>;
  if (!session && route.page === 'terms') return <main className="container"><Suspense fallback={null}><Terms /></Suspense></main>;
  if (!session && route.page === 'privacy') return <main className="container"><Suspense fallback={null}><Privacy /></Suspense></main>;
  // Somebody's public page (update 173): porch.bd/@name, or an older link to their profile. Joining there leads back to them.
  const visiting = atName(window.location.pathname);
  if (visiting && session && !window.location.search.includes('look')) return <GoTo url={`/#/u/${visiting}`} />;
  if (visiting) return <Suspense fallback={null}><PublicPage name={visiting} signedIn={!!session} /></Suspense>;
  if (!session && route.page === 'u' && route.param) return <Suspense fallback={null}><PublicPage key={route.param} name={route.param} /></Suspense>;
  // A group's link (update 195): porch.bd/g/name, or the older #/g/name. Joining there leads back to the group.
  const group = groupAt(window.location.pathname) || (!session && route.page === 'g' && groupAt(`/g/${route.param}`));
  if (group && session) return <GoTo url={`/#/g/${group}`} />;
  if (group) return <Suspense fallback={null}><PublicGroup key={group} slug={group} /></Suspense>;
  // A group chat's link, porch.bd/j/secret: the same, and somebody signed in is asked there whether they want to join.
  const chatLink = chatLinkAt(window.location.pathname) || (!session && route.page === 'j' && chatLinkAt(`/j/${route.param}`));
  if (chatLink && session) return <GoTo url={`/#/j/${chatLink}`} />;
  if (chatLink) return <Suspense fallback={null}><PublicGroup key={chatLink} slug={chatLink} chat /></Suspense>;
  const joining = ['join', 'signin'].includes(route.page) && route.param;
  if (session && joining) return <GoTo url={afterJoining(route.param)} />;
  if (!session) return <Auth key={route.page} start={joining && route.page === 'join' ? 'signup' : 'signin'} />;
  // The owner's read-only view: the same site, loaded as the viewed person (the sign-in stays the owner's).
  if (viewAs) return <><ViewBar /><SignedIn accountId={viewAs.account} /></>;
  return <SignedIn accountId={session.user.id} />;
}

function GoTo({ url }) {
  useEffect(() => { window.location.replace(url); }, [url]);
  return null;
}

let routeScroll = null;

function useHashRoute() {
  const [hash, setHash] = useState(window.location.hash || '#/');
  useEffect(startTabSwipe, []);
  useEffect(() => {
    routeScroll ||= startScrollMemory();
    const onChange = () => {
      setHash(window.location.hash || '#/');
      routeScroll(); // top for a new page; Back returns to where you were
    };
    window.addEventListener('hashchange', onChange);
    return () => window.removeEventListener('hashchange', onChange);
  }, []);
  const parts = hash.replace(/^#\/?/, '').split('/').filter(Boolean);
  return { page: parts[0] || 'feed', param: parts[1] ? decodeURIComponent(parts[1]) : null, sub: parts[2] ? decodeURIComponent(parts[2]) : null };
}

function SignedIn({ accountId }) {
  const [before] = useState(() => (viewAs ? null : rememberedMe(accountId))); // as this browser saw you last
  const shownAs = useRef(before?.active);
  const [profiles, setProfiles] = useState(before?.list || null); // all of this account's profiles
  const [activeId, setActiveId] = useState(before?.active || null);
  // Staff role and permissions. Only used to show or hide buttons: the
  // database checks every action itself.
  const [staff, setStaff] = useState({ role: null, permissions: [] });
  const [missing, setMissing] = useState(false);
  const [loadError, setLoadError] = useState(null);
  const [rel, setRel] = useState({ friends: new Set(), incoming: [], outgoing: new Set() });
  const [unread, setUnread] = useState(0);
  const { version, chatVersion, feedVersion } = useLiveVersion(activeId);
  const [chatUnread, setChatUnread] = useState(0);
  const [limits, setLimits] = useState([]);   // a ban, a suspension or limits on some things (database update 178)
  const ban = limits.find((l) => l.kind !== 'limit') || null;
  const banned = Boolean(ban);
  const limited = limits.some((l) => l.messages) ? 'messages' : '';
  const route = useHashRoute();
  const t = useT();

  const me = profiles?.find((p) => p.id === activeId) || null;
  const can = useCallback((perm) => staff.permissions.includes(perm), [staff]);
  const isAdmin = staff.role === 'owner' || staff.role === 'admin';
  const presence = usePresence(me);
  useBrowserNotifications(viewAs ? null : me);
  // Unread counts in the browser tab title, like "(3) Porch".
  useEffect(() => {
    const n = (unread || 0) + (chatUnread || 0);
    const base = document.title.replace(/^\(\d+\+?\) /, '');
    document.title = n > 0 ? `(${n > 99 ? '99+' : n}) ${base}` : base;
  }, [unread, chatUnread]);
  const myId = me?.id;

  // Suspended, or not any more, or for another reason: asked again when you come back or open another page.
  const banAsked = useRef(0);
  const refreshBan = useCallback(async () => {
    banAsked.current = Date.now();
    if (viewAs) return;
    const { data, error } = await supabase.rpc('my_limits');
    if (!error) setLimits((old) => (JSON.stringify(old) === JSON.stringify(data) ? old : data || []));
  }, []);

  const refreshMe = useCallback(async () => {
    const [{ owned, error, settings, pages }, { data: admin, error: staffError }] = await Promise.all([
      loadProfileBundle(supabase, accountId, viewAs),
      supabase.rpc('my_staff'),
    ]);
    if (error) {
      // show the problem instead of loading forever
      console.error('[Porch] profile load failed', error);
      setLoadError(friendlyError(error));
      return;
    }
    setLoadError(null);
    refreshBan();
    const now = whoAmI({ owned: viewAs ? owned?.filter((o) => o.profile?.id === viewAs.profile) : owned, settings, pages: viewAs ? pages?.filter((o) => o.page?.id === viewAs.profile) : pages });
    if (!now) { forgetMe(); return setMissing(true); }
    if (!viewAs) rememberMe(accountId, now);
    // Switched on another device since: start fresh as that profile, so nothing of the other one stays on screen.
    if (shownAs.current && shownAs.current !== now.active) { shownAs.current = null; return window.location.reload(); }
    shownAs.current = null;
    // Nothing changed: keep the same objects, or everything that looks at your profile asks the server again.
    setProfiles((old) => (JSON.stringify(old) === JSON.stringify(now.list) ? old : now.list));
    setActiveId(now.active);
    // When the server didn't answer about the role, keep the one known, or the staff tools vanish for a while.
    if (viewAs || !staffError) setStaff(viewAs ? { role: null, permissions: [] } : { role: admin?.role || null, permissions: admin?.permissions || [] });
  }, [accountId, refreshBan]);
  useStatusClock(supabase, me, refreshMe, viewAs);

  // Switching profile: save it, then reload so every screen starts fresh.
  const switchProfile = useCallback(async (profileId) => {
    if (!(await callFirst())) return undefined;
    const { error } = await supabase.rpc('set_active_profile', { p: profileId });
    if (error) return showError(error);
    forgetMe();
    window.location.hash = '#/';
    window.location.reload();
  }, []);

  const refreshRel = useCallback(async () => {
    if (!myId) return;
    const next = await fetchFriendships(myId);
    // A failed try keeps the friends you already see, instead of showing none.
    setRel((old) => (next.error ? { ...old, error: old.loaded ? null : next.error } : { ...next, loaded: true }));
  }, [myId]);

  const refreshUnread = useCallback(async () => {
    if (!myId) return;
    const { count, error } = await supabase
      .from('notifications')
      .select('id', { count: 'exact', head: true })
      .eq('user_id', myId)
      .is('chat_id', null).eq('read', false);
    if (!error) setUnread(count || 0);
  }, [myId]);

  useEffect(() => {
    refreshMe();
  }, [refreshMe, version]);

  useEffect(() => {
    if (!accountId || viewAs) return undefined;
    const again = () => { if (document.visibilityState === 'visible' && Date.now() - banAsked.current > (banned ? 5000 : 60000)) refreshBan(); };
    document.addEventListener('visibilitychange', again);
    window.addEventListener('hashchange', again);
    return () => { document.removeEventListener('visibilitychange', again); window.removeEventListener('hashchange', again); };
  }, [accountId, banned, refreshBan]);

  // The profile in use is shared by all your devices. Coming back to this tab after
  // switching on the phone: start fresh as that profile, so the site and the database agree.
  useEffect(() => {
    if (!accountId || !activeId || viewAs) return undefined;
    let last = 0;
    const check = async () => {
      if (document.visibilityState !== 'visible' || Date.now() - last < 20000) return;
      last = Date.now();
      const { data } = await supabase.from('account_settings').select('active_profile').eq('owner_id', accountId).maybeSingle();
      if (data?.active_profile && data.active_profile !== activeId) window.location.reload();
    };
    document.addEventListener('visibilitychange', check);
    return () => document.removeEventListener('visibilitychange', check);
  }, [accountId, activeId]);

  useEffect(() => {
    refreshRel();
    refreshUnread();
  }, [refreshRel, refreshUnread, version]);

  // Chats next, once the first screen is up.
  useEffect(() => {
    const timer = setTimeout(() => [ChatList, Profile, Notifications, People, Search].forEach((p) => p.preload()), 2500);
    return () => clearTimeout(timer);
  }, []);

  const updateChatUnread = useCallback((rows, looking = false) => {
    setChatUnread(viewAs ? freshChats(rows, null) : countChats(myId, rows, looking)); // the owner's view remembers nothing
  }, [myId]);

  useEffect(() => {
    if (!myId) return;
    let active = true;
    loadMyChats(`${myId}:${chatVersion}`).then(({ data }) => { if (active && data) updateChatUnread(data); });
    return () => { active = false; };
  }, [myId, chatVersion, updateChatUnread]);

  // Live state for a person, or null when their privacy setting hides it
  // (the database only sends the statuses you are allowed to see).
  const statusOf = useCallback(
    (id) => presence[id] || (id === myId ? { state: 'online', activity: me?.activity || '' } : null),
    [presence, myId, me?.activity],
  );

  const ctx = useMemo(
    () => ({
      me, profiles, accountId, isAdmin, staff, can, switchProfile, banned, ban, limited,
      refreshMe, rel, refreshRel, version, feedVersion, chatVersion, chatUnread, updateChatUnread, statusOf, unread, refreshUnread,
    }),
    [me, profiles, accountId, isAdmin, staff, can, switchProfile, banned, ban, limited, refreshMe, rel, refreshRel, version, feedVersion, chatVersion, chatUnread, updateChatUnread,
     statusOf, unread, refreshUnread],
  );

  if (missing) {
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
            <button className="btn" onClick={() => { setLoadError(null); refreshMe(); }}>{t('tryAgain')}</button>
            <button className="btn ghost" onClick={() => supabase.auth.signOut({ scope: 'local' })}>{t('signOut')}</button>
          </div>
        </div>
      </div>
    );
  }
  if (!me) return <div className="center-page muted">{t('loading')}</div>;
  if (route.page === 'add-account' && accounts) return <Auth adding={me} accountId={accountId} />;

  let page;
  if (route.page === 'u' && route.param) page = <Profile username={route.param} />;
  else if (route.page === 'p' && route.param) page = <SinglePost id={route.param} />;
  else if (route.page === 'alerts') page = <Notifications />;
  else if (route.page === 'chats' && route.param === 'calls') page = <RecentCalls key={myId} />;
  else if (route.page === 'chats') page = <ChatList key={myId} section={route.param} />;
  else if (route.page === 'c' && route.param) page = <ChatView key={route.param} chatId={route.param} />;
  else if (route.page === 'people') page = <People />;
  else if (route.page === 'search') page = <Search initial={route.param || ''} />;
  else if (route.page === 'tag' && route.param) page = <TagPage tag={route.param} />;
  else if (route.page === 'saved') page = <SavedPage key={myId} />;
  else if (route.page === 'coins') page = <CoinsPage key={myId} />;
  else if (route.page === 'shop') page = <CoinShop key={myId} />;
  else if (route.page === 'apps') page = <Apps key={myId} app={route.param} sub={route.sub} />;
  else if (route.page === 'groups') page = <GroupsList />;
  else if (route.page === 'j' && chatLinkAt(`/j/${route.param}`)) page = <JoinChat key={route.param} code={chatLinkAt(`/j/${route.param}`)} />;
  else if (route.page === 'g' && route.param) page = <GroupView key={route.param} slug={route.param} />;
  else if (route.page === 'pages') page = <PagesList />;
  else if (route.page === 'settings') page = <Settings section={route.param} />;
  else if (route.page === 'admin' && staff.role) page = <Admin tab={route.param} />;
  else if (route.page === 'download') page = <Download signedIn />;
  else if (route.page === 'terms') page = <Terms signedIn />;
  else if (route.page === 'privacy') page = <Privacy signedIn />;
  else page = <Feed />;

  return (
    <AppContext.Provider value={ctx}>
      {!viewAs && <CallCorner me={me} />}
      {route.page === 'feed' && !viewAs && <Welcome key={myId} />}
      <Header page={route.page} />
      <main className={`container ${route.page === 'c' ? 'chat-page' : ''} ${route.page === 'admin' ? 'admin-page' : ''}`}>
        {(route.page === 'feed' || route.page === 'settings') && limits.map((l) => <SuspendedLine key={`${l.kind}${l.profile}`} item={l} onChanged={refreshBan} />)}
        {route.page !== 'c' && route.page !== 'admin' && <SiteAnnouncement />}
        {route.page === 'feed' && <GetAppBar />}
        <Suspense fallback={route.page === 'c' ? <ChatSkeleton label={t('loading')} /> : <p className="muted center">{t('loading')}</p>}>{page}</Suspense>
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
