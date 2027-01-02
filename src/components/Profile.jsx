import { forgetMe } from '../lib/profileBundle.js';
import { callFirst } from '../lib/callFirst.js';
import { LINK_KINDS, hasTeam } from '../lib/verification.js';
import { useLook } from '../lib/looks.js';
import ShopEffect from './ShopEffect.jsx';
import { viewAs } from '../lib/viewAs.js';
import { followersAmong } from '../lib/feedExtras.js';
import HighlightsRow from './Highlights.jsx';
import { PhotoCrop } from './PhotoCrop.jsx';
import { fastPhoto } from '../lib/photoHost.js';
import { Suspense, useCallback, useEffect, useState } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { Composer } from './Feed.jsx';
import { QrSheet } from './QrCard.jsx';
import { Icon } from './Icons.jsx';
import { supabase } from '../supabase.js';
import { SwitchTo, signOutText } from './SavedAccounts.jsx';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges, loadBadgeCatalog, nameNow, uploadPhoto, friendlyError } from '../lib/util.js';
import { noteFollow, relationTo, removeFriendship } from '../lib/friends.js';
import { Avatar, BadgeArt, BadgeList, NameBadges, PersonName, StatusLine, avatarColor, CoverPhoto } from './Bits.jsx';
import { coverMoves, coverPlace, placeWords, plainCover } from '../lib/coverPlace.js';
import { PostList, PostsOrReposts } from './Feed.jsx';
import { About, AboutFields, profileCompletion, useAboutForm } from './ProfileAbout.jsx';
import { ResultSheet } from './Tests.jsx';
import { testBadges } from '../lib/tests.js';
import { UsernameHint, USERNAME_PATTERN, cleanUsername } from './UsernameHint.jsx';
import { PeopleLists } from './PeopleLists.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { lazyPage } from '../lib/lazyPage.js';

// Downloaded only when used: the style picker (with the shop), page admins and the staff's tools.
const OwnerGlance = lazyPage(() => import('./PersonNumbers.jsx'), 'OwnerGlance');
const MyStyle = lazyPage(() => import('./MyStyle.jsx'));
const ProfilePreview = lazyPage(() => import('./ProfilePreview.jsx'));
const PageAdmins = lazyPage(() => import('./Pages.jsx'), 'PageAdmins');
const PageTeam = lazyPage(() => import('./Team.jsx'), 'PageTeam');
const TeamAsk = lazyPage(() => import('./Team.jsx'), 'TeamAsk');
const staffTools = () => import('./StaffTools.jsx');
const BadgeTools = lazyPage(staffTools, 'BadgeTools');
const NoticeTool = lazyPage(() => import('./FromPorch.jsx'), 'NoticeTool');
const OwnerEditTool = lazyPage(staffTools, 'OwnerEditTool');
const ReachTool = lazyPage(staffTools, 'ReachTool');
const RestrictTools = lazyPage(staffTools, 'RestrictTools');

// Profiles seen lately (this tab only, keyed by the profile in use): going back is instant.
const profileMemory = new Map();

function BadgeDisplay({ id, visible, reload }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [earned, setEarned] = useState(null);
  const [shown, setShown] = useState(visible);
  const [busy, setBusy] = useState(() => new Set());
  useEffect(() => setShown(visible), [visible]);
  async function load() {
    const [{ data, error }, catalog] = await Promise.all([
      supabase.rpc('earned_badges', { p_profile: id }), loadBadgeCatalog(),
    ]);
    if (error) return showError(error);
    const keys = new Set(data || []);
    setEarned([...keys].map(key => catalog[key]).filter(Boolean));
  }
  async function toggle(key, show) {
    if (busy.has(key)) return;
    setBusy(b => new Set(b).add(key));
    setShown(s => show ? [...s, key] : s.filter(k => k !== key)); // at once; put back if it fails
    const row = { profile_id: id, badge_key: key };
    const table = supabase.from('hidden_badges');
    const { error } = await (show ? table.delete().match(row) : table.insert(row));
    if (error) { setShown(s => show ? s.filter(k => k !== key) : [...s, key]); showError(error); }
    else await reload();
    setBusy(b => { const n = new Set(b); n.delete(key); return n; });
  }
  // All hidden, or none at all? Only someone who has a badge gets the button.
  useEffect(() => { if (!visible.length) load(); }, [id]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!open && !visible.length && !earned?.length) return null;
  const allOn = earned?.length && earned.every(b => shown.includes(b.key));
  return (
    <>
      <button type="button" className="badge-chip badge-manage" onClick={() => { setOpen(true); load(); }}>
        {t(visible.length ? 'badges_choose' : 'yourBadges')}
      </button>
      {open && (
        <div className="modal-backdrop" onClick={() => setOpen(false)}>
          <div className="modal card badge-sheet" role="dialog" aria-modal="true" aria-label={t('yourBadges')} onClick={e => e.stopPropagation()}>
            <h2>{t('yourBadges')}</h2>
            <p className="small muted">{t('yourBadgesHelp')}</p>
            {earned === null && <p className="muted">{t('loading')}</p>}
            {earned?.length === 0 && <p className="small muted">{t('noEarnedBadges')}</p>}
            {earned?.length > 0 && (
              <div className="row end">
                <button type="button" className="link-btn small" onClick={() => earned.forEach(b => toggle(b.key, !allOn))}>{allOn ? t('hideAll') : t('showAll')}</button>
              </div>
            )}
            {earned?.map(b => (
              <label key={b.key} className="badge-card">
                <BadgeArt name={b.icon} size={40} />
                <span className="grow">
                  <strong>{b.name}</strong>
                  {b.description && <span className="small muted block">{b.description}</span>}
                </span>
                <input type="checkbox" className="switch" checked={shown.includes(b.key)} disabled={busy.has(b.key)}
                  onChange={e => toggle(b.key, e.target.checked)} />
              </label>
            ))}
            <div className="row end"><button className="btn primary" onClick={() => setOpen(false)}>{t('done')}</button></div>
          </div>
        </div>
      )}
    </>
  );
}

