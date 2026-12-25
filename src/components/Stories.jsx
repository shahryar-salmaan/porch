import { useCallback, useEffect, useRef, useState } from 'react';
import { Icon } from './Icons.jsx';
import CloseFriendsEditor from './CloseFriends.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { ownerRemove } from '../lib/ownerRemove.js';
import { useT } from '../lib/i18n.jsx';
import { uploadPhoto } from '../lib/util.js';
import { Avatar } from './Bits.jsx';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { Emoji } from '../lib/emoji.jsx';
import { storyKeyAction, storyProgress } from '../lib/storyPlayback.js';

const STORY_MS = 5000;
const COLORS = ['#d9692b', '#335577', '#2e9e5b', '#7b5cd6', '#c8412f', '#1f1d1a', '#0a7ea4', '#c2417c', '#b7791f', '#3f51b5'];

// The row of story rings at the top of the Feed.
export default function StoriesRow() {
  const { me, version, banned } = useApp();
  const t = useT();
  const [groups, setGroups] = useState([]);
  const [viewing, setViewing] = useState(null); // index into groups
  const [making, setMaking] = useState(false);

  const load = useCallback(async () => {
    const cols = 'id, profile_id, image_url, text_body, bg, audience, created_at, author:profiles!stories_profile_id_fkey(id, username, display_name, avatar_url)';
    // Only you and people you follow (update 025); older databases: every story you may see.
    const tray = async () => {
      const r = await supabase.rpc('story_tray').select(cols);
      if (!r.error) return r;
      return supabase.from('stories').select(cols).gt('expires_at', new Date().toISOString())
        .order('created_at', { ascending: true }).limit(300);
    };
    const [{ data: stories }, { data: views }] = await Promise.all([
      tray(),
      supabase.from('story_views').select('story_id').eq('viewer', me.id),
    ]);
    const seen = new Set((views || []).map((v) => v.story_id));
    const byProfile = new Map();
    for (const s of stories || []) {
      if (!s.author) continue;
      if (!byProfile.has(s.profile_id)) byProfile.set(s.profile_id, { profile: s.author, stories: [] });
      byProfile.get(s.profile_id).stories.push({ ...s, seen: seen.has(s.id) || s.profile_id === me.id });
    }
    const mine = byProfile.get(me.id);
    const others = [...byProfile.values()]
      .filter((g) => g.profile.id !== me.id)
      .map((g) => ({ ...g, unseen: g.stories.some((s) => !s.seen), latest: g.stories[g.stories.length - 1].created_at }))
      .sort((a, b) => Number(b.unseen) - Number(a.unseen) || b.latest.localeCompare(a.latest));
    setGroups(mine ? [{ ...mine, unseen: false }, ...others] : others);
  }, [me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  const myGroup = groups[0]?.profile.id === me.id ? groups[0] : null;

  return (
    <>
      <div className="stories-row">
        <div className="story-item">
          <button className={`story-ring ${myGroup ? 'seen' : 'none'}`} onClick={() => (myGroup ? setViewing(0) : !banned && setMaking(true))}>
            <Avatar profile={{ ...me, id: null }} size={58} />
          </button>
          {!banned && <button className="story-add" aria-label={t('addStory')} onClick={() => setMaking(true)}>+</button>}
          <span className="strip-name">{t('yourStory')}</span>
        </div>
        {groups.map((g, i) =>
          g.profile.id === me.id ? null : (
            <button key={g.profile.id} className="story-item" onClick={() => setViewing(i)}>
              <span className={`story-ring ${g.unseen ? 'unseen' : 'seen'} ${g.unseen && g.stories.some((s) => !s.seen && s.audience === 'close_friends') ? 'close' : ''}`}>
                <Avatar profile={{ ...g.profile, id: null }} size={58} />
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

// Quick reactions under someone's story, like Instagram.
const STORY_REACTIONS = ['❤️', '😂', '😮', '😢', '😡', '🔥', '👏', '😍'];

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
    return Math.max(0, given >= 0 ? given : list.findIndex((s) => !s.seen));
  });
  const [manuallyPaused, setManuallyPaused] = useState(false);
  const [replyFocused, setReplyFocused] = useState(false);
  const [reply, setReply] = useState('');
  const [viewers, setViewers] = useState(null);
  const [progress, setProgress] = useState(0);
  const clock = useRef({ storyId: null, elapsed: 0 });
  const dialogRef = useRef(null);
  const closeRef = useRef(null);

  const group = groups[gi];
  const story = group?.stories[si];
  const mine = group?.profile.id === me.id;
  const storyId = story?.id;
  const paused = manuallyPaused || replyFocused || Boolean(reply) || Boolean(viewers);

  const next = useCallback(() => {
    if (!group) return;
    if (si + 1 < group.stories.length) setSi(si + 1);
    else if (gi + 1 < groups.length) {
      setGi(gi + 1);
      setSi(0);
    } else onClose();
  }, [si, gi, group, groups.length, onClose]);

  const prev = () => {
    if (si > 0) setSi(si - 1);
    else if (gi > 0) {
      setGi(gi - 1);
      setSi(groups[gi - 1].stories.length - 1);
    }
  };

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
    const started = performance.now() - playback.elapsed;
    const timer = setInterval(() => {
      const p = storyProgress(performance.now() - started, STORY_MS);
      setProgress(p);
      if (p === 1) {
        clearInterval(timer);
        next();
      }
    }, 80);
    return () => {
      clearInterval(timer);
      playback.elapsed = Math.min(STORY_MS, performance.now() - started);
    };
  }, [storyId, paused, next]);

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

  // A reply or a reaction goes to your chat with them, with a little card of the story.
  async function send(text, quiet = false) {
    const { data: chatId, error } = await supabase.rpc('start_direct_chat', { p_other: group.profile.id });
    if (error && quiet) return false;
    if (error) { showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null); return false; }
    let { error: err } = await supabase.from('messages').insert({ chat_id: chatId, sender_id: me.id, body: text, story_id: story.id });
    if (err && /story_id/.test(err.message)) {
      // before database update 025: the old text form
      const quote = story.text_body || t('photo');
      ({ error: err } = await supabase.from('messages').insert({ chat_id: chatId, sender_id: me.id, body: t('storyReplyText', { story: quote.slice(0, 60), reply: text }) }));
    }
    if (err) { if (!quiet) showError(err); return false; }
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
    // the first one also goes to their messages, so they hear about it
    const told = !before && next ? await send(next, !error) : false;
    if (error && !told) { keep(before); if (before) showError(error); } else toast(next ? t('storyReacted', { e: next }) : t('storyUnreacted'));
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
      <div className="story-bars">
        {group.stories.map((s, i) => (
          <span key={s.id} className="story-bar">
            <span style={{ width: `${i < si ? 100 : i === si ? Math.min(100, progress * 100) : 0}%` }} />
          </span>
        ))}
      </div>
      <div className="story-top">
        <a href={`#/u/${encodeURIComponent(group.profile.username)}`} onClick={onClose}><Avatar profile={{ ...group.profile, id: null }} size={34} /></a>
        <a className="story-name" href={`#/u/${encodeURIComponent(group.profile.username)}`} onClick={onClose}>
          {group.profile.display_name}
        </a>
        <span className="story-time">{t.ago(story.created_at)} · <Icon name={story.audience === 'everyone' ? 'globe' : story.audience === 'close_friends' ? 'star' : 'friends'} size={13} label={story.audience === 'close_friends' ? t('closeFriends') : undefined} /></span>
        <button type="button" className="story-close" aria-label={t(manuallyPaused ? 'resumeStory' : 'pauseStory')}
          onClick={() => setManuallyPaused((value) => !value)}>
          <Icon name={manuallyPaused ? 'play' : 'pause'} size={20} />
        </button>
        <button ref={closeRef} type="button" className="story-close" aria-label={t('cancel')} onClick={onClose}><Icon name="close" size={22} /></button>
      </div>

      <div className="story-stage" style={story.image_url ? undefined : { background: story.bg }}>
        {story.image_url && <img src={story.image_url} alt="" />}
        {story.text_body && <p className={story.image_url ? 'story-caption' : 'story-text'}>{story.text_body}</p>}
        <button className="story-tap left" aria-label={t('back')} onClick={prev} />
        <button className="story-tap right" aria-label={t('next')} onClick={next} />
      </div>

      <div className="story-bottom">
        {mine ? (
          <div className="row between">
            <button className="btn small" onClick={showViewers}><Icon name="eye" size={16} /> {t('seenByCount')}</button>
            <button className="btn small danger" onClick={remove}>{t('delete')}</button>
          </div>
        ) : (
          <>
            {!reply && (
              <div className="story-reacts">
                {STORY_REACTIONS.map((e) => (
                  <button key={e} type="button" className={reacted[story.id] === e ? 'on' : ''} aria-pressed={reacted[story.id] === e} aria-label={t('reactWith', { e })} onClick={() => react(e)}><Emoji e={e} /></button>
                ))}
              </div>
            )}
            <form className="story-reply" onSubmit={sendReply}>
              <input
                placeholder={t('replyToStory', { name: group.profile.display_name.split(' ')[0] })}
                value={reply}
                onFocus={() => setReplyFocused(true)}
                onBlur={() => setReplyFocused(false)}
                onChange={(e) => setReply(e.target.value)}
                maxLength={500}
              />
              {reply.trim() && <button className="story-send" aria-label={t('send')}><Icon name="send" size={20} /></button>}
            </form>
            {(can('content.remove') || viewAs) && (
              <button type="button" className="link-btn story-staff" onClick={staffRemove}>{t('removeStoryStaff')}</button>
            )}
          </>
        )}
      </div>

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
  const cols = 'id, profile_id, image_url, text_body, bg, audience, created_at, expires_at, author:profiles!stories_profile_id_fkey(id, username, display_name, avatar_url)';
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
