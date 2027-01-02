import { useCallback, useEffect, useImperativeHandle, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Icon } from './Icons.jsx';
import CloseFriendsEditor from './CloseFriends.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { ownerRemove } from '../lib/ownerRemove.js';
import { useT } from '../lib/i18n.jsx';
import { uploadPhoto } from '../lib/util.js';
import { Avatar } from './Bits.jsx';
import { MentionText } from './Mentions.jsx';
import { APP } from '../config.js';
import { StorySong } from './Song.jsx';
import { videoEnded } from '../lib/videos.js';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { cubeTurn, firstUnseen, storyKeyAction, storyProgress, heartBuzz } from '../lib/storyPlayback.js';
import { StoryHearts } from '../lib/storyHearts.js';
import { ringOf } from '../lib/storyGroups.js';
import { loadStories, useStories, useStoryOf } from '../lib/storyTray.js';

const STORY_MS = 5000;
const SONG_MS = 15000; // with a song
const COLORS = ['#d9692b', '#335577', '#2e9e5b', '#7b5cd6', '#c8412f', '#1f1d1a', '#0a7ea4', '#c2417c', '#b7791f', '#3f51b5'];

// The row of story rings at the top of the Feed.
export default function StoriesRow() {
  const { me, version, banned } = useApp();
  const t = useT();
  const [viewing, setViewing] = useState(null); // index into groups
  const [making, setMaking] = useState(false);

  const shared = useStories(me.id);
  // while a story is open its row stays as it was
  const held = useRef([]);
  if (viewing === null) held.current = shared || [];
  const groups = held.current;
  const load = useCallback(() => loadStories(me.id, true), [me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  const myGroup = groups[0]?.profile.id === me.id ? groups[0] : null;

  return (
    <>
      <div className="stories-row">
        <div className="story-item">
          <button className={`story-ring ${myGroup ? 'seen' : 'none'}`} onClick={() => (myGroup ? setViewing(0) : !banned && setMaking(true))}>
            <Avatar profile={{ ...me, id: null }} size={72} />
          </button>
          {!banned && <button className="story-add" aria-label={t('addStory')} onClick={() => setMaking(true)}>+</button>}
          <span className="strip-name">{t('yourStory')}</span>
        </div>
        {groups.map((g, i) =>
          g.profile.id === me.id ? null : (
            <button key={g.profile.id} className="story-item" onClick={() => setViewing(i)}>
              <span className={`story-ring ${ringOf(g)}`}>
                <Avatar profile={{ ...g.profile, id: null }} size={72} />
              </span>
              <span className="strip-name">{g.profile.display_name.split(' ')[0]}</span>
            </button>
          ),
        )}
      </div>
      {viewing !== null && groups[viewing] && (
        <StoryViewer
          groups={groups}
          start={viewing}
          onClose={() => {
            setViewing(null);
            load();
          }}
        />
      )}
      {making && <StoryMaker onClose={() => setMaking(false)} onPosted={load} />}
    </>
  );
}

/**
 * Someone's picture in the chats, with a circle when they have a story up (the owner's wish). A tap on it opens the
 * story; it stands inside the link to the chat or profile, which must not open then.
 */
export function StoryPicture({ profile, size }) {
  const { me } = useApp();
  const t = useT();
  const g = useStoryOf(me.id, profile?.id);
  const [open, setOpen] = useState(null);
  const picture = <Avatar profile={profile} size={size} />;
  if (!g && !open) return picture;
  const show = (e) => { e.preventDefault(); e.stopPropagation(); if (g) setOpen(g); };
  return (
    <>
      <span className={`story-around ${g ? ringOf(g) : 'seen'}`} role="button" tabIndex={0} aria-label={t('openStoryOf', { name: profile.display_name })} title={t('openStory')}
        onClick={show} onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') show(e); }}>{picture}</span>
      {open && createPortal(
        // (clicks in the story would travel up to the link it stands in)
        <div onClick={(e) => e.stopPropagation()}>
          <StoryViewer groups={[open]} start={0} onClose={() => { setOpen(null); loadStories(me.id, true); }} />
        </div>, document.body)}
    </>
  );
}

// Quick reactions, shown when you tap the message box.
const STORY_REACTIONS = ['😂', '😮', '😍', '😢', '👏', '🔥', '😡', '❤️'];
// What holding the heart gives: the one whose story it is sees that it was more than a like.
export const SUPER_HEART = '💖';

export function StoryViewer({ groups, start, onClose, startStory = null }) {
  const { me, can } = useApp();
  const t = useT();
  const [gi, setGi] = useState(start);
  const [reacted, setReacted] = useState({}); // story id -> your reaction
  const [reacting, setReacting] = useState(false);
  // a given story (opened from a chat reply), else the first one not seen yet
  const [si, setSi] = useState(() => {
    const list = groups[start].stories;
    const given = startStory == null ? -1 : list.findIndex((s) => s.id === startStory);
    return given >= 0 ? given : firstUnseen(list);
  });
  const [manuallyPaused, setManuallyPaused] = useState(false);
  const [replyFocused, setReplyFocused] = useState(false);
  const [reply, setReply] = useState('');
  const [viewers, setViewers] = useState(null);
  const [progress, setProgress] = useState(0);
  const [holding, setHolding] = useState(false);   // a finger on the story or on the heart
  const [bare, setBare] = useState(false);         // held a moment: everything over the photo steps aside
  const [ready, setReady] = useState({});          // photos on the screen (or that can't be loaded): the time runs from then
  const [turn, setTurn] = useState(0);             // the cube, -1 to 1: above 0 is towards the next person
  const [pull, setPull] = useState(0);             // pulled down, in pixels
  const [menu, setMenu] = useState(false);
  const at = useRef({});                           // where you were with each person
  const turnRef = useRef(0);
  const anim = useRef(0);
  const inputRef = useRef(null);
  const hearts = useRef(null);
  const clock = useRef({ storyId: null, elapsed: 0 });
  const film = useRef(null); // the story's video, when it has one
  const dialogRef = useRef(null);
  const closeRef = useRef(null);

  const group = groups[gi];
  const story = group?.stories[si];
  const mine = group?.profile.id === me.id;
  const storyId = story?.id;
  const paused = manuallyPaused || replyFocused || Boolean(reply) || Boolean(viewers) || holding || menu || turn !== 0 || pull > 0 || Boolean(story?.image_url && !ready[storyId]);

  const turnBy = useCallback((v) => { turnRef.current = v; setTurn(v); }, []);
  // Turns the cube the rest of the way (or back, with 0), then the next person is the one in front.
  const turnTo = useCallback((to) => {
    cancelAnimationFrame(anim.current);
    const from = turnRef.current;
    const done = () => {
      if (to !== 0) {
        at.current[gi] = si;
        setSi(at.current[gi + to] ?? firstUnseen(groups[gi + to].stories));
        setGi(gi + to);
        setReply('');
      }
      turnBy(0);
    };
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return done();
    const ms = 380 * Math.max(0.35, Math.abs(to - from));
    const start = performance.now();
    const step = (now) => {
      const t = Math.min(1, (now - start) / ms);
      if (t >= 1) return done();
      turnBy(from + (to - from) * (1 - (1 - t) ** 3));
      anim.current = requestAnimationFrame(step);
    };
    anim.current = requestAnimationFrame(step);
  }, [gi, si, groups, turnBy]);
  useEffect(() => () => cancelAnimationFrame(anim.current), []);

  const next = useCallback(() => {
    if (!group || turnRef.current) return;
    if (si + 1 < group.stories.length) setSi(si + 1);
    else if (gi + 1 < groups.length) turnTo(1);
    else onClose();
  }, [si, gi, group, groups.length, onClose, turnTo]);

  const prev = () => {
    if (turnRef.current) return;
    if (si > 0) setSi(si - 1);
    else if (gi > 0) turnTo(-1);
  };

  // The next photo is fetched while you look at this one.
  useEffect(() => { const u = group?.stories[si + 1]?.image_url; if (u) new Image().src = u; }, [group, si]);

  // A finger (or the mouse) on the story: tap for next and back, hold to pause, slide sideways to the next person,
  // down to close, up to write.
  const touch = useRef(null);
  function stageDown(e) {
    if (e.target.closest?.('a')) return; // an @name in the words: the press is the link's
    if (e.button || turnRef.current) return;
    e.currentTarget.setPointerCapture?.(e.pointerId);
    touch.current = { x: e.clientX, y: e.clientY, at: performance.now(), way: null, w: e.currentTarget.clientWidth, left: e.currentTarget.getBoundingClientRect().left, bare: setTimeout(() => setBare(true), 220) };
    setHolding(true);
  }
  function stageMove(e) {
    const f = touch.current;
    if (!f) return;
    const dx = e.clientX - f.x; const dy = e.clientY - f.y;
    if (!f.way && Math.hypot(dx, dy) > 10) { f.way = Math.abs(dx) > Math.abs(dy) ? 'x' : 'y'; clearTimeout(f.bare); setBare(false); }
    if (f.way === 'x') {
      const v = -dx / f.w;
      turnBy(groups[gi + Math.sign(v)] ? Math.max(-0.99, Math.min(0.99, v)) : 0);
    } else if (f.way === 'y') setPull(Math.max(0, dy));
  }
  function stageUp(e) {
    const f = touch.current;
    touch.current = null;
    if (!f) return;
    clearTimeout(f.bare); setBare(false); setHolding(false);
    const dx = e.clientX - f.x; const dy = e.clientY - f.y; const ms = performance.now() - f.at;
    if (e.type === 'pointercancel') { setPull(0); return turnTo(0); }
    if (f.way === 'x') {
      const far = Math.abs(turnRef.current) > 0.35 || (ms < 300 && Math.abs(dx) > 40);
      turnTo(far && turnRef.current ? Math.sign(turnRef.current) : 0);
    } else if (f.way === 'y') {
      if (dy > 110) return onClose();
      setPull(0);
      if (dy < -50) { if (mine) showViewers(); else inputRef.current?.focus(); }
    } else if (ms < 280) { if (e.clientX - f.left < f.w * 0.3) prev(); else next(); }
  }

  // Mark as seen and reset the timer for each story.
  useEffect(() => {
    if (!story) return;
    setProgress(0);
    setViewers(null);
    if (!mine && !story.seen) {
      story.seen = true;
      supabase.from('story_views').insert({ story_id: story.id, viewer: me.id }).then(() => {});
    }
  }, [story, mine, me.id]);

  // Remember elapsed time across pauses, but give each new story a fresh timer.
  useEffect(() => {
    if (storyId == null) return undefined;
    if (clock.current.storyId !== storyId) clock.current = { storyId, elapsed: 0 };
    if (paused) return undefined;
    const playback = clock.current;
    const long = story.song && !story.video ? SONG_MS : STORY_MS;
    const started = performance.now() - playback.elapsed;
    const timer = setInterval(() => {
      // a video tells its own time (it may wait for the internet)
      const v = film.current;
      const p = v?.duration ? (v.ended ? 1 : Math.min(0.999, v.currentTime / v.duration)) : storyProgress(performance.now() - started, long);
      setProgress(p);
      if (p === 1) {
        clearInterval(timer);
        next();
      }
    }, 80);
    return () => {
      clearInterval(timer);
      playback.elapsed = Math.min(long, performance.now() - started);
    };
  }, [storyId, story, paused, next]);

  useEffect(() => {
    const v = film.current;
    if (!v) return;
    const waiting = !ready[storyId];
    if (paused && !waiting) v.pause();
    // a browser that wants no sound by itself plays it silently
    else v.play().catch((e) => { if (e.name === 'NotAllowedError') { v.muted = true; v.play().catch(() => {}); } });
  }, [storyId, paused, ready]);

  useEffect(() => {
    const opener = document.activeElement;
    const dialog = dialogRef.current;
    closeRef.current?.focus({ preventScroll: true });
    return () => {
      if (document.activeElement === document.body || dialog?.contains(document.activeElement)) {
        opener?.focus?.({ preventScroll: true });
      }
    };
  }, []);

  async function showViewers() {
    const [{ data }, { data: given }] = await Promise.all([
      supabase.from('story_views')
        .select('viewed_at, viewer:profiles!story_views_viewer_fkey(id, username, display_name, avatar_url)')
        .eq('story_id', story.id)
        .order('viewed_at', { ascending: false }),
      // before database update 094 there are only views
      supabase.from('story_reactions').select('profile_id, emoji').eq('story_id', story.id),
    ]);
    const by = new Map((given || []).map((r) => [r.profile_id, r.emoji]));
    // people who reacted come first
    setViewers((data || []).map((v) => ({ ...v, reaction: by.get(v.viewer?.id) })).sort((a, b) => Number(!a.reaction) - Number(!b.reaction)));
  }

  // What you already reacted with on this story.
  useEffect(() => {
    if (storyId == null || mine || storyId in reacted) return;
    supabase.from('story_reactions').select('emoji').eq('story_id', storyId).eq('profile_id', me.id).maybeSingle()
      .then(({ data }) => { if (data) setReacted((r) => (storyId in r ? r : { ...r, [storyId]: data.emoji })); });
  }, [storyId, mine, me.id]); // eslint-disable-line react-hooks/exhaustive-deps

  async function remove() {
    if (viewAs) return staffRemove();
    if (!(await ask(t('confirmDeleteStory')))) return;
    await supabase.from('stories').delete().eq('id', story.id);
    onClose();
  }

  async function staffRemove() {
    if (viewAs) {
      if (!(await ask(t('ownRemoveThing'), { confirm: t('remove') }))) return;
      const failed = await ownerRemove('story', story.id);
      if (failed) return showError(failed);
      toast(t('ownRemoved'));
      return onClose();
    }
    const reason = await askText(t('removeStoryAsk'), { placeholder: t('adm_reasonShown'), danger: true, confirm: t('adm_remove') });
    if (reason === null) return;
    const { error } = await supabase.rpc('mod_remove_story', { p_story: story.id, p_reason: reason });
    if (error) return showError(error, /mod_remove_story|function/i.test(error.message) ? t('needUpdate025') : null);
    toast(t('adm_done'));
    onClose();
  }

  // A reply goes to your chat with them, with a little card of the story.
  async function send(text) {
    const { data: chatId, error } = await supabase.rpc('start_direct_chat', { p_other: group.profile.id });
    if (error) { showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null); return false; }
    let { error: err } = await supabase.from('messages').insert({ chat_id: chatId, sender_id: me.id, body: text, story_id: story.id });
    if (err && /story_id/.test(err.message)) {
      // before database update 025: the old text form
      const quote = story.text_body || t('photo');
      ({ error: err } = await supabase.from('messages').insert({ chat_id: chatId, sender_id: me.id, body: t('storyReplyText', { story: quote.slice(0, 60), reply: text }) }));
    }
    if (err) { showError(err); return false; }
    return true;
  }

  async function sendReply(e) {
    e.preventDefault();
    const text = reply.trim();
    if (!text) return;
    if (!(await send(text))) return;
    setReply('');
    toast(t('replySent'));
  }

  // One reaction per story: tap again to take it back, tap another to change it.
  // They get a notification from the database (161), never a message in the chat.
  async function react(emoji) {
    if (reacting) return;
    setReacting(true);
    const before = reacted[story.id] || null;
    const next = before === emoji ? null : emoji;
    const keep = (e) => setReacted((r) => ({ ...r, [story.id]: e }));
    keep(next);
    const row = { story_id: story.id, profile_id: me.id };
    const { error } = next
      ? await supabase.from('story_reactions').upsert({ ...row, emoji: next }, { onConflict: 'story_id,profile_id' })
      : await supabase.from('story_reactions').delete().match(row);
    if (error) { keep(before); showError(error); } else if (!next) toast(t('storyUnreacted'));
    setReacting(false);
  }

  if (!story) return null;

  return (
    <div ref={dialogRef} className="story-viewer" role="dialog" aria-label={t('stories')}
      onKeyDown={(e) => {
        if (e.defaultPrevented || e.target.closest?.('.sheet')) return;
        const inEditor = Boolean(e.target.closest?.('input, textarea, select, [contenteditable]:not([contenteditable="false"])'));
        const action = storyKeyAction(e, inEditor);
        if (!action) return;
        e.preventDefault();
        if (action === 'close') onClose();
        else if (action === 'prev') prev();
        else next();
      }}
    >
      <div className="story-cube" style={{ transform: pull ? `translateY(${pull}px) scale(${1 - Math.min(0.2, pull / 2400)})` : undefined, borderRadius: pull ? 24 : undefined }}>
        <StoryFace group={group} si={si} progress={progress} away={-turn} bare={bare} paused={paused} film={film} onPhoto={() => setReady((r) => (r[storyId] ? r : { ...r, [storyId]: true }))}
          stage={{ onPointerDown: stageDown, onPointerMove: stageMove, onPointerUp: stageUp, onPointerCancel: stageUp }}
          buttons={<>
            {!mine && (can('stories.remove') || viewAs) && (
              <span className="story-more">
                <button type="button" className="story-close" aria-label={t('more')} aria-expanded={menu} onClick={() => setMenu((v) => !v)}><Icon name="more" size={22} /></button>
                {menu && <button type="button" className="story-menu" onClick={() => { setMenu(false); staffRemove(); }}><Icon name="trash" size={17} /> {t('removeStoryStaff')}</button>}
              </span>
            )}
            <button type="button" className="story-close story-pause" aria-label={t(manuallyPaused ? 'resumeStory' : 'pauseStory')}
              onClick={() => setManuallyPaused((value) => !value)}>
              <Icon name={manuallyPaused ? 'play' : 'pause'} size={20} />
            </button>
            <button ref={closeRef} type="button" className="story-close" aria-label={t('cancel')} onClick={onClose}><Icon name="close" size={22} /></button>
          </>}
          taps={<>
            <button type="button" className="story-tap left" aria-label={t('back')} onClick={prev} />
            <button type="button" className="story-tap right" aria-label={t('next')} onClick={next} />
          </>}
          onProfile={onClose}>
      <div className="story-bottom">
        {mine ? (
          <div className="row between">
            <button className="btn small" onClick={showViewers}><Icon name="eye" size={16} /> {t('seenByCount')}</button>
            <button className="btn small danger" onClick={remove}>{t('delete')}</button>
          </div>
        ) : (
          <>
            {replyFocused && !reply && (
              <div className="story-reacts">
                {STORY_REACTIONS.map((e) => (
                  <button key={e} type="button" className={reacted[story.id] === e ? 'on' : ''} aria-pressed={reacted[story.id] === e} aria-label={t('reactWith', { e })}
                    onPointerDown={(ev) => ev.preventDefault()} onClick={() => { inputRef.current?.blur(); if (reacted[story.id] !== e) { hearts.current?.rain(e); react(e); } }}><Emoji e={e} /></button>
                ))}
              </div>
            )}
            <div className="story-row">
              <form className="story-reply" onSubmit={sendReply}>
                <input
                  ref={inputRef}
                  placeholder={t('storySend')}
                  aria-label={t('replyToStory', { name: group.profile.display_name.split(' ')[0] })}
                  value={reply}
                  onFocus={() => setReplyFocused(true)}
                  onBlur={() => setReplyFocused(false)}
                  onChange={(e) => setReply(e.target.value)}
                  maxLength={500}
                />
                {reply.trim() && <button className="story-send" aria-label={t('send')}><Icon name="send" size={20} /></button>}
              </form>
              {!replyFocused && !reply && (
                <HeartButton reaction={reacted[story.id]} hearts={hearts} onHolding={setHolding}
                  onTap={() => { if (reacted[story.id]) react(reacted[story.id]); else { hearts.current?.burst(); react('❤️'); } }}
                  onBig={() => { if (reacted[story.id] !== SUPER_HEART) react(SUPER_HEART); }} />
              )}
            </div>
          </>
        )}
      </div>
        </StoryFace>
        {turn !== 0 && groups[gi + Math.sign(turn)] && (
          <StoryFace key="beside" group={groups[gi + Math.sign(turn)]} si={at.current[gi + Math.sign(turn)] ?? firstUnseen(groups[gi + Math.sign(turn)].stories)} progress={0} away={Math.sign(turn) - turn}>
            <div className="story-bottom" aria-hidden="true">{groups[gi + Math.sign(turn)].profile.id !== me.id && <div className="story-row"><div className="story-reply"><span className="story-hint">{t('storySend')}</span></div><span className="story-heart"><Icon name="heart" size={28} /></span></div>}</div>
          </StoryFace>
        )}
      </div>
      <HeartsLayer ref={hearts} />

      {viewers && (
        <div className="sheet-backdrop" onClick={() => setViewers(null)}>
          <div className="sheet card" onClick={(e) => e.stopPropagation()}>
            <h3>{t('viewsCount', { n: viewers.length })}</h3>
            {viewers.length === 0 && <p className="muted small">{t('noViewsYet')}</p>}
            {viewers.map((v) => v.viewer && (
              <a key={v.viewer.id} className="person" href={`#/u/${encodeURIComponent(v.viewer.username)}`} onClick={onClose}>
                <Avatar profile={{ ...v.viewer, id: null }} size={32} />
                <span className="grow">{v.viewer.display_name}</span>
                <span className="muted small">{t.ago(v.viewed_at)}</span>
                {v.reaction && <Emoji e={v.reaction} />}
              </a>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}

// One side of the cube: the bars, who and when, the photo or words, and what is under it.
function StoryFace({ group, si, progress, away, bare, paused, film, onPhoto, stage, buttons, taps, onProfile, children }) {
  const t = useT();
  const story = group.stories[si];
  const [noFilm, setNoFilm] = useState(null); // couldn't be played: its cover stays
  const moves = film && story.video && !videoEnded(story.video) && noFilm !== story.id;
  const link = `#/u/${encodeURIComponent(group.profile.username)}`;
  const style = away ? {
    transformOrigin: away < 0 ? '100% 50%' : '0 50%',
    transform: `translateX(${away * 100}%) perspective(1500px) rotateY(${cubeTurn(away)}deg)`,
  } : undefined;
  return (
    <div className={`story-face ${bare ? 'bare' : ''}`} style={style} aria-hidden={onPhoto ? undefined : true}>
      <div className="story-stage" style={story.image_url ? undefined : { background: story.bg }} {...stage}>
        {story.image_url && <img key={`${story.id}b`} className="story-behind" src={story.image_url} alt="" draggable={false} />}
        {story.image_url && !moves && <img key={story.id} className="story-photo" src={story.image_url} alt="" draggable={false} onLoad={onPhoto} onError={onPhoto} />}
        {moves && <video key={story.id} ref={film} className="story-photo" src={`${APP.photosUrl}/videos/${story.video.name}`} poster={story.image_url} playsInline onPlaying={onPhoto} onError={() => setNoFilm(story.id)} />}
        {story.text_body && <p className={story.image_url ? 'story-caption' : 'story-text'} onClick={(e) => { if (e.target.closest('a')) onProfile?.(); }}><MentionText text={story.text_body} /></p>}
        {taps}
        {onPhoto && story.post_id && <a className="story-post" href={`#/p/${story.post_id}`} onClick={onProfile} onPointerDown={(e) => e.stopPropagation()}>{t('viewPost')} ›</a>}
      </div>
      <div className="story-over">
        <div className="story-bars">
          {group.stories.map((s, i) => (
            <span key={s.id} className="story-bar">
              <span style={{ width: `${i < si ? 100 : i === si ? Math.min(100, progress * 100) : 0}%` }} />
            </span>
          ))}
        </div>
        <div className="story-top">
          <a href={link} onClick={onProfile}><Avatar profile={{ ...group.profile, id: null }} size={34} /></a>
          <a className="story-name" href={link} onClick={onProfile}>{group.profile.display_name}</a>
          <span className="story-time">{t.ago(story.created_at)} · <Icon name={story.audience === 'everyone' ? 'globe' : story.audience === 'close_friends' ? 'star' : 'friends'} size={13} label={story.audience === 'close_friends' ? t('closeFriends') : undefined} /></span>
          {buttons}
        </div>
        {story.song && <StorySong key={story.id} story={story} paused={paused} front={Boolean(onPhoto)} />}
      </div>
      {children}
      {away ? <div className="story-shade" style={{ opacity: Math.min(0.6, Math.abs(away) * 0.6) }} /> : null}
    </div>
  );
}

// The heart beside the message box: tap to give one or take it back, hold for a super heart.
function HeartButton({ reaction, hearts, onTap, onBig, onHolding }) {
  const t = useT();
  const hold = useRef({ timer: 0, on: false, done: false });
  useEffect(() => { const h = hold.current; return () => clearTimeout(h.timer); }, []);
  function down(e) {
    if (e.button) return;
    e.currentTarget.setPointerCapture?.(e.pointerId);
    const h = hold.current;
    h.done = false;
    h.timer = setTimeout(() => { h.on = true; hearts.current?.hold(); onHolding(true); navigator.vibrate?.(heartBuzz()); }, 180);
  }
  function up(send) {
    const h = hold.current;
    clearTimeout(h.timer);
    if (!h.on) return;
    h.on = false; h.done = true;
    hearts.current?.release(send); onHolding(false); navigator.vibrate?.(0);
    if (send) { navigator.vibrate?.([45, 60, 25]); onBig(); }
  }
  return (
    <button type="button" className={`story-heart ${reaction ? 'on' : ''}`} aria-pressed={Boolean(reaction)} aria-label={reaction ? t('storyTakeBack', { e: reaction }) : t('storyLike')} data-story-heart
      onPointerDown={down} onPointerUp={() => up(true)} onPointerCancel={() => up(false)} onContextMenu={(e) => e.preventDefault()}
      onClick={() => { if (hold.current.done) { hold.current.done = false; return; } onTap(); }}>
      {reaction && reaction !== '❤️' && reaction !== SUPER_HEART
        ? <Emoji e={reaction} />
        : <span key={reaction || 'none'} className={reaction === SUPER_HEART ? 'super' : ''}><Icon name={reaction ? 'heartFilled' : 'heart'} size={reaction === SUPER_HEART ? 31 : 28} /></span>}
    </button>
  );
}

// Where the hearts are drawn: over everything, never in the way of a finger, and only while there are some.
function HeartsLayer({ ref }) {
  const canvas = useRef(null);
  const box = useRef(null);
  const [rain, setRain] = useState([]);
  const run = useRef({ hearts: new StoryHearts(), frame: 0 });
  useEffect(() => { const r = run.current; return () => cancelAnimationFrame(r.frame); }, []);
  useImperativeHandle(ref, () => {
    const r = run.current;
    const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
    const go = () => {
      cancelAnimationFrame(r.frame);
      const c = canvas.current; const around = box.current.getBoundingClientRect();
      const b = box.current.parentElement.querySelector('[data-story-heart]')?.getBoundingClientRect();
      if (b) r.at = { x: b.left + b.width / 2 - around.left, y: b.top + b.height / 2 - around.top };
      const k = Math.min(2, window.devicePixelRatio || 1);
      c.width = around.width * k; c.height = around.height * k;
      const ctx = c.getContext('2d');
      const step = (now) => {
        const more = r.hearts.frame(now);
        ctx.setTransform(k, 0, 0, k, 0, 0);
        r.hearts.draw(ctx, around.width, around.height, r.at || { x: around.width - 36, y: around.height - 40 }, now);
        if (more) r.frame = requestAnimationFrame(step);
      };
      r.frame = requestAnimationFrame(step);
    };
    return {
      burst() { if (!calm()) { r.hearts.burst(performance.now()); go(); } },
      hold() { r.hearts.hold(performance.now()); go(); },
      release(send) { r.hearts.release(performance.now(), send && !calm()); go(); },
      rain(e) {
        if (e === '❤️') return this.burst();
        if (calm()) return;
        const id = performance.now();
        setRain((list) => [...list, { id, e, each: Array.from({ length: 9 }, () => ({ left: `${8 + Math.random() * 78}%`, animationDelay: `${Math.random() * 0.5}s`, '--turn': `${Math.random() * 50 - 25}deg`, '--big': 0.7 + Math.random() * 0.6 })) }]);
        setTimeout(() => setRain((list) => list.filter((x) => x.id !== id)), 1900);
      },
    };
  }, []);
  return (
    <div className="story-hearts" ref={box} aria-hidden="true">
      <canvas ref={canvas} />
      {rain.map((x) => x.each.map((style, i) => <span key={`${x.id}-${i}`} className="story-rain" style={style}><Emoji e={x.e} /></span>))}
    </div>
  );
}

function StoryMaker({ onClose, onPosted }) {
  const { me } = useApp();
  const t = useT();
  const [mode, setMode] = useState('photo');
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState(null);
  const [text, setText] = useState('');
  const [bg, setBg] = useState(COLORS[0]);
  const [audience, setAudience] = useState(me.is_page ? 'everyone' : 'friends');
  const [editingList, setEditingList] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!file) return setPreview(null);
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  const ready = mode === 'photo' ? Boolean(file) : text.trim().length > 0;

  async function share() {
    setBusy(true);
    try {
      const image_url = mode === 'photo' ? await uploadPhoto(me.id, file, 1280) : null;
      const { error } = await supabase.from('stories').insert({
        profile_id: me.id,
        image_url,
        text_body: text.trim().slice(0, 200),
        bg,
        audience,
      });
      if (error) throw error.code === '23514' && audience === 'close_friends' ? new Error(t('needUpdate059')) : error;
      onPosted();
      onClose();
    } catch (err) {
      showError(err, err?.message === t('needUpdate059') ? err.message : null);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card" onClick={(e) => e.stopPropagation()}>
        <h3>{t('newStory')}</h3>
        <div className="segmented">
          <button type="button" className={mode === 'photo' ? 'on' : ''} onClick={() => setMode('photo')}><Icon name="camera" size={16} /> {t('photoStory')}</button>
          <button type="button" className={mode === 'text' ? 'on' : ''} onClick={() => setMode('text')}>Aa {t('textStory')}</button>
        </div>
        {mode === 'photo' ? (
          <>
            <input type="file" accept="image/*" onChange={(e) => setFile(e.target.files?.[0] || null)} />
            {preview && <img className="story-preview" src={preview} alt="" />}
            <input placeholder={t('addCaption')} value={text} maxLength={200} onChange={(e) => setText(e.target.value)} />
          </>
        ) : (
          <>
            <textarea
              className="story-text-input"
              style={{ background: bg }}
              rows={4}
              maxLength={200}
              placeholder={t('storyTextPlaceholder')}
              value={text}
              onChange={(e) => setText(e.target.value)}
            />
            <div className="row">
              {COLORS.map((c) => (
                <button
                  key={c}
                  type="button"
                  aria-label={c}
                  className={`swatch ${bg === c ? 'on' : ''}`}
                  style={{ background: c }}
                  onClick={() => setBg(c)}
                />
              ))}
            </div>
          </>
        )}
        {!me.is_page && <div className="segmented">
          <button type="button" className={audience === 'friends' ? 'on' : ''} onClick={() => setAudience('friends')}><Icon name="friends" size={16} /> {t('vis_friends')}</button>
          <button type="button" className={audience === 'close_friends' ? 'on' : ''} onClick={() => setAudience('close_friends')}><Icon name="star" size={16} /> {t('closeFriends')}</button>
          <button type="button" className={audience === 'everyone' ? 'on' : ''} onClick={() => setAudience('everyone')}><Icon name="globe" size={16} /> {t('vis_everyone')}</button>
        </div>}
        {audience === 'close_friends' && (
          <button type="button" className="link-btn" onClick={() => setEditingList(true)}>{t('editCloseFriends')}</button>
        )}
        {editingList && <CloseFriendsEditor onClose={() => setEditingList(false)} />}
        <div className="row between">
          <button type="button" className="btn" onClick={onClose}>{t('cancel')}</button>
          <button type="button" className="btn primary" disabled={!ready || busy} onClick={share}>
            {busy ? t('posting') : t('shareStory')}
          </button>
        </div>
      </div>
    </div>
  );
}

/**
 * The story a chat message replied to, ready for the viewer: the owner's live stories with this one
 * first in line, or just this story (your own after it ended). Null when it has ended or you may no
 * longer see it: the database decides.
 */
export async function storyFromReply(meId, storyId) {
  const cols = '*, author:profiles!stories_profile_id_fkey(id, username, display_name, avatar_url)';
  const { data: story, error } = await supabase.from('stories').select(cols).eq('id', storyId).maybeSingle();
  if (error) throw error;
  if (!story?.author) return null;
  const { data: live, error: e2 } = await supabase.from('stories').select(cols).eq('profile_id', story.profile_id)
    .gt('expires_at', new Date().toISOString()).order('created_at', { ascending: true });
  if (e2) throw e2;
  const list = (live || []).some((s) => s.id === storyId) ? live : [story];
  let seen = new Set(list.map((s) => s.id));
  if (story.profile_id !== meId) {
    const { data: views } = await supabase.from('story_views').select('story_id').eq('viewer', meId).in('story_id', list.map((s) => s.id));
    seen = new Set((views || []).map((v) => v.story_id));
  }
  return { profile: story.author, stories: list.map((s) => ({ ...s, seen: seen.has(s.id) })) };
}
