import { SongCard, SongPicker } from './Song.jsx';
import { takeShared } from '../lib/shared.js';
import { GenderQuestion } from './ReportProblem.jsx';
import { newOnFirstPage } from '../lib/newPosts.js';
import { usePin } from '../lib/pins.js';
import { PhotoCrop } from './PhotoCrop.jsx';
import { EditPhotoButton } from './PhotoEdit.jsx';
import { Fragment, useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { MentionInput } from './Mentions.jsx';
import { Icon } from './Icons.jsx';
import { POST_MAX } from '../config.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast, toastAction } from '../lib/feedback.jsx';
import { pastedPictures } from '../lib/pasted.js';
import { friendlyError, uploadPhoto } from '../lib/util.js';
import { Avatar, FeedPresenceContext } from './Bits.jsx';
import PostCard, { QuotedPost } from './PostCard.jsx';
import { AUDIENCES, loadPost, loadPosts, loadReposts, loadSavedPosts, loadTagPosts } from '../lib/posts.js';
import StoriesRow from './Stories.jsx';
import Birthdays from './Birthdays.jsx';
import { SayHello } from './Welcome.jsx';
import { isNewPerson } from '../lib/welcome.js';
import { AskInterest, CaughtUp, SomePeople, peopleAbove } from './FeedCards.jsx';
import { PlacePicker } from './PlacePicker.jsx';
import { didAsk, mayAsk, pickAsk } from '../lib/feedAsk.js';
import { viewAs } from '../lib/viewAs.js';
import { mutedMatch, useMutedWords } from '../lib/mutedWords.js';
import { followOffers, groupNames } from '../lib/feedExtras.js';

export default function Feed() {
  const t = useT();
  const [filter, setFilter] = useState('everyone'); // everyone (shown as "For You") | following | friends
  const [round, setRound] = useState(0);
  // The open tab tapped again: look for new posts, and what you saw so far counts as seen.
  function again(key) {
    if (key === 'everyone') endVisit();
    setRound((n) => n + 1);
  }
  const tabsId = useId();
  const strip = useRef(null);
  useLayoutEffect(() => {
    const el = strip.current;
    if (!el) return;
    const measure = () => {
      const active = el.querySelector('[aria-selected=true]');
      if (!active) return;
      el.classList.add('gliding');
      el.style.setProperty('--pill-x', active.offsetLeft + 'px');
      el.style.setProperty('--pill-w', active.offsetWidth + 'px');
    };
    measure();
    const observer = new ResizeObserver(measure);
    for (const tab of el.children) observer.observe(tab);
    return () => observer.disconnect();
  }, [filter]);
  const tabs = [['everyone', t('everyone')], ['following', t('followingTab')], ['friends', t('friends')]];
  function navigateTabs(event, index) {
    const next = event.key === 'ArrowRight' ? (index + 1) % tabs.length : event.key === 'ArrowLeft' ? (index + tabs.length - 1) % tabs.length : event.key === 'Home' ? 0 : event.key === 'End' ? tabs.length - 1 : null;
    if (next === null) return;
    event.preventDefault();
    setFilter(tabs[next][0]);
    event.currentTarget.parentElement?.querySelectorAll('[role="tab"]')[next]?.focus();
  }
  return (
    <FeedPresenceContext.Provider value={true}>
      <div ref={strip} className="pill-tabs" role="tablist">
        {tabs.map(([key, label], index) => (
          <button key={key} id={`${tabsId}-${key}`} role="tab" type="button" tabIndex={filter === key ? 0 : -1} aria-controls={`${tabsId}-panel`} aria-selected={filter === key} className={filter === key ? 'on' : ''} onKeyDown={event => navigateTabs(event, index)} onClick={() => (filter === key ? again(key) : setFilter(key))}>{label}</button>
        ))}
      </div>
      <AddPhotoCard />
      <SayHello />
      <GenderQuestion />
      <StoriesRow />
      <Birthdays />
      <Composer />
      <div role="tabpanel" id={`${tabsId}-panel`} aria-labelledby={`${tabsId}-${filter}`} style={{ marginBlockStart: 12 }}>
        <PostList key={`${filter}-${round}`} homeFeed friendsOnly={filter === 'friends'} followingOnly={filter === 'following'} />
      </div>
    </FeedPresenceContext.Provider>
  );
}

// New here without a picture: a friendly nudge to add one (friends find you faster).
function AddPhotoCard() {
  const { me, profiles, refreshMe } = useApp();
  const t = useT();
  const key = `porch.addphoto.later.${me?.id}`;
  const [hidden, setHidden] = useState(() => localStorage.getItem(key) === '1');
  const [busy, setBusy] = useState(false);
  const [cropping, setCropping] = useState(null);
  const input = useRef(null);
  if (!me || me.avatar_url || me.is_page || me.is_bot || hidden || isNewPerson(me, profiles)) return null;
  const pick = async (file) => {
    if (!file) return;
    setBusy(true);
    try {
      const url = await uploadPhoto(me.id, file, 512, { square: true });
      const { error } = await supabase.from('profiles').update({ avatar_url: url }).eq('id', me.id);
      if (error) throw error;
      await refreshMe();
      toast(t('photoAdded'));
    } catch (err) {
      showError(err);
    } finally {
      setBusy(false);
    }
  };
  return (
    <section className="card add-photo">
      {cropping && <PhotoCrop file={cropping} onCancel={() => setCropping(null)} onDone={(f) => { setCropping(null); pick(f); }} />}
      <button className="add-photo-avatar" onClick={() => input.current?.click()} disabled={busy} aria-label={t('addPhotoBtn')}>
        <Avatar profile={{ ...me, id: null }} size={56} />
        <span className="add-photo-plus"><Icon name="camera" size={14} /></span>
      </button>
      <div className="grow">
        <strong>{t('addPhotoTitle')}</strong>
        <p className="small muted">{t('addPhotoText')}</p>
        <div className="row">
          <button className="btn primary small" disabled={busy} onClick={() => input.current?.click()}>{busy ? t('saving') : t('addPhotoBtn')}</button>
          <button className="btn small" onClick={() => { localStorage.setItem(key, '1'); setHidden(true); }}>{t('notNow')}</button>
        </div>
      </div>
      <input ref={input} type="file" accept="image/*" hidden onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ''; if (f) (f.type === 'image/gif' ? pick(f) : setCropping(f)); }} />
    </section>
  );
}