function ProfileSkeleton() {
  return (
    <div className="skel-profile" aria-busy="true">
      <div className="skel skel-cover" />
      <div className="skel skel-circle skel-profile-avatar" />
      <div className="skel skel-line" style={{ width: '45%', height: 18 }} />
      <div className="skel skel-line" style={{ width: '30%' }} />
      <div className="skel skel-line" style={{ width: '70%', marginTop: 14 }} />
    </div>
  );
}

export default function Profile({ username }) {
  const [friendBusy, setFriendBusy] = useState(false);
  const { me, rel, refreshRel, version, isAdmin, can, staff, profiles } = useApp();
  const staffTools = isAdmin || can('users.restrict') || can('notice.send') || can('content.boost') || can('badges.manage');
  const t = useT();
  // the last view of this profile (this tab), shown at once while it is checked again
  const seen = profileMemory.get(`${me.id}/${username.toLowerCase()}`);
  const [profile, setProfile] = useState(seen ? seen.profile : undefined);
  const [badges, setBadges] = useState(seen?.badges || []);
  const [about, setAbout] = useState(null); // someone's About, for the badges of their test results
  const [result, setResult] = useState(null);
  const closeResult = useCallback(() => setResult(null), []);
  const [blocked, setBlocked] = useState(seen?.blocked || false);
  const [editing, setEditing] = useState(false);
  const [repostsOf, setRepostsOf] = useState(null); // the profile whose Reposts tab is open
  const [styling, setStyling] = useState(false);
  const [previewing, setPreviewing] = useState(false); // "View as"
  const [counts, setCounts] = useState(seen?.counts || { followers: 0, following: 0 });
  const [following, setFollowing] = useState(seen?.following || false);
  const [followsMe, setFollowsMe] = useState(seen?.followsMe || false);
  const [messageAccess, setMessageAccess] = useState(null);
  const [canSee, setCanSee] = useState(seen ? seen.canSee : true); // false: a private profile you aren't allowed into
  const look = useLook(profile?.id);
  const [people, setPeople] = useState(null); // 'friends' | 'followers' | 'following' sheet, or null
  const closePeople = useCallback(() => setPeople(null), []);

  const load = useCallback(async () => {
    const key = `${me.id}/${username.toLowerCase()}`;
    setMessageAccess(null);
    const get = (name) => supabase.from('profiles').select('*').eq('username', name).maybeSingle();
    let { data, error } = await get(username);
    if (!data && !error) { const now = await nameNow(username); if (now && now !== username) ({ data } = await get(now)); } // an old username
    setProfile(data || null);
    if (!data) { profileMemory.delete(key); return; }
    // everything else about them at the same time (not one question after another)
    const [bs, { data: b }, { data: c }, { data: f }, { data: see, error: seeError }, { data: reach, error: reachError }, back] = await Promise.all([
      fetchBadges([data.id]).catch(() => ({})),
      supabase.from('blocks').select('blocked').eq('blocker', me.id).eq('blocked', data.id),
      supabase.rpc('follow_counts', { p: data.id }),
      supabase.from('follows').select('id').match({ follower: me.id, followee: data.id }),
      supabase.rpc('can_see_private', { p_viewer: me.id, p_owner: data.id }),
      supabase.rpc('can_reach', { a: me.id, b: data.id }),
      data.id === me.id ? new Set() : followersAmong(me.id, [data.id]),
    ]);
    const next = {
      profile: data,
      badges: bs[data.id] || [],
      blocked: (b || []).length > 0,
      counts: c || { followers: 0, following: 0 },
      // c.requested: our follow is still a request (needs database update 012)
      following: (f || []).length > 0 && !c?.requested,
      canSee: seeError ? true : see !== false,
      followsMe: back.has(data.id),
    };
    setBadges(next.badges); setBlocked(next.blocked); if (c) setCounts(c);
    setFollowing(next.following); setFollowsMe(next.followsMe); setCanSee(next.canSee);
    setMessageAccess({ key, allowed: !reachError && reach === true });
    profileMemory.set(key, next);
    if (profileMemory.size > 40) profileMemory.delete(profileMemory.keys().next().value);
  }, [username, me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  if (profile === undefined) return <ProfileSkeleton />;
  if (profile === null) return <p className="muted center">{t('noUser')}</p>;

  const isMe = profile.id === me.id;
  // Another profile or page of yours: you switch to it to edit it (never edit the wrong one).
  const mineOther = !isMe && Boolean(profiles?.some((x) => x.id === profile.id));
  const relation = relationTo(rel, profile.id);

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

  async function startChat() {
    const { data, error } = await supabase.rpc('start_direct_chat', { p_other: profile.id });
    if (error) return showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    window.location.hash = `#/c/${data}`;
  }

  async function toggleFollow() {
    if (counts.requested && !(await ask(t('cancelFollowRequest'), { danger: false }))) return;
    const { error } = following || counts.requested
      ? await supabase.from('follows').delete().match({ follower: me.id, followee: profile.id })
      : await supabase.from('follows').insert({ follower: me.id, followee: profile.id });
    if (error) showError(error, /row-level security/.test(error.message) ? t('cantFollow') : null);
    else if (!following && !counts.requested && profile.is_private && relation !== 'friends') toast(t('followRequested'));
    if (!error) noteFollow(profile.id, following || counts.requested ? null : profile.is_private && relation !== 'friends' ? 'requested' : 'following');
    refreshRel();
    load();
  }

  async function toggleBlock() {
    if (blocked) {
      await supabase.from('blocks').delete().match({ blocker: me.id, blocked: profile.id });
    } else {
      if (!(await ask(t('confirmBlockProfile', { name: profile.display_name })))) return;
      await supabase.from('blocks').insert({ blocker: me.id, blocked: profile.id });
    }
    refreshRel();
    load();
  }

  // Editing takes the whole page: the preview at the top of the editor shows
  // how the profile will look.
  if (isMe && editing) {
    const done = () => { setEditing(false); window.scrollTo(0, 0); };
    return (
      <>
        <EditProfile onSaved={done} isPage={profile.is_page} />
      </>
    );
  }

  if (isMe && previewing) return <Suspense fallback={<ProfileSkeleton />}><ProfilePreview profile={profile} counts={counts} onClose={() => { setPreviewing(false); window.scrollTo(0, 0); }} /></Suspense>;

  return (
    <div className={`profile-top ${look.profile ? 'themed-profile' : ''}`} data-wash={look.profile?.style} style={look.profile && { '--pa': look.profile.colors[0], '--pb': look.profile.colors[1] }}>
      {/* A cover photo, or a soft wash of the person's colour, like the app */}
      <div
        className={`profile-cover ${profile.cover_url && canSee ? '' : 'empty'}`}
        style={profile.cover_url && canSee ? undefined : { '--tint': look.profile?.colors[0] || avatarColor(profile.display_name) }}
      >
        {profile.cover_url && canSee && <CoverPhoto url={profile.cover_url} />}
      </div>
      {look.effect && <ShopEffect item={look.effect} tall />}
      <div className="card profile-head with-cover">
        <Avatar profile={profile} size={88} />
        <div className="grow">
          <h2 className="profile-name">
            <PersonName profile={profile} big /> <NameBadges profile={profile} openCompany />
            {profile.is_private && <span className="private-lock" title={t('privateProfile')}><Icon name="lock" size={16} /></span>}
          </h2>
          <p className="muted profile-handle">
            @{profile.username}
            {profile.is_page && profile.page_category && profile.page_category.toLowerCase() !== (profile.verified || '').toLowerCase() ? ` · ${profile.page_category}` : ''}
            {profile.verified && profile.verified !== 'staff' ? ` · ${t(`verified_${profile.verified}`)}` : ''}
          </p>
          {profile.bio && <p className="bio">{profile.bio}</p>}
          {!profile.is_page && <StatusLine id={profile.id} />}
          <p className="follow-counts">
            <button className="link-btn" onClick={() => setPeople('followers')}>
              <strong>{t.num(counts.followers)}</strong> {counts.followers === 1 ? t('followerWord') : t('followersWord')}
            </button>
            <span className="sep">·</span>
            <button className="link-btn" onClick={() => setPeople('following')}>
              <strong>{t.num(counts.following)}</strong> {t('followingWord')}
            </button>
            {!profile.is_page && !profile.is_bot && (<>
              <span className="sep">·</span>
              <button className="link-btn" onClick={() => setPeople('friends')}><strong>{t('list_friends')}</strong></button>
            </>)}
          </p>
          {people && (
            <PeopleLists profile={profile} start={people} mine={isMe} owned={isMe || mineOther} canSee={canSee}
              isFriend={relation === 'friends'} meId={me.id} onClose={closePeople}
              onChanged={() => supabase.rpc('follow_counts', { p: profile.id }).then(({ data }) => data && setCounts(data))} />
          )}
          {staff?.role === 'owner' && !isMe && !profile.is_bot && !profile.is_page && <Suspense fallback={null}><OwnerGlance id={profile.id} /></Suspense>}
          {!isMe && <MutualLine profileId={profile.id} />}
          <BadgeList badges={badges} name={profile.display_name} tests={testBadges(aboutOf(about, profile, canSee))} onTest={setResult}>
            {isMe && <BadgeDisplay key={me.id} id={me.id} visible={badges} reload={load} />}
          </BadgeList>
          <p className="small muted joined-line"><Icon name="clock" size={15} /> {t('joined', { date: t.date(profile.created_at) })}</p>

          <div className="row wrap profile-actions">
            {mineOther && (
              <button className="btn primary" onClick={async () => {
                // stay on this page after switching, ready to edit it
                if (!(await callFirst())) return;
                const { error } = await supabase.rpc('set_active_profile', { p: profile.id });
                if (error) return showError(error);
                forgetMe();
                window.location.reload();
              }}>
                {profile.is_page ? t('switchToPage') : t('switchToProfile')}
              </button>
            )}
            {isMe && (
              <button className="btn" onClick={() => { setEditing(true); window.scrollTo(0, 0); }}>
                {editing ? t('closeEditor') : t('editProfile')}
              </button>
            )}
            {isMe && !viewAs && <button className="btn" onClick={() => setStyling(true)} aria-label={t('myStyle')} title={t('myStyle')}><Icon name="palette" size={18} /></button>}
            {styling && <Suspense fallback={null}><MyStyle onClose={() => setStyling(false)} /></Suspense>}
            {isMe && !profile.verified && !profile.is_bot && (
              <a className="btn" href="#/settings/verification"><Icon name="verified" size={18} /> {t('getVerified')}</a>
            )}
            {!isMe && !mineOther && !blocked && (
              <button className={`btn ${following || counts.requested ? '' : 'primary'}`} onClick={toggleFollow}>
                {counts.requested ? t('requestedBtn') : following ? t('followingBtn') : t(followsMe ? 'followBack' : 'follow')}
              </button>
            )}
            {!isMe && !mineOther && !blocked && messageAccess?.key === `${me.id}/${username.toLowerCase()}` && messageAccess.allowed && (
              <button className="btn primary" onClick={startChat}>{t('message')}</button>
            )}
            {!isMe && !mineOther && relation === 'friends' && (
              <span className="btn static"><Icon name="friends" size={18} /> {t('friendsWord')}</span>
            )}
            <ProfileMenu
              profile={profile}
              isMe={isMe}
              onPreview={isMe && !viewAs ? () => { setPreviewing(true); window.scrollTo(0, 0); } : null}
              blocked={blocked}
              friends={relation === 'friends'}
              onUnfriend={async () => (await ask(t('confirmRemoveFriend'))) && act(() => removeFriendship(me.id, profile.id))}
              onBlock={toggleBlock}
            />
          </div>
        </div>
      </div>

      {!blocked && canSee && <HighlightsRow key={profile.id} profile={profile} isMe={isMe} />}
      {hasTeam(profile) && !blocked && !viewAs && (isMe ? <Suspense fallback={null}><PageTeam page={profile} /></Suspense>
        : !me.is_page && !me.is_bot && <Suspense fallback={null}><TeamAsk page={profile} /></Suspense>)}
      {isMe && profile.is_page && <Suspense fallback={null}><PageAdmins page={profile} /></Suspense>}
      {isMe && profile.is_private && counts.requests > 0 && <FollowRequests profileId={profile.id} onChanged={load} />}
      {!canSee && !blocked && (
        <section className="card private-card">
          <span className="private-card-icon"><Icon name="lock" size={26} /></span>
          <h3>{t('privateTitle')}</h3>
          <p className="muted">{t(counts.requested ? 'privateRequested' : 'privateHelp', { name: profile.display_name })}</p>
        </section>
      )}
      {!blocked && canSee && <About profileId={profile.id} onLoaded={setAbout} />}
      {result && aboutOf(about, profile, canSee) && <ResultSheet key={result} test={result} d={about} mine={isMe && !viewAs} name={profile.display_name} onClose={closeResult} />}
      {staffTools && !isMe && <AdminTools profile={profile} badges={badges} onChanged={load} />}

      {isMe && !editing && <Composer />}
      {canSee && !blocked && !profile.is_bot && <PostsOrReposts reposts={repostsOf === profile.id} onPick={(yes) => setRepostsOf(yes ? profile.id : null)} />}
      {blocked ? <p className="muted center">{t('youBlocked')}</p> : canSee && <PostList key={repostsOf === profile.id ? 'reposts' : 'posts'} authorId={profile.id} reposts={repostsOf === profile.id} />}
    </div>
  );
}

// People asking to follow your private profile.
function FollowRequests({ profileId, onChanged }) {
  const t = useT();
  const [rows, setRows] = useState([]);
  const load = useCallback(async () => {
    const { data } = await supabase.rpc('follow_requests', { p_profile: profileId });
    setRows(data || []);
  }, [profileId]);
  useEffect(() => { load(); }, [load]);
  async function answer(r, accept) {
    const { error } = await supabase.rpc('respond_follow_request', { p_profile: profileId, p_follower: r.id, p_accept: accept });
    if (error) return showError(error);
    setRows((list) => list.filter((x) => x.id !== r.id));
    onChanged();
  }
  if (!rows.length) return null;
  return (
    <section className="card">
      <h3>{t('followRequests')} <span className="pill">{rows.length}</span></h3>
      {rows.map((r) => (
        <div key={r.id} className="row request-row">
          <a href={`#/u/${encodeURIComponent(r.username)}`}><Avatar profile={{ ...r, id: null }} size={40} /></a>
          <a className="grow" href={`#/u/${encodeURIComponent(r.username)}`}><strong>{r.display_name}</strong> <span className="muted small">@{r.username}</span></a>
          <button className="btn small primary" onClick={() => answer(r, true)}>{t('accept')}</button>
          <button className="btn small" onClick={() => answer(r, false)}>{t('decline')}</button>
        </div>
      ))}
    </section>
  );
}

function EditProfile({ onSaved, isPage }) {
  const { me, refreshMe } = useApp();
  // City, work, birthday…: saved with everything else by the one Save button (pages have none).
  const about = useAboutForm(me.id, !isPage);
  const t = useT();
  const [form, setForm] = useState({ display_name: me.display_name, username: me.username, bio: me.bio || '' });
  // undefined = unchanged, null = remove, File = new picture
  const [photo, setPhoto] = useState(undefined);
  const [cover, setCover] = useState(undefined);
  // a new picture waits here while you position it in the circle
  const [cropping, setCropping] = useState(null);
  // the same for a cover, in its wide frame; `coverFrom` is the whole photo behind it, to position it again
  const [croppingCover, setCroppingCover] = useState(null);
  const [coverFrom, setCoverFrom] = useState(null);
  const [placing, setPlacing] = useState(null); // a moving cover: { file, fresh }
  const [place, setPlace] = useState(() => coverPlace(me.cover_url));
  const [styling, setStyling] = useState(false);
  const look = useLook(me.id);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const [rules, setRules] = useState({}); // how often names can change (155); the database decides
  useEffect(() => { supabase.rpc('my_name_rules').then(({ data }) => setRules(data || {})); }, [me.id]);
  const day = (at) => new Date(at).toLocaleDateString('en-GB', { day: 'numeric', month: 'long' });
  const nameWait = rules.name_from && t('nr_nameWait', { date: day(rules.name_from) });
  const usernameWait = rules.username_from && t('nr_usernameWait', { date: day(rules.username_from) });
  const photoUrl = useObjectUrl(photo, me.avatar_url);
  const coverUrl = useObjectUrl(cover, me.cover_url);
  const moving = !coverFrom && (cover ? true : cover === undefined && coverMoves(me.cover_url));
  const moved = cover === undefined && moving && placeWords(place) !== placeWords(coverPlace(me.cover_url));
  const profileChanged = moved || photo !== undefined || cover !== undefined || form.display_name !== me.display_name
    || form.username !== me.username || form.bio !== (me.bio || '');
  const aboutChanged = !isPage && about.changed;
  const changed = profileChanged || aboutChanged;
  const completion = isPage ? null : profileCompletion({
    hasPhoto: photo !== undefined ? Boolean(photo) : Boolean(me.avatar_url),
    hasCover: cover !== undefined ? Boolean(cover) : Boolean(me.cover_url),
    bio: form.bio, form: about.form,
  });

  function pick(setter) {
    return (e) => {
      const f = e.target.files?.[0];
      e.target.value = '';
      if (!f) return;
      if (!f.type.startsWith('image/')) return setError(t('err_notImage'));
      setError('');
      setter(f);
    };
  }

  // GIFs stay as they are so they keep moving; other photos are positioned first
  const cropThen = (f) => (f.type === 'image/gif' ? setPhoto(f) : setCropping(f));
  const coverThen = (f) => { if (f.type === 'image/gif') setPlacing({ file: f, fresh: true }); else setCroppingCover(f); };
  async function adjustCover() {
    if (coverFrom) return setCroppingCover(coverFrom);
    if (cover) return setPlacing({ file: cover });
    const address = plainCover(me.cover_url);
    try {
      const got = await fetch(fastPhoto(address)).catch(() => null);
      const res = got?.ok ? got : await fetch(address);
      if (!res.ok) throw new Error('network');
      const file = new File([await res.blob()], 'cover.jpg');
      if (moving) setPlacing({ file }); else setCroppingCover(file);
    } catch (err) { setError(friendlyError(err)); }
  }

  async function save(e) {
    e.preventDefault();
    const problem = aboutChanged ? about.problem() : '';
    if (problem) return setError(t(problem));
    setBusy(true);
    setError('');
    try {
      if (aboutChanged) await about.save();
      if (!profileChanged) { toast(t('profileSaved')); onSaved(); return; }
      const changes = {
        display_name: form.display_name.trim(),
        username: form.username.trim().toLowerCase(),
        bio: form.bio.trim(),
      };
      if (photo !== undefined) changes.avatar_url = photo ? await uploadPhoto(me.id, photo, 512, { square: true }) : null;
      if (cover !== undefined) changes.cover_url = cover ? await uploadPhoto(me.id, cover, 1600) + (moving ? placeWords(place) : '') : null;
      else if (moved) changes.cover_url = plainCover(me.cover_url) + placeWords(place);
      const { error: err } = await supabase.from('profiles').update(changes).eq('id', me.id);
      if (err) throw new Error(err.code === '23505' ? t('err_taken') : friendlyError(err));
      await refreshMe();
      toast(t('profileSaved'));
      // Username may have changed, so move to the new profile address.
      window.location.hash = `#/u/${encodeURIComponent(changes.username)}`;
      onSaved();
    } catch (err) {
      console.error(err); setError(friendlyError(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <form className="card edit-profile" onSubmit={save}>
      {cropping && <PhotoCrop file={cropping} onCancel={() => setCropping(null)} onDone={(f) => { setCropping(null); setPhoto(f); }} />}
      {croppingCover && <PhotoCrop cover file={croppingCover} onCancel={() => setCroppingCover(null)} onDone={(f) => { setCoverFrom(croppingCover); setCroppingCover(null); setCover(f); }} />}
      {placing && <PhotoCrop cover file={placing.file} place={placing.fresh ? undefined : place} onCancel={() => setPlacing(null)}
        onPlace={(p) => { setPlace(p); if (placing.fresh) { setCover(placing.file); setCoverFrom(null); } setPlacing(null); }} />}
      <div className="ep-head">
        <h3>{t('editProfile')}</h3>
        <button type="button" className="icon-btn" onClick={onSaved} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
      </div>

      <div className="ep-cover">
        {coverUrl && <CoverPhoto url={coverUrl} place={place} />}
        <div className="ep-cover-actions">
          <label className="ep-chip">
            <Icon name="camera" size={16} /> {coverUrl ? t('changeCover') : t('addCover')}
            <input type="file" accept="image/*" hidden onChange={pick(coverThen)} />
          </label>
          {coverUrl && <button type="button" className="ep-chip" onClick={adjustCover}><Icon name="crop" size={16} /> {t('adjustCover')}</button>}
          {coverUrl && <button type="button" className="ep-chip" onClick={() => { setCover(null); setCoverFrom(null); }} aria-label={t('removeCover')}><Icon name="trash" size={16} /></button>}
        </div>
      </div>
      <div className="ep-photo-row">
        <label className="ep-photo" title={t('changePhoto')}>
          <Avatar profile={{ display_name: form.display_name || me.display_name, avatar_url: photoUrl }} size={96} frame={look.frame} />
          <span className="ep-photo-cam"><Icon name="camera" size={18} /></span>
          <input type="file" accept="image/*" hidden onChange={pick(cropThen)} />
        </label>
        <div className="ep-photo-text">
          <strong>{t('profilePhoto')}</strong>
          <span className="muted small">{t('photoHelp')}</span>
          <div className="row">
            <label className="btn small">{photoUrl ? t('changePhoto') : t('addPhoto')}<input type="file" accept="image/*" hidden onChange={pick(cropThen)} /></label>
            {photoUrl && <button type="button" className="btn small ghost" onClick={() => setPhoto(null)}>{t('remove')}</button>}
          </div>
        </div>
      </div>

      <div className="ep-fields">
        <label className="ep-field">
          <span className="ep-label">{t('name')} <span className="muted">{form.display_name.length}/40</span></span>
          <input value={form.display_name} onChange={set('display_name')} required maxLength={40} disabled={Boolean(nameWait)} />
          {nameWait ? <span className="muted small">{nameWait}</span>
            : form.display_name !== me.display_name && rules.name_times > 0 && <span className="muted small">{t('nr_nameNote', { times: rules.name_times, n: rules.name_days })}</span>}
        </label>
        <label className="ep-field">
          <span className="ep-label">{t('username')}</span>
          <span className="ep-at">
            <span className="muted">@</span>
            <input
              value={form.username}
              onChange={(e) => setForm({ ...form, username: cleanUsername(e.target.value) })}
              required
              maxLength={20}
              pattern={USERNAME_PATTERN}
              title={t('usernameRule')}
              autoCapitalize="none"
              disabled={Boolean(usernameWait)}
            />
          </span>
          <UsernameHint value={form.username} current={me.username} />
          {usernameWait ? <span className="muted small">{usernameWait}</span>
            : form.username !== me.username && rules.username_days > 0 && <span className="muted small">{t('nr_usernameNote', { n: rules.username_days })}</span>}
        </label>
        <label className="ep-field">
          <span className="ep-label">{t('bio')} <span className={`muted ${form.bio.length > 150 ? 'error' : ''}`}>{form.bio.length}/160</span></span>
          <textarea value={form.bio} onChange={set('bio')} maxLength={160} rows={3} placeholder={t('bioPlaceholder')} />
        </label>
        <p className="small muted">{t('gifHint')}</p>
        {!viewAs && (
          <button type="button" className="ep-style" onClick={() => setStyling(true)}>
            <Icon name="palette" size={20} />
            <span className="grow"><strong className="block">{t('myStyle')}</strong><span className="small muted">{Object.values(look).map((i) => i.name).join(', ') || t('myStyleText')}</span></span>
          </button>
        )}
        {/* not to the shop with unsaved changes: they would be lost */}
        {styling && <Suspense fallback={null}><MyStyle onClose={() => setStyling(false)} shopLink={!changed} /></Suspense>}
      </div>

      {completion?.next && (
        <div className="ab-progress">
          <div className="row between"><strong>{t('ab_complete', { n: completion.percent })}</strong></div>
          <div className="ab-bar" role="progressbar" aria-valuenow={completion.percent} aria-valuemin={0} aria-valuemax={100}><span style={{ width: `${completion.percent}%` }} /></div>
          <span className="small muted">{t('ab_next', { step: t(completion.next) })}</span>
        </div>
      )}
      {!isPage && <AboutFields about={about} />}

      {error && <p className="error">{error}</p>}
      <div className="ep-actions">
        <button type="button" className="btn" onClick={onSaved}>{t('cancel')}</button>
        <button className="btn primary" disabled={busy || !changed}>{busy ? t('saving') : t('save')}</button>
      </div>
    </form>
  );
}

// A preview address for a picked file (or the saved picture, or nothing).
function useObjectUrl(file, saved) {
  const [url, setUrl] = useState(null);
  useEffect(() => {
    if (!(file instanceof File)) return setUrl(null);
    const u = URL.createObjectURL(file);
    setUrl(u);
    return () => URL.revokeObjectURL(u);
  }, [file]);
  if (file === null) return null;
  return file === undefined ? saved || null : url;
}

// Admins only: verify, remove a tick, ban or unban the person behind this profile.
// the About that is here belongs to this profile, and may be seen
const aboutOf = (about, profile, canSee) => (canSee && about?.profile_id === profile.id ? about : null);

function AdminTools({ profile, badges, onChanged }) {
  const t = useT();
  const { can, isAdmin, staff } = useApp();
  const [banned, setBanned] = useState(null);
  const [linked, setLinked] = useState([]);

  const refresh = useCallback(async () => {
    const [{ data: b }, { data: l }] = await Promise.all([
      supabase.rpc('profile_is_banned', { p_profile: profile.id }),
      supabase.rpc('linked_profiles', { p: profile.id }),
    ]);
    setBanned(Boolean(b));
    setLinked((l || []).filter((x) => x.id !== profile.id));
  }, [profile.id]);

  useEffect(() => {
    refresh();
  }, [refresh]);

  async function call(fn, args) {
    const { error } = await supabase.rpc(fn, args);
    if (error) showError(error);
    refresh();
    onChanged();
  }
  // the ID badge without a request: the owner only, for people
  const idByHand = staff?.role === 'owner' && !profile.is_bot && !profile.is_page;
  async function giveTick(kind) {
    if (kind === 'identity' && !(await ask(t('adm_idByHand', { name: profile.display_name }), { danger: false, confirm: t('adm_idGive') }))) return;
    call('set_verified', { p_profile: profile.id, p_kind: kind });
  }

  return (
    <section className="card admin-tools">
      <h3>{t('adminTools')}</h3>
      {isAdmin && linked.length > 0 && (
        <p className="linked">{t('samePerson', { list: linked.map((p) => `@${p.username}${p.is_main ? ' (main)' : ''}`).join(', ') })}</p>
      )}
      {isAdmin && <div className="row wrap">
        <select value={profile.verified || ''} onChange={(e) => giveTick(e.target.value || null)}>
          <option value="">{t('noTick')}</option>
          <option value="identity" disabled={!idByHand && profile.verified !== 'identity'}>{t(idByHand || profile.verified === 'identity' ? 'verified_identity' : 'adm_idAskThem')}</option>
          {LINK_KINDS.filter((k) => k !== 'person' || !(profile.is_page || profile.is_bot)).map((k) => <option key={k} value={k}>{t(`verified_${k}`)}</option>)}
          <option value="official">{t('verified_official')}</option>
        </select>
        {banned === false && (
          <button
            className="btn small danger"
            onClick={() => {
              const reason = window.prompt(t('banPrompt'));
              if (reason !== null) call('ban_profile_owner', { p_profile: profile.id, p_reason: reason });
            }}
          >
            {t('ban')}
          </button>
        )}
        {banned && (
          <button className="btn small" onClick={() => call('unban_profile_owner', { p_profile: profile.id })}>{t('unban')}</button>
        )}
      </div>}
      {isAdmin && banned && <p className="error small">{t('isBanned')}</p>}
      <Suspense fallback={null}>
        {staff.role === 'owner' && <OwnerEditTool profile={profile} onChanged={onChanged} />}
        {can('content.boost') && <ReachTool profile={profile} onChanged={onChanged} />}
        {can('users.restrict') && <RestrictTools profile={profile} />}
        {can('notice.send') && <NoticeTool profile={profile} />}
        {can('badges.manage') && <BadgeTools profile={profile} badges={badges} onChanged={onChanged} />}
      </Suspense>
    </section>
  );
}

// (before database update 173 there are no public pages)
const pageOpen = (p) => p.web_page === true && !p.is_private;

// The "⋯" next to the profile buttons: share link, report, unfriend, block.
function ProfileMenu({ profile, isMe, onPreview, blocked, friends, onUnfriend, onBlock }) {
  const t = useT();
  const { me, accountId } = useApp();
  const [open, setOpen] = useState(false);
  const [card, setCard] = useState(false);
  const link = `${window.location.origin}/@${encodeURIComponent(profile.username)}`;
  async function share() {
    setOpen(false);
    try {
      if (navigator.share) await navigator.share({ title: profile.display_name, url: link });
      else { await navigator.clipboard.writeText(link); toast(t('linkCopied')); }
    } catch { /* closed the share sheet */ }
  }
  async function report() {
    setOpen(false);
    const reason = window.prompt(t('reportPrompt'));
    if (reason === null) return;
    const { error } = await supabase.from('reports').insert({ reporter: me.id, profile_id: profile.id, reason: reason.slice(0, 300) });
    (error ? showError(error) : toast(t('reportThanks')));
  }
  const ref = useDismiss(open, useCallback(() => setOpen(false), []));
  return (
    <div className="menu-wrap profile-more" ref={ref}>
      {card && <QrSheet profile={profile} onClose={() => setCard(false)} />}
      <button className="btn icon-only" aria-label={t('moreOptions')} onClick={() => setOpen(!open)}><Icon name="more" size={20} /></button>
      {open && (
        <div className="menu">
          {onPreview && <button onClick={() => { setOpen(false); onPreview(); }}><Icon name="eye" size={18} /> {t('viewAsMine')}</button>}
          {isMe && pageOpen(profile) && <a href={`/@${encodeURIComponent(profile.username)}?look`} target="_blank" rel="noreferrer" onClick={() => setOpen(false)}><Icon name="globe" size={18} /> {t('pub_mine')}</a>}
          {isMe && <SwitchTo onDone={() => setOpen(false)} />}
          {isMe && [['saved', 'bookmark', 'savedPosts'], ['coins', 'coins', 'coinsWord'], ['shop', 'shop', 'shop']].map(([to, icon, label]) => (
            <a key={to} href={`#/${to}`} onClick={() => setOpen(false)}><Icon name={icon} size={18} /> {t(label)}</a>
          ))}
          <button onClick={async () => {
            setOpen(false);
            try { await navigator.clipboard.writeText(link); toast(t('linkCopied')); }
            catch { window.prompt(t('dl_copyLink'), link); }
          }}><Icon name="copy" size={18} /> {t('dl_copyLink')}</button>
          <button onClick={share}><Icon name="link" size={18} /> {t('shareProfile')}</button>
          <button onClick={() => { setOpen(false); setCard(true); }}><Icon name="qr" size={18} /> {t('qr_title')}</button>
          {!isMe && friends && <button onClick={() => { setOpen(false); onUnfriend(); }}><Icon name="friends" size={18} /> {t('unfriend')}</button>}
          {!isMe && <button onClick={report}><Icon name="flag" size={18} /> {t('reportProfile')}</button>}
          {!isMe && <button className="danger-text" onClick={() => { setOpen(false); onBlock(); }}><Icon name="close" size={18} /> {blocked ? t('unblock') : t('block')}</button>}
          {isMe && <a href="#/download" onClick={() => setOpen(false)}><Icon name="download" size={18} /> {t('getAndroidApp')}</a>}
          {isMe && (
            <button onClick={async () => {
              setOpen(false);
              if (await ask(t(signOutText(accountId)), { danger: false, confirm: t('signOut') }) && await callFirst()) supabase.auth.signOut({ scope: 'local' });
            }}><Icon name="logout" size={18} /> {t('signOut')}</button>
          )}
        </div>
      )}
    </div>
  );
}

// "Friends with Rina, Sami and 12 others": people you know who are connected
// to this profile. Tap it to see the whole list (no limit).
function MutualLine({ profileId }) {
  const t = useT();
  const [rows, setRows] = useState([]);
  const [open, setOpen] = useState(false);
  useEffect(() => {
    let alive = true;
    supabase.rpc('mutual_connections', { p_profile: profileId }).then(({ data }) => alive && setRows(data || []));
    return () => { alive = false; };
  }, [profileId]);
  if (rows.length === 0) return null;
  const friends = rows.filter((r) => r.relation === 'friends');
  const lead = friends.length ? friends : rows;
  const names = lead.slice(0, 2).map((r) => r.display_name);
  const rest = rows.length - names.length;
  const list = rest > 0 ? t(rest === 1 ? 'andOneOther' : 'andOthers', { list: names.join(', '), n: t.num(rest) }) : names.join(` ${t('andWord')} `);
  return (
    <>
      <button className="mutual-line" onClick={() => setOpen(true)}>
        <span className="mutual-faces">
          {rows.slice(0, 3).map((r) => <Avatar key={r.id} profile={r} size={22} />)}
        </span>
        <span className="small">{t(friends.length ? 'mutualFriends' : 'mutualFollows', { names: list })}</span>
      </button>
      {open && (
        <div className="modal-back" onClick={() => setOpen(false)}>
          <div className="modal card" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={t('mutualTitle')}>
            <div className="row between">
              <h3>{t('mutualTitle')} · {t.num(rows.length)}</h3>
              <button className="icon-btn" onClick={() => setOpen(false)} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
            </div>
            {rows.map((r) => (
              <a key={r.id} className="person" href={`#/u/${encodeURIComponent(r.username)}`} onClick={() => setOpen(false)}>
                <Avatar profile={r} size={36} />
                <span className="grow">
                  <strong>{r.display_name}</strong> <NameBadges profile={r} />
                  <span className="muted small"> @{r.username}</span>
                </span>
                {r.relation === 'friends' && <span className="muted small">{t('friendsWord')}</span>}
              </a>
            ))}
          </div>
        </div>
      )}
    </>
  );
}