export function Composer({ communityId = null }) {
  const { me, rel } = useApp();
  const t = useT();
  const [text, setText] = useState(() => (communityId ? '' : takeShared()));   // shared from another app
  // your default audience (Settings > Privacy), or Public
  const preferred = me.default_audience || 'public';
  const startAudience = me.is_page ? 'public' : me.is_private && preferred === 'public' ? 'friends' : preferred;
  const [audience, setAudience] = useState(startAudience);
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [extra, setExtra] = useState(null); // null | 'feeling' | 'location' | 'tag' | 'custom'
  const [feeling, setFeeling] = useState('');
  const [location, setLocation] = useState('');
  const [song, setSong] = useState(null);
  const [tagged, setTagged] = useState([]);
  const [custom, setCustom] = useState([]);
  const [pollOn, setPollOn] = useState(false); // the post is a poll
  const [pollOpts, setPollOpts] = useState(['', '']);
  const [pollDays, setPollDays] = useState(1);
  const [pollMulti, setPollMulti] = useState(false); // people may pick several (089)
  const [quote, setQuote] = useState(() => Number(sessionStorage.getItem('porch-quote')) || null);
  const fileInput = useRef(null);
  const posting = useRef(false);
  const plain = !communityId && !me.is_page;
  // Closed, the composer is one quiet line ("What's new?"); it opens when you start.
  const [focused, setFocused] = useState(false);
  const open = Boolean(focused || text || file || extra || quote || feeling || location || song || tagged.length || pollOn);

  // It closes when you press or move somewhere else, not because the cursor left the words: pressing the photo button,
  // an empty spot in the box or opening the file window takes the cursor away too.
  const box = useRef(null);
  useEffect(() => {
    if (!focused) return undefined;
    const outside = (e) => { if (!box.current?.contains(e.target)) setFocused(false); };
    document.addEventListener('pointerdown', outside);
    document.addEventListener('focusin', outside);
    return () => { document.removeEventListener('pointerdown', outside); document.removeEventListener('focusin', outside); };
  }, [focused]);

  useEffect(() => {
    const onQuote = () => setQuote(Number(sessionStorage.getItem('porch-quote')) || null);
    window.addEventListener('porch-quote', onQuote);
    return () => window.removeEventListener('porch-quote', onQuote);
  }, []);

  useEffect(() => {
    if (!file) return setPreview(null);
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  const left = POST_MAX - text.length;
  const pollChoices = pollOpts.map((o) => o.trim()).filter(Boolean);
  const canPost = !busy && left >= 0 && (text.trim().length > 0 || file || song || quote) && !(audience === 'custom' && custom.length === 0)
    && (!pollOn || (text.trim().length > 0 && pollChoices.length >= 2));

  function clearQuote() {
    sessionStorage.removeItem('porch-quote');
    setQuote(null);
  }

  async function post() {
    if (!canPost || posting.current) return;
    posting.current = true;
    setBusy(true);
    setError('');
    try {
      const image_url = file ? await uploadPhoto(me.id, file) : null;
      const row = {
        author_id: me.id, body: text.trim(), image_url, community_id: communityId,
        audience: plain ? (quote && audience !== 'public' ? audience : audience) : 'public',
      };
      if (feeling.trim()) row.feeling = feeling.trim().slice(0, 60);
      if (location.trim()) row.location = location.trim().slice(0, 80);
      if (song) row.song = song;
      if (quote) row.quote_of = quote;
      const { data, error: err } = await supabase.from('posts').insert(row).select('id').single();
      if (err) throw err;
      if (audience === 'custom' && plain) {
        const { error: e2 } = await supabase.rpc('set_post_options', { p_post: data.id, p_people: custom.map((p) => p.id) });
        if (e2) throw e2;
      }
      if (tagged.length) {
        const { error: e3 } = await supabase.rpc('tag_people', { p_post: data.id, p_people: tagged.map((p) => p.id) });
        if (e3) throw e3;
      }
      if (pollOn) {
        const { error: e4 } = await supabase.rpc('add_poll', { p_post: data.id, p_options: pollChoices, p_days: pollDays, ...(pollMulti ? { p_multi: true } : {}) });
        if (e4) {
          // a question without its choices makes no sense: take the post back, keep what was typed
          await supabase.from('posts').delete().eq('id', data.id);
          if (e4.code === 'PGRST202') throw new Error(t('needUpdate056'));
          throw e4;
        }
      }
      window.dispatchEvent(new CustomEvent('porch-posted', { detail: { id: data.id, group: communityId } }));   // the list below shows it at once
      setText(''); setFile(null); setFeeling(''); setLocation(''); setSong(null); setTagged([]); setCustom([]); setExtra(null);
      setPollOn(false); setPollOpts(['', '']); setPollDays(1); setPollMulti(false);
      clearQuote();
      if (fileInput.current) fileInput.current.value = '';
    } catch (err) {
      console.error(err); setError(err?.message === t('needUpdate056') ? err.message : /column|function|does not exist/i.test(err?.message || '') ? t('needUpdate006') : friendlyError(err));
    } finally {
      posting.current = false;
      setBusy(false);
    }
  }

  const toggleIn = (list, set) => (p) => set(list.some((x) => x.id === p.id) ? list.filter((x) => x.id !== p.id) : [...list, p]);

  return (
    <div
      className={`card composer ${open ? 'open' : 'closed'}`}
      ref={box}
      // (not for the photo button of the closed box: it would be gone before the click is finished)
      onFocus={(e) => { if (!e.target.closest?.('.quick-photo')) setFocused(true); }}
    >
      <div className="row top">
        <a href={`#/u/${encodeURIComponent(me.username)}`} aria-label={me.display_name}><Avatar profile={me} /></a>
        <div className="grow">
          <a className="composer-name" href={`#/u/${encodeURIComponent(me.username)}`}>{me.display_name}</a>
          <MentionInput
            placeholder={quote ? t('sayAboutIt') : t('whatsHappening', { name: me.display_name.split(' ')[0] })}
            value={text}
            onChange={(e) => setText(e.target.value)}
            onPaste={(e) => { const got = pastedPictures(e); if (got) { e.preventDefault(); got.then(([f]) => setFile(f)); } }}
            rows={open ? 3 : 1}
          />
          {(feeling || location || tagged.length > 0) && (
            <p className="post-extras muted small">
              {feeling && <span><Icon name="star" size={13} /> {t('feelingWord', { what: feeling })}</span>}
              {location && <span><Icon name="pin" size={13} /> {location}</span>}
              {tagged.length > 0 && <span><Icon name="tag" size={13} /> {t('withWord')} {tagged.map((p) => p.display_name).join(', ')}</span>}
            </p>
          )}
        </div>
        {!open && (
          <button type="button" className="icon-btn quick-photo" aria-label={t('photo')} onClick={() => fileInput.current?.click()}>
            <Icon name="image" size={22} />
          </button>
        )}
      </div>
      {quote && (
        <div className="quote-box">
          <QuotedPost id={quote} />
          <button className="icon-btn small" onClick={clearQuote} aria-label={t('cancel')}><Icon name="close" size={18} /></button>
        </div>
      )}
      {preview && (
        <div className="preview">
          <img src={preview} alt="" />
          <button className="btn small" onClick={() => setFile(null)}>{t('removePhoto')}</button>
          {file && <EditPhotoButton file={file} className="btn small preview-edit" onEdited={setFile}> {t('editPhotoShort')}</EditPhotoButton>}
        </div>
      )}
      {extra === 'feeling' && (
        <input className="extra-input" autoFocus maxLength={60} placeholder={t('feelingPlaceholder')} value={feeling} onChange={(e) => setFeeling(e.target.value)} />
      )}
      {extra === 'location' && (
        <PlacePicker profile={me.id} value={location} onPick={(name) => { setLocation(name); setExtra(null); }} />
      )}
      {extra === 'song' && <SongPicker onPick={(s) => { setSong(s); setExtra(null); }} />}
      {song && extra !== 'song' && <SongCard song={song} id="compose" onRemove={() => setSong(null)} />}
      {pollOn && (
        <div className="poll-edit">
          {pollOpts.map((o, i) => (
            <div className="row tight" key={i}>
              <input className="extra-input grow" maxLength={80} placeholder={t('pollChoice', { n: i + 1 })} value={o} autoFocus={i === 0 && !o}
                onChange={(e) => setPollOpts(pollOpts.map((x, j) => (j === i ? e.target.value : x)))} />
              {pollOpts.length > 2 && (
                <button type="button" className="icon-btn small" aria-label={t('remove')} onClick={() => setPollOpts(pollOpts.filter((_, j) => j !== i))}>
                  <Icon name="close" size={16} />
                </button>
              )}
            </div>
          ))}
          <div className="row between">
            {pollOpts.length < 6
              ? <button type="button" className="link-btn" onClick={() => setPollOpts([...pollOpts, ''])}>+ {t('pollAddChoice')}</button>
              : <span />}
            <select value={pollDays} onChange={(e) => setPollDays(Number(e.target.value))} aria-label={t('pollLength')}>
              {[1, 3, 7].map((d) => <option key={d} value={d}>{t('pollDays', { n: d })}</option>)}
            </select>
          </div>
          <label className="row tight small"><input type="checkbox" checked={pollMulti} onChange={(e) => setPollMulti(e.target.checked)} /> {t('pollMulti')}</label>
          {!text.trim() && <p className="muted small">{t('pollNeedsQuestion')}</p>}
        </div>
      )}
      {(extra === 'tag' || extra === 'custom') && (
        <FriendPicker
          ids={[...rel.friends]}
          picked={extra === 'tag' ? tagged : custom}
          onToggle={extra === 'tag' ? toggleIn(tagged, setTagged) : toggleIn(custom, setCustom)}
          title={extra === 'tag' ? t('tagFriends') : t('chooseWhoSees')}
        />
      )}
      {error && <p className="error">{error}</p>}
      <div className="row between composer-tools">
        <div className="row tight">
          <label className="icon-btn photo-btn tool-green" title={t('photo')} aria-label={t('photo')}>
            <Icon name="image" size={22} />
            <input ref={fileInput} type="file" accept="image/*" hidden onChange={(e) => setFile(e.target.files?.[0] || null)} />
          </label>
          {plain && (
            <button type="button" className={`icon-btn tool-blue ${extra === 'tag' || tagged.length ? 'on' : ''}`} title={t('tagFriends')} aria-label={t('tagFriends')} onClick={() => setExtra(extra === 'tag' ? null : 'tag')}>
              <Icon name="addPerson" size={22} />
            </button>
          )}
          <button type="button" className={`icon-btn tool-yellow ${extra === 'feeling' || feeling ? 'on' : ''}`} title={t('feelingActivity')} aria-label={t('feelingActivity')} onClick={() => setExtra(extra === 'feeling' ? null : 'feeling')}>
            <Icon name="star" size={22} />
          </button>
          {!quote && (
            <button type="button" className={`icon-btn tool-blue ${pollOn ? 'on' : ''}`} title={t('pollAdd')} aria-label={t('pollAdd')} onClick={() => setPollOn(!pollOn)}>
              <Icon name="poll" size={22} />
            </button>
          )}
          <button type="button" className={`icon-btn tool-red ${extra === 'location' || location ? 'on' : ''}`} title={t('addLocation')} aria-label={t('addLocation')} onClick={() => setExtra(extra === 'location' ? null : 'location')}>
            <Icon name="pin" size={22} />
          </button>
          <button type="button" className={`icon-btn tool-pink ${extra === 'song' || song ? 'on' : ''}`} title={t('songAdd')} aria-label={t('songAdd')} onClick={() => setExtra(extra === 'song' ? null : 'song')}>
            <Icon name="music" size={22} />
          </button>
        </div>
        <div className="row tight">
          {plain && (
            <select
              className="audience"
              value={audience}
              onChange={(e) => { setAudience(e.target.value); setExtra(e.target.value === 'custom' ? 'custom' : extra === 'custom' ? null : extra); }}
              aria-label={t('whoCanSee')}
            >
              {AUDIENCES.filter(a => !me.is_private || a !== 'public').map((a) => <option key={a} value={a}>{t(`aud_${a}`)}</option>)}
            </select>
          )}
          {left < 500 && <span className={`counter ${left < 0 ? 'over' : left < 100 ? 'near' : ''}`}>{t.num(left)}</span>}
          <button className="btn primary" disabled={!canPost} onClick={post}>
            {busy ? t('posting') : t('post')}
          </button>
        </div>
      </div>
    </div>
  );
}

// Tick friends (for tagging or a custom audience).
function FriendPicker({ ids, picked, onToggle, title }) {
  const t = useT();
  const [people, setPeople] = useState(null);
  const [q, setQ] = useState('');
  const key = ids.sort().join(',');
  useEffect(() => {
    if (!key) return setPeople([]);
    supabase.from('profiles').select('id, username, display_name, avatar_url, verified').in('id', key.split(',')).order('display_name')
      .then(({ data }) => setPeople(data || []));
  }, [key]);
  const shown = (people || []).filter((p) => !q || p.display_name.toLowerCase().includes(q.toLowerCase()) || p.username.includes(q.toLowerCase()));
  return (
    <div className="friend-picker">
      <div className="row between"><strong className="small">{title}</strong><span className="muted small">{picked.length || ''}</span></div>
      <input placeholder={t('searchFriends')} value={q} onChange={(e) => setQ(e.target.value)} />
      {people?.length === 0 && <p className="muted small">{t('noFriendsYet')}</p>}
      <div className="friend-list">
        {shown.map((p) => {
          const on = picked.some((x) => x.id === p.id);
          return (
            <button type="button" key={p.id} className={`friend-pick ${on ? 'on' : ''}`} onClick={() => onToggle(p)}>
              <Avatar profile={p} size={28} /> <span className="grow ellipsis">{p.display_name}</span>
              <Icon name={on ? 'checkCircle' : 'plus'} size={18} />
            </button>
          );
        })}
      </div>
    </div>
  );
}

// Shared by the feed, profile, group and single-post pages.
// On a profile, the person's reposts are mixed in, newest first.
// One visit to For You (update 110). Posts seen before the visit go under "You're all caught up"; the ones you
// scroll past now stay where they are, also when you open a post and come back. A new visit starts after 15
// minutes, when the page is opened again, or when For You is tapped again.
let visit = { me: null, at: null, used: 0, asks: null };
const VISIT = 15 * 60000;
const visitStart = (me) => (visit.me === me && visit.at && Date.now() - visit.used < VISIT ? visit.at : 'infinity');
const endVisit = () => { visit = { me: null, at: null, used: 0, asks: null }; };

// Which posts to ask about in this visit. Decided once and kept, so a question doesn't jump around or come back.
function asksFor(me, posts) {
  if (visit.me !== me) return new Set();
  if (!visit.asks) visit.asks = { ids: new Set(), closed: !mayAsk(me) };
  if (!visit.asks.closed) {
    const ids = pickAsk(posts, visit.asks.ids);
    if (ids.size > visit.asks.ids.size) didAsk(me);
    visit.asks.ids = ids;
  }
  return visit.asks.ids;
}

export function PostList({ authorId = null, friendsOnly = false, followingOnly = false, postId = null, communityId = null, canModerate = false, homeFeed = false, tag = null, saved = false, collection = null, onSavedChange = null, reposts = false }) {
  const { version, feedVersion, me } = useApp();
  const refreshVersion = homeFeed ? feedVersion : version;
  const t = useT();
  const [items, setItems] = useState(null);
  const [groups, setGroups] = useState({});
  const [canFollow, setCanFollow] = useState(() => new Set());
  const [followers, setFollowers] = useState(() => new Set()); // offered as "Follow back"
  const [answers, setAnswers] = useState({}); // For You: post or author id -> what you said (112)
  const [error, setError] = useState('');
  const [more, setMore] = useState(false);
  const [busy, setBusy] = useState(false);
  const paging = useRef(false);
  const generation = useRef(0);
  const refreshing = useRef(false);
  const offsetRef = useRef(0);
  const moreButton = useRef(null);
  const tab = friendsOnly ? 'friends' : followingOnly ? 'following' : 'for_you';
  const ranked = tab === 'for_you' && !authorId && !postId && !communityId && !tag && !saved;
  const pin = usePin('post', reposts ? null : authorId, me.id);

  // Hide post / Snooze (087): leave your feeds at once; Undo puts them back.
  async function hidePost(post) {
    const before = items;
    setItems((old) => old && old.filter((i) => i.post.id !== post.id));
    const { error } = await supabase.from('feed_hides').upsert({ viewer: me.id, post_id: post.id }, { ignoreDuplicates: true });
    if (error) { setItems(before); return showError(error); }
    toastAction(t('postHidden'), t('undo'), async () => {
      const { error: e } = await supabase.from('feed_hides').delete().match({ viewer: me.id, post_id: post.id });
      if (e) return showError(e);
      setItems(before);
    });
  }
  // Interested / Not interested (112). From the menu, a no takes the post away at once.
  async function interest(post, value) {
    const before = items;
    const name = post.author.display_name;
    const say = (v) => supabase.rpc('set_feed_interest', { p_post: post.id, p_value: v });
    setAnswers((old) => ({ ...old, [post.author_id]: value })); // no need to ask about them any more
    if (value < 0) setItems((old) => old && old.filter((i) => i.post.id !== post.id));
    const { error } = await say(value);
    if (error) { setItems(before); return showError(error); }
    toastAction(t(value > 0 ? 'interestMore' : 'interestLess', { name }), t('undo'), async () => {
      const { error: e } = await say(null);
      if (e) return showError(e);
      if (value < 0) setItems(before);
    });
  }
  // The answer to "Interested in posts from ...?" under a post: the post stays where it is.
  async function answer(post, value) {
    const was = answers[post.id];
    setAnswers((old) => ({ ...old, [post.id]: value ?? undefined }));
    const { error } = await supabase.rpc('set_feed_interest', { p_post: post.id, p_value: value });
    if (error) { setAnswers((old) => ({ ...old, [post.id]: was })); showError(error); }
  }
  async function snoozeAuthor(post) {
    const before = items;
    setItems((old) => old && old.filter((i) => i.post.author_id !== post.author_id));
    const until = new Date(Date.now() + 30 * 86400000).toISOString();
    const { error } = await supabase.from('feed_snoozes').upsert({ viewer: me.id, author: post.author_id, until });
    if (error) { setItems(before); return showError(error); }
    toastAction(t('snoozed', { name: post.author.display_name }), t('undo'), async () => {
      const { error: e } = await supabase.from('feed_snoozes').delete().match({ viewer: me.id, author: post.author_id });
      if (e) return showError(e);
      setItems(before);
    });
  }
  const [olderPin, setOlderPin] = useState(null);
  const missingPin = pin.id && items && !items.some(i => !i.repostedBy && i.post.id === pin.id) ? pin.id : null;
  useEffect(() => {
    let active = true;
    setOlderPin(null);
    if (missingPin) loadPost(missingPin).then(post => {
      if (active && post && !post.hidden) setOlderPin({ key: 'p' + post.id, post, at: post.created_at });
    }).catch(() => {});
    return () => { active = false; };
  }, [missingPin, authorId]);
  const PAGE = 20;

  const fetchPage = useCallback(async (offset, last = null) => {
    if (reposts) return last ? [] : (await loadReposts(authorId)).map((r) => ({ key: `r${r.post.id}`, ...r }));
    const posts = saved ? await loadSavedPosts(collection, last?.bookmarkId || null, PAGE)
      : tag ? await loadTagPosts(tag, last?.id || null, PAGE)
      : await loadPosts({ tab, authorId, communityId, postId, offset: ranked ? offset : 0, before: ranked ? visitStart(me.id) : last?.created_at || null, limit: PAGE });
    if (ranked && posts[0]?.rankedAt) {
      const same = visit.me === me.id && visit.at === posts[0].rankedAt;
      visit = { me: me.id, at: posts[0].rankedAt, used: Date.now(), asks: same ? visit.asks : null };
    }
    return posts.map((p) => ({ key: `p${p.id}`, post: p, at: p.created_at, repostedBy: null }));
  }, [tab, authorId, communityId, postId, ranked, tag, saved, collection, reposts, me.id]);

  // Group names for posts made in groups (not needed inside a group), and
  // "Follow" offers on the For you feed. Failures just leave them out.
  const loadExtras = useCallback(async (list, add) => {
    const posts = list.map((i) => i.post);
    if (!communityId) {
      groupNames(posts.map((p) => p.community_id)).then((g) => setGroups((old) => ({ ...old, ...g }))).catch(() => {});
    }
    if (ranked) {
      followOffers(me.id, posts.map((p) => p.author))
        .then(({ can, back }) => {
          setFollowers((old) => new Set([...old, ...back]));
          setCanFollow((old) => (add ? new Set([...old, ...can]) : can));
        }).catch(() => {});
    }
  }, [communityId, ranked, me.id]);

  // What you just posted stands first at once, and stays there while this list is open, whatever For You would say.
  const mine = useRef(null);
  useEffect(() => {
    if (!(homeFeed || authorId === me.id || communityId) || saved || tag || reposts || postId) return undefined;
    const posted = async (e) => {
      if ((e.detail.group || null) !== (communityId || null)) return;
      const post = await loadPost(e.detail.id).catch(() => null);
      if (!post) return;
      const item = { key: 'p' + post.id, post, at: post.created_at, repostedBy: null };
      mine.current = item;
      setItems((old) => [item, ...(old || []).filter((i) => i.key !== item.key)]);
    };
    window.addEventListener('porch-posted', posted);
    return () => window.removeEventListener('porch-posted', posted);
  }, [homeFeed, authorId, communityId, saved, tag, reposts, postId, me.id]);

  const load = useCallback(async () => {
    const request = ++generation.current;
    setNewPosts(false);
    refreshing.current = true;
    paging.current = false;
    setBusy(false);
    try {
      let list = await fetchPage(0);
      if (request !== generation.current) return;
      const count = list.length;
      if (mine.current) list = [mine.current, ...list.filter((i) => i.key !== mine.current.key)];
      offsetRef.current = count;
      setMore(count === PAGE && !reposts);
      setItems(list);
      setError('');
      loadExtras(list, false);
    } catch (err) {
      if (request === generation.current) { console.error(err); setError(friendlyError(err)); }
    } finally {
      if (request === generation.current) refreshing.current = false;
    }
  }, [fetchPage, reposts, loadExtras]);

  useEffect(() => {
    setItems(null);
    setError('');
    setMore(false);
    setNewPosts(false);
    load();
    return () => { generation.current++; };
  }, [load]);

  // Something changed (a reaction, comment, new post…): update the posts on
  // screen in place, without reordering them under the reader's eyes. New
  // posts wait behind a "New posts" button unless the reader is at the top.
  const itemsRef = useRef(items);
  itemsRef.current = items;
  const [newPosts, setNewPosts] = useState(false);
  useEffect(() => {
    if (!newPosts) return;
    const timeout = setTimeout(() => setNewPosts(false), 60000);
    return () => clearTimeout(timeout);
  }, [newPosts]);
  const refreshInPlace = useCallback(async () => {
    const request = generation.current;
    const shown = itemsRef.current;
    if (!shown) return;
    if (reposts || (shown.length <= PAGE && window.scrollY < 150)) { load(); return; }
    try {
      const own = shown.filter((i) => !i.repostedBy).length;
      const fresh = saved || tag ? (await fetchPage(0)).map((i) => i.post) : await loadPosts({ tab, authorId, communityId, postId, offset: 0, before: ranked ? visitStart(me.id) : null, limit: Math.min(50, Math.max(PAGE, own)) });
      if (request !== generation.current) return;
      const byId = new Map(fresh.map((p) => [p.id, p]));
      setItems((old) => old && old.map((i) => (byId.has(i.post.id) ? { ...i, post: byId.get(i.post.id) } : i)));
      const additions = saved ? [] : newOnFirstPage(shown, fresh, PAGE);
      setNewPosts(additions.length ? additions : false);
    } catch { /* keep what's shown */ }
  }, [load, fetchPage, saved, reposts, tag, tab, authorId, communityId, postId, ranked, me.id]);

  const firstVersion = useRef(refreshVersion);
  useEffect(() => {
    if (refreshVersion === firstVersion.current) return;
    refreshInPlace();
  }, [refreshVersion, refreshInPlace]);

  // A post asks for a refresh after a change; a deleted post or blocked person just leaves the list.
  const changed = useCallback((what) => {
    if (what?.saved) { // saved, unsaved or moved: on the Saved page it may leave the list
      const { id, bookmarkId, collection: to } = what.saved;
      const gone = saved && (!bookmarkId || (collection && to !== collection));
      setItems((old) => old && (gone ? old.filter((i) => i.post.id !== id)
        : old.map((i) => (i.post.id === id ? { ...i, post: { ...i.post, bookmarkId, collection: to } } : i))));
      onSavedChange?.();
      return;
    }
    if (what?.removed || what?.blocked) {
      setNewPosts(false);
      setOlderPin(old => old && (old.post.id === what.removed || old.post.author_id === what.blocked) ? null : old);
    }
    if (what?.removed && mine.current?.post.id === what.removed) mine.current = null;
    if (what?.removed) setItems((old) => old && old.filter((i) => i.post.id !== what.removed));
    else if (what?.blocked) setItems((old) => old && old.filter((i) => i.post.author_id !== what.blocked));
    else refreshInPlace();
  }, [refreshInPlace, saved, collection, onSavedChange]);
  // Everything on screen was taken out but there is more: load the next ones.
  useEffect(() => { if (saved && more && items?.length === 0) load(); }, [saved, more, items, load]);

  function showNew() {
    setNewPosts(false);
    window.scrollTo({ top: 0, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
    const have = new Set(items.map(i => i.post.id));
    const add = newPosts.filter(p => !have.has(p.id)).map(post => ({
      key: 'p' + post.id, post, at: post.created_at, repostedBy: null,
    }));
    setItems(old => old && [...add, ...old.filter(i => !add.some(n => n.key === i.key))]);
    loadExtras(add, true);
  }

  async function loadMore() {
    if (paging.current || refreshing.current || !items || !more) return;
    const request = generation.current;
    paging.current = true;
    setBusy(true);
    setError('');
    try {
      const own = items.filter((i) => !i.repostedBy);
      const next = await fetchPage(offsetRef.current, own[own.length - 1]?.post);
      if (request !== generation.current) return;
      offsetRef.current += next.length;
      const seen = new Set(items.map((i) => i.key));
      const add = next.filter((i) => !seen.has(i.key));
      setItems(old => old ? [...old, ...add.filter(i => !old.some(p => p.key === i.key))] : old);
      setMore(next.length === PAGE && add.length > 0);
      loadExtras(add, true);
    } catch (err) {
      if (request === generation.current) setError(friendlyError(err));
    } finally {
      if (request === generation.current) { paging.current = false; setBusy(false); }
    }
  }

  useEffect(() => {
    if (!more || busy || error || postId || !items?.length || !moreButton.current || typeof IntersectionObserver === 'undefined') return;
    const observer = new IntersectionObserver(entries => {
      if (entries.some(entry => entry.isIntersecting)) loadMore();
    }, { rootMargin: '200px' });
    observer.observe(moreButton.current);
    return () => observer.disconnect();
  }, [more, busy, error, postId, items, fetchPage]);

  if (error && !items) return (
    <section className="card center">
      <p className="error" role="alert">{error}</p>
      <button className="btn" onClick={() => { setError(''); load(); }}>{t('tryAgain')}</button>
    </section>
  );
  if (!items) return (
    <div role="status" aria-label={t('loadingPosts')} aria-busy="true" style={{ display: 'grid', gap: 12 }}>
      {Array.from({ length: 3 }, (_, i) => (
        <div className="card" key={i} aria-hidden="true" style={{ padding: 16, margin: 0, minWidth: 0 }}>
          <div className="row" style={{ gap: 12, marginBottom: 16 }}>
            <div style={{ width: 40, height: 40, borderRadius: '50%', background: 'currentColor', opacity: 0.09, flexShrink: 0 }} />
            <div className="grow">
              <div style={{ width: '42%', height: 12, borderRadius: 6, background: 'currentColor', opacity: 0.09, marginBottom: 8 }} />
              <div style={{ width: '24%', height: 9, borderRadius: 6, background: 'currentColor', opacity: 0.07 }} />
            </div>
          </div>
          {['88%', '72%', '48%'].map(width => (
            <div key={width} style={{ width, height: 12, borderRadius: 6, background: 'currentColor', opacity: 0.09, marginBottom: 8 }} />
          ))}
        </div>
      ))}
    </div>
  );
  const top = pin.id && (items.find(i => !i.repostedBy && i.post.id === pin.id)
    || (olderPin?.post.id === pin.id && olderPin.post.author_id === authorId ? olderPin : null));
  const displayed = top ? [top, ...items.filter(i => i.key !== top.key)] : items;
  const asks = ranked && homeFeed && !viewAs ? asksFor(me.id, displayed.map((i) => i.post)) : null;
  const people = ranked && homeFeed ? peopleAbove(displayed.map((i) => i.post), me.id) : null;
  const firstAgain = ranked ? displayed.find((i) => i.post.again)?.key : null;
  if (displayed.length === 0) {
    return (
      <p className="muted center empty">
        {saved ? t(collection ? 'nothingInCollection' : 'noSavedPosts') : postId ? t('postGone') : friendsOnly ? t('noFriendPosts') : followingOnly ? t('noFollowingPosts') : t(reposts ? 'noReposts' : 'noPosts')}
      </p>
    );
  }
  return (
    <>
      {newPosts && newPosts.some(p => !items.some(i => i.post.id === p.id)) && (
        <button className="new-posts-pill" onClick={showNew}><Icon name="arrowUp" size={16} /> {t('newPostsPill')}</button>
      )}
      {displayed.map((i) => (
        <Fragment key={i.key}>
        {i.key === firstAgain && (
          <CaughtUp people={!people} />
        )}
        {i.post.id === people && <SomePeople />}
        {ranked && i.post.back && <p className="back-again muted small"><Icon name="comment" size={14} /> {t('newSinceSeen')}</p>}
        <MutedFold post={i.post} off={Boolean(postId)}>
        <PostCard
          pinned={i === top}
          onPin={authorId === me.id && !i.repostedBy && !i.post.community_id && !i.post.hidden
            ? () => pin.toggle(i.post.id) : null}
          key={i.key}
          post={i.post}
          repostedBy={i.repostedBy}
          onChanged={changed}
          startOpen={Boolean(postId)}
          canModerate={canModerate}
          group={communityId ? null : groups[i.post.community_id]}
          canFollow={canFollow.has(i.post.author_id)}
          followsMe={followers.has(i.post.author_id)}
          onFollowed={() => setCanFollow((old) => { const n = new Set(old); n.delete(i.post.author_id); return n; })}
          onHide={homeFeed ? () => hidePost(i.post) : null}
          onSnooze={homeFeed ? () => snoozeAuthor(i.post) : null}
          onInterest={homeFeed && ranked ? (v) => interest(i.post, v) : null}
        />
        </MutedFold>
        {asks?.has(i.post.id) && answers[i.post.id] !== 0 && answers[i.post.author_id] === undefined && (
          <AskInterest name={i.post.author.display_name} answer={answers[i.post.id]} onAnswer={(v) => answer(i.post, v)} />
        )}
        </Fragment>
      ))}
      {error && <p className="error" role="alert">{error}</p>}
      {more && !postId && <button ref={moreButton} className="btn wide" disabled={busy} onClick={loadMore}>{busy ? t('loading') : error ? t('tryAgain') : t('loadMore')}</button>}
    </>
  );
}

// Posts or reposts on a profile: two tabs, so what they shared doesn't push their own posts away.
export function PostsOrReposts({ reposts, onPick }) {
  const t = useT();
  return (
    <div className="pill-tabs profile-tabs" role="group" aria-label={t('posts')}>
      {[false, true].map((k) => (
        <button key={String(k)} type="button" aria-pressed={reposts === k} className={reposts === k ? 'on' : ''} onClick={() => onPick(k)}>{t(k ? 'repostsWord' : 'posts')}</button>
      ))}
    </div>
  );
}

// A post with one of your muted words: folded into one line, with "Show anyway".
// Never your own posts, and never a post you opened on purpose (off).
function MutedFold({ post, off, children }) {
  const { me } = useApp();
  const t = useT();
  const words = useMutedWords(me.id);
  const [reveal, setReveal] = useState(false);
  const text = [post.body, ...(post.poll?.options || [])].join(' ');
  const word = !off && !reveal && post.author_id !== me.id ? mutedMatch(text, words) : null;
  if (!word) return children;
  return (
    <div className="card muted-fold">
      <span className="muted small">{t('mutedHidden', { word })}</span>
      <button type="button" className="link-btn" onClick={() => setReveal(true)}>{t('showAnyway')}</button>
    </div>
  );
}

// One post with its comments open, opened from a notification.
export function SinglePost({ id }) {
  const t = useT();
  const postId = Number(id);
  if (!Number.isInteger(postId)) return <p className="muted center">{t('badLink')}</p>;
  return (
    <>
      <a className="back-link" href="#/">{t('backToFeed')}</a>
      <PostList postId={postId} />
    </>
  );
}
