import { joinNews, leavesHole } from '../lib/chatNews.js';
import { listTime } from '../lib/listTime.js';
import { viewAs } from '../lib/viewAs.js';
import { isSticker, rememberSticker, stickerRef, stickerShown, stickerSrc, stickerUrl } from '../lib/stickers.js';
import { EmojiAndStickers, StickerPreview } from './StickerPanel.jsx';
import { addPhotos, canForward } from '../lib/forward.js';
import { ownerRemove } from '../lib/ownerRemove.js';
import { usePinnedMessages } from '../lib/pins.js';
import { nextPin } from '../lib/pinWords.js';
import { PinnedBar, PinnedList } from './Pins.jsx';
import { GroupLinkRow } from './JoinChat.jsx';
import { GroupInvited } from './GroupInvites.jsx';
import { DeclinedBar, DeclinedList, RequestBar, RequestCard, WaitingBar, declinedToast } from './Requests.jsx';
import { PhotoCrop } from './PhotoCrop.jsx';
import { EditPhotoButton } from './PhotoEdit.jsx';
import { parseNoteReply } from '../lib/notes.js';
import { createPortal } from 'react-dom';
import { Fragment, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, Suspense } from 'react';
import { supabase } from '../supabase.js';
import { onLiveMember, useApp } from '../lib/live.js';
import { canEdit, lastEditable } from '../lib/editMessage.js';
import { withReadMark, withSeen } from '../lib/readMarks.js';
import { useT } from '../lib/i18n.jsx';
import { useDismiss } from '../lib/useDismiss.js';
import { chatInboxRows, withLast } from '../lib/chatInbox.js';
import { StreakDays, useStreaks } from '../lib/friendStreaks.jsx';
import { lastSeenText } from '../lib/lastSeen.js';
import ChatSkeleton from './ChatSkeleton.jsx';
import { pastedPictures } from '../lib/pasted.js';
import { uploadPhoto, loadMyChats } from '../lib/util.js';
import { Avatar, NameBadges, PersonName, LoadFailed, StillPictures } from './Bits.jsx';
import ActiveStrip from './ActiveStrip.jsx';
import { QuietLine } from './MyStatus.jsx';
import { ask, showError, toast, toastAction } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';
import { MentionList } from './Mentions.jsx';
import { fitting, latelyFirst, typingName, withoutName } from '../lib/mentioning.js';
import { PhotoViewer } from './PhotoViewer.jsx';
import { ChatVideo } from './Video.jsx';
import { tapOrTwice } from '../lib/doubleTap.js';
import { videoBody } from '../lib/videos.js';
import { files } from '../lib/files.js';
import { useAttachment } from '../lib/attachment.js';
import { reactionsAsked } from '../lib/reactionsAsked.js';
import { ChatMenu } from './ChatBits.jsx';
import { MicButton, VoiceBar, VoicePlayer } from './Voice.jsx';
import { useVoiceRecorder } from '../lib/voiceRecorder.js';
import { voiceAfter } from '../lib/voiceWave.js';
import { isNewVoice, keepVoice, renameVoice, setNextVoice, stopVoice } from '../lib/voicePlayback.js';
import { isMuted, uploadVoice } from '../lib/chatActions.js';
import { reactionEmoji, reactionLabel } from '../lib/posts.js';
import { useReactionSet, useUsual, toKind } from '../lib/reactions.js';
import { timeLeft, timerNews } from '../lib/disappearing.js';
import { POLL_MARK, tapped, withVote } from '../lib/chatPolls.js';
import { ChatCoins, CoinCard } from './Coins.jsx';
import { ChatPollCard, PollMaker, PollVotes } from './ChatPoll.jsx';
import { forMessages, settle, withMine, withPending } from '../lib/chatReactions.js';
import { lazyPage } from '../lib/lazyPage.js';
import { rememberShape, shapeOf } from '../lib/photoShapes.js';
import { dotsFollow, typingWords } from '../lib/typing.js';
import { porchPlace, sharedProfileName } from '../lib/porchLinks.js';
import { SharedProfileCard } from './SharedProfile.jsx';
import { GroupCard } from './GroupCard.jsx';
import { sharedGroup } from '../lib/groupCard.js';
import { wearsBubble } from '../lib/bubbleEnds.js';
import { SendPostSheet, SharedPostCard, sharedPostId } from './SendPost.jsx';
import { MessageInfo } from './MessageInfo.jsx';
import { hasInfo } from '../lib/messageInfo.js';
import { PickBar, PickOver, tooManyPicked } from './PickBar.jsx';
import { canPick, pickedWords, tapPick } from '../lib/pickMessages.js';
import { StoryPicture, StoryViewer, storyFromReply, SUPER_HEART } from './Stories.jsx';
import { LinkCard } from './LinkCard.jsx';
import { isOnlyLink, shortLink } from '../lib/linkPreview.js';
import { CHAT_JUMP_MAX, CHAT_SEARCH_LIMIT, chatSearchPattern, liveMatches, searchSnippet } from '../lib/chatSearch.js';
import { QUICK_DEFAULT, THEMES, bigEmoji, messageActionTop, themeVars } from '../lib/chatStyle.js';
import { useShopTheme, useWorn } from '../lib/looks.js';
import { bubbleOf } from '../lib/bubbles.js';
import { draftLine, draftOf, keepDraft } from '../lib/drafts.js';
import { storyOver } from '../lib/storyRefs.js';
import { newHere } from '../lib/newMessages.js';
import WornBubble from './WornBubble.jsx';
import { CallButton, CallLine } from './Call.jsx';
import { callsWork, startCall } from '../lib/calls.js';
import { PersonCard } from './PersonCard.jsx';
import { leaveWords } from '../lib/groupPowers.js';
import { ShopItemSheet } from './CoinShop.jsx';
import { loadShop as fetchShop } from '../lib/shop.js';
import { sameSiteHash, tokenize } from '../lib/richText.js';
import { mentionName, plainNames, useMentionNames } from '../lib/mentionNames.js';
import { Emoji, emojify } from '../lib/emoji.jsx';

const EmojiPicker = lazyPage(() => import('./EmojiPicker.jsx'), 'EmojiPicker'); // all the emoji: only when opened

// Game invitations from the Android app end with [game:<id>] (update 072): games are in the app only.
const withoutGameCode = (body, t) => typeof body === 'string' && /\[game:[0-9a-f-]{36}\]\s*$/.test(body)
  ? body.replace(/\s*\[game:[0-9a-f-]{36}\]\s*$/, ' ' + t('playInApp'))
  : body;

const timerWords = (news, mine, t) => t(news.after ? 'disappearingOn' : 'disappearingOffBy', { name: mine ? t('youWord') : news.who });

/** The line when somebody turns the timer on or off. */
function TimerEvent({ news, mine }) {
  const t = useT();
  return (
    <div className="timer-event">
      <Icon name="timer" size={20} />
      <strong>{timerWords(news, mine, t)}</strong>
      <span>{news.after ? t('disappearingHow', { time: news.after }) : t('disappearingStay')}</span>
    </div>
  );
}

/** Under the last of someone's messages: how long it still has. */
function TimeLeft({ until }) {
  const t = useT();
  const [now, setNow] = useState(() => Date.now());
  const left = until - now;
  useEffect(() => {
    if (left <= 0) return undefined;
    const timer = setTimeout(() => setNow(Date.now()), left < 60_000 ? 1000 : 20_000);
    return () => clearTimeout(timer);
  }, [left]);
  return left > 0 ? <span className="msg-left" title={t('disappearingMessage')}><Icon name="timer" size={11} /> {timeLeft(left)}</span> : null;
}

// The newest message of a chat, in the list.
const rowWords = (c, t) => c.last_kind === 'temporary' ? t('disappearingMessage') : c.last_gif && !c.last_body ? t('gifSent') : c.last_has_audio ? t('voiceMessage') : c.last_sticker && !c.last_body ? t('sticker') : c.last_has_image && !c.last_body ? t('photo') : (sharedPostId(c.last_body) ? t('sharedAPost') : sharedProfileName(c.last_body) ? t('sharedAProfile') : sharedGroup(c.last_body) ? t('gc_link') : parseNoteReply(c.last_body)?.reply || withoutGameCode(c.last_body, t) || '');

const PROFILE_FIELDS = 'id, username, display_name, avatar_url, is_bot, verified';
const PAGE = 60;

// "Typing…" signals. Everyone in a chat must join the SAME channel name to
// hear each other, so there is one shared channel per chat, kept open for
// the visit (closing and reopening the same name quickly can fail).
const typingChannels = new Map();
function typingChannel(chatId) {
  if (!typingChannels.has(chatId)) {
    const listeners = new Set();
    const entry = { listeners, joined: false, told: 0 };
    const channel = supabase.channel(`typing:${chatId}`, { config: { broadcast: { self: false } } });
    channel.on('broadcast', { event: 'typing' }, ({ payload }) => listeners.forEach((fn) => fn(payload)));
    channel.on('broadcast', { event: 'stopped' }, ({ payload }) => listeners.forEach((fn) => fn(payload, 'stopped')));
    // "Seen" the same short way: "read up to message 123", straight to whoever has the chat open
    channel.on('broadcast', { event: 'seen' }, ({ payload }) => listeners.forEach((fn) => fn(payload, 'seen')));
    channel.subscribe((status) => { entry.joined = status === 'SUBSCRIBED'; if (entry.joined) listeners.forEach((fn) => fn(null, 'joined')); });
    typingChannels.set(chatId, Object.assign(entry, { channel }));
  }
  return typingChannels.get(chatId);
}

// ---------------------------------------------------------------- chat list

// Chats seen lately, kept in memory (this tab only) so going back to one shows it at
// once and only asks the server for what is new, instead of loading it all again.
const chatMemory = new Map(); // "profile:chat" -> { chat, members, messages, hasMore, reactions, at }
let listMemory = null; // { owner, chats }

function remember(key, value) {
  chatMemory.delete(key);
  chatMemory.set(key, value);
  if (chatMemory.size > 30) chatMemory.delete(chatMemory.keys().next().value); // the oldest goes
}

const INBOX_FILTERS = [['all', 'allWord'], ['unread', 'unreadChatsFilter'], ['groups', 'groupsTab']];

export function ChatList({ section }) {
  useMentionNames();
  const { chatVersion, me, updateChatUnread } = useApp();
  const t = useT();
  const inbox = section === 'requests' || section === 'ignored' ? section : 'main';
  const mainInbox = inbox === 'main';
  const ignoredInbox = inbox === 'ignored';
  const [filter, setFilter] = useState('all');
  const [menuOpen, setMenuOpen] = useState(false);
  const menuRef = useDismiss(menuOpen, useCallback(() => setMenuOpen(false), []));
  const [ignoredChats, setIgnoredChats] = useState(null);
  const streaks = useStreaks();
  const [chats, setChats] = useState(listMemory?.owner === me.id ? listMemory.chats : null);
  const [mode, setMode] = useState(null); // null | 'direct' | 'group'

  const [reload, setReload] = useState(0);
  const [failed, setFailed] = useState(null);
  useEffect(() => {
    let active = true;
    loadMyChats(reload ? `${me.id}:${chatVersion}:${reload}` : `${me.id}:${chatVersion}`).then(({ data, error }) => {
      if (!active) return;
      setFailed(error || null);
      if (error) return; // keep the chats already on screen
      setChats(data || []);
      listMemory = { owner: me.id, chats: data || [] };
    });
    // "Delivered": your messages reached this browser (quietly skipped before update 017)
    supabase.rpc('mark_delivered').then(() => {});
    return () => { active = false; };
  }, [chatVersion, reload, me.id]);

  // You're looking at the list: the red number goes, the chats stay unread. Not while the browser tab is hidden.
  useEffect(() => {
    if (!chats) return undefined;
    const look = () => updateChatUnread(chats, !document.hidden);
    look();
    document.addEventListener('visibilitychange', look);
    return () => document.removeEventListener('visibilitychange', look);
  }, [chats, updateChatUnread]);

  useEffect(() => {
    if (!ignoredInbox) return;
    let active = true;
    supabase.rpc('chat_inbox', { p_ignored: true }).then(({ data, error }) => {
      if (!active) return;
      setFailed(error || null);
      if (!error) setIgnoredChats(data || []);
    });
    return () => { active = false; };
  }, [chatVersion, reload, me.id, ignoredInbox]);

  const rows = chatInboxRows(ignoredInbox ? ignoredChats : chats, inbox, filter);
  const requestCount = chatInboxRows(chats, 'requests')?.length || 0;
  const unreadCount = chatInboxRows(chats, 'main', 'unread')?.length || 0;
  const titleKey = ignoredInbox ? 'ignoredChats' : mainInbox ? 'chats' : 'chatRequests';
  const emptyKey = ignoredInbox ? 'noIgnoredChats' : !mainInbox ? 'noMessageRequests'
    : filter === 'unread' ? 'noUnreadChats' : filter === 'groups' ? 'noGroupChats' : 'noChats';

  async function openDirect(person) {
    const { data, error } = await supabase.rpc('start_direct_chat', { p_other: person.id });
    if (error) return showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    window.location.hash = `#/c/${data}`;
  }

  return (
    <>
      <div className="row between chat-list-head">
        <div className="row tight">
          {!mainInbox && <a className="round-btn" href="#/chats" aria-label={t('chats')} title={t('back')}>
            <Icon name="back" size={20} />
          </a>}
          <h1 className="page-title">{t(titleKey)}</h1>
        </div>
        {mainInbox && <div className="row tight">
          <a className="round-btn" href="#/chats/calls" aria-label={t('calls')} title={t('calls')}><Icon name="call" size={20} /></a>
          <button className={`round-btn ${mode === 'group' ? 'on' : ''}`} aria-label={t('newGroup')} title={t('newGroup')} onClick={() => setMode(mode === 'group' ? null : 'group')}>
            <Icon name="people" size={21} />
          </button>
          <button className={`round-btn ${mode === 'direct' ? 'on' : ''}`} aria-label={t('newChat')} title={t('newChat')} onClick={() => setMode(mode === 'direct' ? null : 'direct')}>
            <Icon name="edit" size={20} />
          </button>
          <div className="menu-wrap inbox-options" ref={menuRef}>
            <button type="button" className="round-btn" aria-expanded={menuOpen}
              aria-label={t(requestCount ? 'chatInboxOptionsWithRequests' : 'chatInboxOptions')}
              onClick={() => setMenuOpen(!menuOpen)}>
              <Icon name="more" size={20} />
              {requestCount > 0 && <span className="inbox-request-dot" aria-hidden="true" />}
            </button>
            {menuOpen && <div className="menu">
              <a href="#/chats/requests" onClick={() => { setMenuOpen(false); setMode(null); }}>
                {t('chatRequests')}{requestCount > 0 && <span className="pill">{requestCount}</span>}
              </a>
              <a href="#/chats/ignored" onClick={() => { setMenuOpen(false); setMode(null); }}>{t('ignoredChats')}</a>
            </div>}
          </div>
        </div>}
      </div>

      {mainInbox && <>
        <QuietLine />
        <ActiveStrip />
        <div className="pill-tabs inbox-filters" role="group" aria-label={t('chatInboxFilters')}>
          {INBOX_FILTERS.map(([key, label]) => (
            <button type="button" key={key} className={filter === key ? 'on' : ''}
              aria-pressed={filter === key} onClick={() => setFilter(key)}>
              {t(label)}{key === 'unread' && unreadCount > 0 && ` (${unreadCount})`}
            </button>
          ))}
        </div>
      </>}

      {mainInbox && mode === 'direct' && (
        <div className="card">
          <PeoplePicker onPick={openDirect} withMe />
        </div>
      )}
      {mainInbox && mode === 'group' && <NewGroup onDone={() => setMode(null)} />}

      {!rows && failed && <LoadFailed error={failed} onRetry={() => { setFailed(null); setReload((n) => n + 1); }} />}
      {!rows && !failed && (
        <div className="card chat-list" aria-busy="true" aria-label={t('loading')}>
          {[70, 52, 64, 46, 58].map((w, i) => (
            <div key={i} className="skel-chat"><span className="skel skel-avatar" /><span className="skel-lines"><span className="skel skel-line" style={{ width: `${w}%` }} /><span className="skel skel-line short" /></span></div>
          ))}
        </div>
      )}
      {rows?.length === 0 && <p className="muted center empty">{t(emptyKey)}</p>}
      {inbox === 'requests' && rows?.map((c) => (
        <RequestCard key={c.id} c={c} meId={me.id} words={rowWords(c, t)} onAnswered={() => setReload((n) => n + 1)} />
      ))}
      {inbox === 'requests' && <DeclinedList version={`${chatVersion}:${reload}`} onAccepted={() => setReload((n) => n + 1)} />}
      {inbox !== 'requests' && rows?.length > 0 && (
        <div className="card chat-list">
          {rows.map((c) => {
            const title = c.kind === 'group' ? c.name : c.other_id === me.id ? t('nameYou', { name: c.other_name }) : c.other_nickname || c.other_name || t('deletedUser');
            const pic = c.kind === 'group'
              ? { id: null, display_name: c.name, avatar_url: c.avatar_url }
              : { id: c.other_id, display_name: c.other_name, avatar_url: c.other_avatar };
            const news = c.last_kind === 'system' && timerNews(c.last_body);
            const said = news ? timerWords(news, c.last_sender === me.id, t) : plainNames(rowWords(c, t), true);
            const preview = said && c.last_sender === me.id && c.last_kind !== 'system' ? `${t('youPrefix')}${said}`
              : said && c.last_sender_name ? `${c.last_sender_name.split(' ')[0]}: ${said}` : said;
            const unread = Number(c.unread) > 0;
            const muted = isMuted(c.muted_until);
            const draft = draftLine(me.id, c.id);
            return (
              <a key={c.id} className={`chat-row ${unread ? 'unread' : ''} ${muted ? 'muted' : ''}`} href={`#/c/${c.id}`}>
                <StoryPicture profile={pic} size={56} />
                <div className="grow">
                  <div className="chat-top">
                  <strong className="ellipsis chat-title">
                    {title} {c.kind === 'direct' && <NameBadges profile={{ is_bot: c.other_is_bot, verified: c.other_verified }} />}
                  </strong>
                  <StreakDays streak={streaks[c.id]} />
                  {muted && <Icon name="bellOff" size={14} className="muted" label={t('mutedChat')} />}
                  {c.last_message_at && <span className="chat-when">{listTime(c.last_message_at)}</span>}
                  </div>
                  <div className="chat-preview">
                    <span className="ellipsis">{draft ? <><b className="draft-sign">{t('draftSign')}</b> {plainNames(draft, true)}</> : c.last_kind === 'temporary' && <Icon name="timer" size={14} className="timer-sign" />}{!draft && (preview || (c.kind === 'group' ? t('membersCount', { n: Number(c.member_count) }) : ''))}</span>
                    <span className="chat-end">
                      {unread ? <span className={`unread-dot ${muted ? 'quiet' : ''}`} aria-label={t('unreadCount', { n: Number(c.unread) })} />
                        : c.last_seen && <span className="chat-seen" role="img" aria-label={t('seen')} title={t('seen')}><Avatar profile={{ ...pic, id: null }} size={16} /></span>}
                    </span>
                  </div>
                </div>
                <ChatMenu
                  chatId={c.id}
                  meId={me.id}
                  unread={unread}
                  mutedUntil={c.muted_until}
                  ignored={c.request_state === 'open' ? ignoredInbox : undefined}
                  onChanged={() => setReload((n) => n + 1)}
                  onDeleted={() => setReload((n) => n + 1)}
                />
              </a>
            );
          })}
        </div>
      )}
    </>
  );
}

// Search for people (and bots) to chat with or add to a group.
function PeoplePicker({ onPick, exclude = [], multi = false, picked = [], withMe = false }) {
  const { me } = useApp();
  const t = useT();
  const [query, setQuery] = useState('');
  const [results, setResults] = useState([]);

  useEffect(() => {
    let alive = true;
    const q = query.trim().toLowerCase().replace(/[%,()]/g, '');
    const run = async () => {
      let req = supabase.from('profiles').select(PROFILE_FIELDS).neq('id', me.id).order('display_name').limit(20);
      if (q) req = req.or(`username.ilike.%${q}%,display_name.ilike.%${q}%`);
      const { data } = await req;
      if (alive) setResults(data || []);
    };
    const timer = setTimeout(run, 250);
    return () => {
      alive = false;
      clearTimeout(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [query, me.id]);

  return (
    <div className="picker">
      <input autoFocus placeholder={t('searchPeople')} value={query} onChange={(e) => setQuery(e.target.value)} />
      <div className="picker-list">
        {withMe && !query.trim() && (
          <button type="button" className="picker-row" onClick={() => onPick(me)}>
            <Avatar profile={me} size={32} />
            <span className="grow">{t('nameYou', { name: me.display_name })} <span className="muted small">{t('messageYourself')}</span></span>
          </button>
        )}
        {results.filter((p) => !exclude.includes(p.id)).map((p) => {
          const on = picked.includes(p.id);
          return (
            <button key={p.id} type="button" className={`picker-row ${on ? 'on' : ''}`} onClick={() => onPick(p)}>
              <Avatar profile={p} size={32} />
              <span className="grow">
                {p.display_name} <NameBadges profile={p} /> <span className="muted small">@{p.username}</span>
              </span>
              {multi && <Icon name={on ? 'check' : 'plus'} size={18} />}
            </button>
          );
        })}
        {results.length === 0 && <p className="muted small">{t('noMatch')}</p>}
      </div>
    </div>
  );
}

function NewGroup({ onDone }) {
  const t = useT();
  const [name, setName] = useState('');
  const [members, setMembers] = useState([]);
  const [busy, setBusy] = useState(false);

  const toggle = (p) =>
    setMembers((m) => (m.some((x) => x.id === p.id) ? m.filter((x) => x.id !== p.id) : [...m, p]));

  async function create(e) {
    e.preventDefault();
    setBusy(true);
    const { data, error } = await supabase.rpc('create_group', { p_name: name, p_members: members.map((m) => m.id) });
    setBusy(false);
    if (error) return showError(error);
    onDone();
    window.location.hash = `#/c/${data}`;
  }

  return (
    <form className="card form" onSubmit={create}>
      <label>
        {t('groupName')}
        <input value={name} onChange={(e) => setName(e.target.value)} required maxLength={60} />
      </label>
      {members.length > 0 && (
        <p className="small">
          {t('adding')}: {members.map((m) => m.display_name).join(', ')}
        </p>
      )}
      <PeoplePicker multi picked={members.map((m) => m.id)} onPick={toggle} />
      <p className="small muted">{t('groupAddHint')}</p>
      <button className="btn primary" disabled={busy || !name.trim()}>{t('createGroup')}</button>
    </form>
  );
}

// ---------------------------------------------------------------- one chat

// The chat's row, with its theme and quick reaction (an older database without them still works).
const chatTimerLabels = [[0, 'disappearingOff'], [3600, 'disappearingHour'], [86400, 'disappearingDay'],
  [604800, 'disappearingWeek'], [7776000, 'disappearingQuarter']];
const messageExpired = (m, now = Date.now()) => m?.expires_at && Date.parse(m.expires_at) <= now;

async function loadChatRow(chatId) {
  const base = 'id, kind, name, avatar_url, direct_key';
  const style = `${base}, theme, quick_emoji`;
  const select = (cols) => supabase.from('chats').select(cols).eq('id', chatId).maybeSingle();
  let { data, error } = await select(`${style}, disappearing_seconds, add_approval`);
  if (error?.code === '42703') ({ data, error } = await select(`${style}, disappearing_seconds`));
  if (error?.code === '42703') ({ data, error } = await select(style));
  if (error?.code === '42703') ({ data, error } = await select(base));
  return { data, error };
}

// Moving profile pictures stay still inside a conversation: many small ones moving at once is a distraction.
export function ChatView(props) {
  return <StillPictures.Provider value><OneChat {...props} /></StillPictures.Provider>;
}

function OneChat({ chatId }) {
  const { me, staff, chatVersion, banned, ban, limited, statusOf } = useApp();
  useMentionNames();
  const t = useT();
  const memKey = `${me.id}:${chatId}`;
  const [mem] = useState(() => chatMemory.get(memKey)); // this chat as you left it, if lately
  const [chat, setChat] = useState(mem ? mem.chat : undefined);
  const shopTheme = useShopTheme(chat?.theme, !THEMES.some((x) => x.key === (chat?.theme || null)));
  const [members, setMembers] = useState(mem?.members || []);
  const [messages, setMessages] = useState(mem?.messages || []);
  const [hasMore, setHasMore] = useState(mem?.hasMore || false);
  const [ready, setReady] = useState(Boolean(mem)); // the messages are here: until then, never "No messages yet"
  const [failed, setFailed] = useState(null);
  const [retry, setRetry] = useState(0);
  const [replyTo, setReplyTo] = useState(null);
  const [editing, setEditing] = useState(null);
  const typeAgain = useRef(false); // after an edit the cursor goes back to the box
  function editLast() {
    const m = lastEditable(messages, me.id);
    if (!m || messageExpired(m)) return false;
    setReplyTo(null);
    setEditing(m);
    document.querySelector(`[data-mid="${m.id}"]`)?.scrollIntoView({ block: 'nearest' });
    return true;
  }
  const [forwarding, setForwarding] = useState(null); // messages being forwarded to other chats
  const [pickIds, setPickIds] = useState(null); // several messages at once: their ids, or null
  const [infoFor, setInfoFor] = useState(null); // "Message info": its id
  const stopPicking = useCallback(() => setPickIds(null), []);
  useEffect(() => setPickIds(null), [chatId]);
  const [searching, setSearching] = useState(false); // the search bar under the chat's title
  const [flash, setFlash] = useState(null); // the message a search result jumped to, lit up for a moment
  const [typing, setTyping] = useState({});
  const [soon, setSoon] = useState([]);   // "Sam added Nadia", until the real line is here
  const [heard, setHeard] = useState({}); // "seen" just heard, straight from the others
  const [joined, setJoined] = useState(0);
  const [showInfo, setShowInfo] = useState(false);

  const [formerMembers, setFormerMembers] = useState({});
  const memberById = useMemo(
    () => ({ ...formerMembers, ...Object.fromEntries(members.map((m) => [m.profile.id, m])) }),
    [members, formerMembers],
  );
  const byId = useMemo(() => Object.fromEntries(messages.map((m) => [m.id, m])), [messages]);
  // who wrote last: first in the list when writing "@"
  const lately = useMemo(() => [...new Set(messages.slice(-80).reverse().map((m) => m.sender_id).filter(Boolean))], [messages]);
  // Replies to messages older than what's loaded: fetch those few so the quote still shows.
  const [extraQuotes, setExtraQuotes] = useState({});
  useEffect(() => {
    const missing = [...new Set(messages.map((m) => m.reply_to).filter((id) => id > 0 && !byId[id] && !extraQuotes[id]))].slice(0, 50);
    if (!missing.length) return;
    supabase.from('messages').select('*').eq('chat_id', chatId).in('id', missing)
      .then(({ data }) => { if (data?.length) setExtraQuotes((x) => ({ ...x, ...Object.fromEntries(data.map((m) => [m.id, m])) })); });
  }, [messages, byId, chatId]); // eslint-disable-line react-hooks/exhaustive-deps
  const mine = memberById[me.id];
  const pins = usePinnedMessages(chatId, me.id);
  const pinIds = useMemo(() => new Set(pins.list.map((m) => m.id)), [pins.list]);
  const [showingPin, setShowingPin] = useState(null); // the pin in the bar
  const [pinsOpen, setPinsOpen] = useState(false);
  const canPin = mine && members.every(m => m.request_state === 'open') &&
    (chat?.kind === 'direct' || mine.role === 'admin');
  const others = members.filter((m) => m.profile.id !== me.id);

  // Messages from people who have left the group still show their name.
  const missingIds = [...new Set(messages.map((m) => m.sender_id))]
    .filter((id) => id && !members.some((m) => m.profile.id === id) && !formerMembers[id])
    .sort()
    .join(',');
  useEffect(() => {
    if (!missingIds || members.length === 0) return;
    supabase
      .from('profiles')
      .select(PROFILE_FIELDS)
      .in('id', missingIds.split(','))
      .then(({ data }) => {
        const add = {};
        for (const p of data || []) add[p.id] = { profile: p, role: 'former', last_read_id: 0 };
        setFormerMembers((f) => ({ ...f, ...add }));
      });
  }, [missingIds, members.length]);
  const other = chat?.kind === 'direct' ? others[0]?.profile : null;
  const streaks = useStreaks();

  // What was read before this chat was opened (loadMembers' first answer): the line above the new messages stays until you leave.
  const [since, setSince] = useState(null);
  const sawLine = useCallback(() => setSince((s) => ({ ...s, seen: true })), []);
  const loadMembers = useCallback(async () => {
    const base = `role, last_read_id, profile:profiles(${PROFILE_FIELDS})`;
    let { data, error } = await supabase.from('chat_members').select(`${base}, nickname, muted_until, cleared_id, last_delivered_id, request_state, creator`).eq('chat_id', chatId);
    // before update 017 (no "last_delivered_id"), then before 005
    if (error) ({ data, error } = await supabase.from('chat_members').select(`${base}, nickname, muted_until, cleared_id`).eq('chat_id', chatId));
    if (error) ({ data } = await supabase.from('chat_members').select(base).eq('chat_id', chatId));
    // A nickname replaces the shown name everywhere in this chat.
    setMembers(
      (data || [])
        .filter((m) => m.profile)
        .map((m) => ({ ...m, profile: { ...m.profile, real_name: m.profile.display_name, display_name: m.nickname || m.profile.display_name } })),
    );
    return data || [];
  }, [chatId]);

  // Phone keyboards cover the page without shrinking it: size the chat to the part
  // still visible, so the message box sits right above the keyboard.
  useEffect(() => {
    const vv = window.visualViewport;
    if (!vv) return;
    const root = document.documentElement;
    const fit = () => {
      root.style.setProperty('--chat-h', `${Math.round(vv.height)}px`);
      // the browser may have scrolled the whole page to show the box: undo that
      if (vv.height < window.innerHeight) window.scrollTo(0, 0);
    };
    fit();
    vv.addEventListener('resize', fit);
    return () => {
      vv.removeEventListener('resize', fit);
      root.style.removeProperty('--chat-h');
    };
  }, []);
  // Stay at the newest message, like Messenger: while you are at the bottom, anything that
  // changes size (new messages, someone typing, photos loading, reactions, the keyboard,
  // the message box growing) keeps you there. Scroll up to read and it leaves you alone.
  const boxRef = useRef(null);
  const innerRef = useRef(null);
  const atBottom = useRef(true);
  const lastTop = useRef(0);
  const [away, setAway] = useState(false); // scrolled up: show the "newest" button
  const toBottom = useCallback(() => {
    const b = boxRef.current;
    if (b) b.scrollTop = b.scrollHeight;
  }, []);
  const onScroll = useCallback(() => {
    const b = boxRef.current;
    if (!b) return;
    const movedUp = b.scrollTop < lastTop.current - 1;
    lastTop.current = b.scrollTop;
    // A link card or photo that grew just now also leaves a gap below: only moving up means you left.
    if (b.scrollHeight - b.scrollTop - b.clientHeight < 60) atBottom.current = true;
    else if (movedUp) atBottom.current = false;
    setAway(!atBottom.current);
  }, []);
  // Your own message, or the "newest" button: back to the bottom.
  const goBottom = useCallback(() => { atBottom.current = true; setAway(false); toBottom(); }, [toBottom]);
  const watching = useRef(null); // { box, inner, ro }
  useLayoutEffect(() => {
    const b = boxRef.current;
    const inner = innerRef.current;
    const w = watching.current;
    if (w && w.box === b && w.inner === inner) return; // already watching these
    w?.ro.disconnect();
    watching.current = null;
    if (!b || !inner || typeof ResizeObserver === 'undefined') return;
    const ro = new ResizeObserver(() => { if (atBottom.current) toBottom(); });
    ro.observe(b);
    ro.observe(inner);
    watching.current = { box: b, inner, ro };
    if (atBottom.current) toBottom(); // the chat just appeared: open at the newest message
  });
  useEffect(() => () => watching.current?.ro.disconnect(), []);
  // Loading earlier messages: what you were reading stays where it was.
  const keepFromBottom = useRef(null);
  useLayoutEffect(() => {
    const b = boxRef.current;
    if (b && keepFromBottom.current != null) {
      b.scrollTop = b.scrollHeight - keepFromBottom.current;
      keepFromBottom.current = null;
    }
  });

  // First load: chat, members and the newest messages. Back in a chat you saw in the last
  // few minutes: only what came in since, and who has read what.
  useEffect(() => {
    let active = true;
    (async () => {
      // Paint from memory, then reconcile edits, removals and membership as well as inserts.
      // The three asks go together, and the chat shows once all are here: no nameless, empty chat first.
      const [row, people, got] = await Promise.all([
        loadChatRow(chatId),
        loadMembers(),
        supabase.from('messages').select('*').eq('chat_id', chatId).order('id', { ascending: false }).limit(PAGE),
      ]);
      if (!active) return;
      const error = row.error || got.error;
      setFailed(error || null);
      if (error) return; // no internet: keep what is on screen
      const newestFirst = got.data || [];
      setSince((s) => s || { readTo: people.find((m) => m.profile?.id === me.id)?.last_read_id || 0, newest: newestFirst[0]?.id || 0, seen: false });
      // one that arrived live while these were on their way stays
      setMessages((list) => [...[...newestFirst].reverse(), ...list.filter((m) => m.id > (newestFirst[0]?.id || 0))]);
      setHasMore(newestFirst.length === PAGE);
      setChat(row.data || null);
      setReady(true);
    })();
    return () => { active = false; };
  }, [chatId, loadMembers, retry, me.id]);

  // Reactions on the messages on screen; reloaded when someone reacts.
  useEffect(() => {
    const timed = [...messages, replyTo, editing].filter((m) => m?.expires_at);
    if (!timed.length) return;
    let timeout;
    function checkExpiry() {
      clearTimeout(timeout);
      const now = Date.now();
      if (messages.some((m) => messageExpired(m, now))) {
        setMessages((list) => list.filter((m) => !messageExpired(m, now)));
      }
      if (messageExpired(replyTo, now)) setReplyTo((current) => messageExpired(current, now) ? null : current);
      if (messageExpired(editing, now)) setEditing((current) => messageExpired(current, now) ? null : current);
      const next = timed.reduce((earliest, m) => {
        const expiry = Date.parse(m.expires_at);
        return expiry > now ? Math.min(earliest, expiry) : earliest;
      }, Infinity);
      if (Number.isFinite(next)) timeout = setTimeout(checkExpiry, Math.min(next - now, 2147483647));
    }
    checkExpiry();
    document.addEventListener('visibilitychange', checkExpiry);
    return () => { clearTimeout(timeout); document.removeEventListener('visibilitychange', checkExpiry); };
  }, [messages, replyTo, editing]);

  const [savedReactions, setSavedReactions] = useState(mem?.reactions || {});
  const [pendingReactions, setPendingReactions] = useState({}); // tapped, not saved yet
  const reactions = useMemo(() => withPending(savedReactions, pendingReactions, me.id), [savedReactions, pendingReactions, me.id]);
  const reactSaves = useRef({ count: 0, last: Promise.resolve() });
  // Remember this chat as it is now (live updates included) for coming back to it.
  useEffect(() => {
    if (!chat || !ready) return;
    remember(memKey, { chat, members, messages: messages.filter((m) => m.id > 0 && !m.sending && !m.failed && !m.expires_at), hasMore, reactions, at: Date.now() });
  }, [memKey, chat, ready, members, messages, hasMore, reactions]);
  useEffect(() => () => { const e = chatMemory.get(memKey); if (e) e.at = Date.now(); }, [memKey]);
  const [reactTick, setReactTick] = useState(0);
  const msgIdsKey = messages.map((m) => m.id).join(',');
  const [reactsAsked] = useState(reactionsAsked);
  const latest = useRef(messages);
  latest.current = messages;
  useEffect(() => {
    const recent = latest.current.filter((m) => m.id > 0).slice(-200);
    const ids = recent.map((m) => m.id);
    if (ids.length === 0 || reactsAsked.covers(reactTick, recent)) return;
    let alive = true;
    const saves = reactSaves.current.count;
    supabase.from('message_reactions').select('message_id, profile_id, emoji').in('message_id', ids)
      .then(({ data, error }) => {
        // (before database update 006: no reactions yet)
        // Asked before your last reaction was saved: out of date, and a newer answer is coming.
        if (!alive || error || saves !== reactSaves.current.count) return;
        const map = {};
        for (const r of data || []) (map[r.message_id] ||= []).push(r);
        setSavedReactions(map);
        reactsAsked.done(reactTick, ids);
      });
    return () => { alive = false; };
  }, [msgIdsKey, reactTick, reactsAsked]);
  // Back in this tab: ask once, in case a reaction was missed while away.
  useEffect(() => {
    const back = () => { if (!document.hidden) setReactTick((n) => n + 1); };
    document.addEventListener('visibilitychange', back);
    return () => document.removeEventListener('visibilitychange', back);
  }, []);
  useEffect(() => {
    const channel = supabase
      .channel(`reacts-${chatId}-${Math.random().toString(36).slice(2)}`)
      // Only this chat's reactions (migration 051 gives each reaction its chat).
      .on('postgres_changes', { event: '*', schema: 'public', table: 'message_reactions', filter: `chat_id=eq.${chatId}` }, () => setReactTick((n) => n + 1))
      .subscribe();
    return () => { supabase.removeChannel(channel); };
  }, [chatId]);

  async function react(m, emoji) {
    if (!(m.id > 0)) return; // still sending
    const mineNow = (reactions[m.id] || []).find((r) => r.profile_id === me.id);
    const next = mineNow?.emoji === emoji ? null : emoji;
    // Show it straight away; it goes back to what is saved if the database says no.
    const tap = { emoji: next };
    setPendingReactions((p) => ({ ...p, [m.id]: tap }));
    // One at a time, so quick taps are saved in the order you made them.
    const save = reactSaves.current.last.then(() => saveReaction(m.id, next)).catch((e) => e);
    reactSaves.current.last = save;
    const error = await save;
    if (!error) {
      reactSaves.current.count += 1;
      setSavedReactions((map) => withMine(map, m.id, me.id, next));
      setReactTick((n) => n + 1);
    }
    setPendingReactions((p) => settle(p, m.id, tap));
    if (error) showError(error);
  }

  // Gives back the error, if any.
  async function saveReaction(messageId, emoji) {
    const mine = { message_id: messageId, profile_id: me.id };
    if (!emoji) return (await supabase.from('message_reactions').delete().match(mine)).error;
    // Not an upsert: people may only change the emoji, and an upsert asks to rewrite every
    // column, so the database refused it. Change yours if there is one, otherwise add it.
    const res = await supabase.from('message_reactions').update({ emoji }).match(mine).select('message_id');
    if (res.error || res.data?.length) return res.error;
    return (await supabase.from('message_reactions').insert({ ...mine, emoji })).error;
  }

  // Who has read what comes with the live update itself: nothing to ask. Only when somebody joins, leaves
  // or changes something here (a nickname, mute, role), or you come back to this tab, the members load again.
  const membersNow = useRef(members);
  membersNow.current = members;
  useEffect(() => {
    let timer;
    const again = () => { clearTimeout(timer); timer = setTimeout(loadMembers, 250); };
    const stop = onLiveMember((payload) => {
      const row = payload.eventType === 'DELETE' ? payload.old : payload.new;
      if (row?.chat_id && row.chat_id !== chatId) return;
      const next = payload.eventType === 'UPDATE' && withReadMark(membersNow.current, row);
      if (next) setMembers((list) => withReadMark(list, row) || list);
      else again();
    });
    const onVisible = () => { if (!document.hidden) again(); };
    document.addEventListener('visibilitychange', onVisible);
    return () => { clearTimeout(timer); stop(); document.removeEventListener('visibilitychange', onVisible); };
  }, [chatId, loadMembers]);
  const membersAt = useRef(chatVersion); // (the owner's view has no live updates: it asks again now and then)
  useEffect(() => {
    if (!viewAs || membersAt.current === chatVersion) return;
    membersAt.current = chatVersion;
    loadMembers();
  }, [chatVersion, loadMembers]);

  // Live: someone else typing.
  useEffect(() => {
    const tc = typingChannel(chatId);
    const onTyping = (payload, what) => {
      if (what === 'joined') return setJoined((n) => n + 1);
      if (!payload?.id || payload.id === me.id) return;
      if (what === 'seen') {
        if (Number(payload.m) > 0) setHeard((h) => ({ ...h, [payload.id]: { upTo: Number(payload.m), at: Date.now() } }));
        return;
      }
      if (what === 'stopped') return setTyping((tp) => Object.fromEntries(Object.entries(tp).filter(([id]) => id !== payload.id)));
      setTyping((tp) => ({ ...tp, [payload.id]: Date.now() }));
    };
    tc.listeners.add(onTyping);
    const sweep = setInterval(() => {
      setTyping((tp) => Object.fromEntries(Object.entries(tp).filter(([, at]) => Date.now() - at < 4000)));
    }, 1500);
    return () => {
      tc.listeners.delete(onTyping);
      clearInterval(sweep);
    };
  }, [chatId, me.id]);

  // Seen, at once: the newest message is on this screen, so whoever wrote it hears so straight away (not while you
  // haven't accepted their request). It is saved in the database as before, further down.
  const newestHere = messages[messages.length - 1];
  const iAmIn = mine && !['pending', 'declined'].includes(mine.request_state);
  useEffect(() => {
    const tell = () => {
      const tc = typingChannel(chatId);
      if (viewAs || !iAmIn || !newestHere || document.hidden || newestHere.sender_id === me.id || !tc.joined || newestHere.id <= tc.told) return;
      tc.told = newestHere.id;
      tc.channel.send({ type: 'broadcast', event: 'seen', payload: { id: me.id, m: newestHere.id } });
    };
    tell();
    document.addEventListener('visibilitychange', tell);
    return () => document.removeEventListener('visibilitychange', tell);
  }, [chatId, me.id, iAmIn, newestHere?.id, joined]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    setMembers((list) => withSeen(list, heard, newestHere?.id || 0));
  }, [heard, newestHere?.id]);

  // Live: new and edited messages.
  const newestRef = useRef(0);
  useEffect(() => { newestRef.current = messages.reduce((n, m) => Math.max(n, m.id), 0); }, [messages]);
  useEffect(() => {
    let closed = false;
    async function refreshChat() {
      const { data: row } = await loadChatRow(chatId);
      if (row && !closed) setChat((current) => current?.id === chatId ? { ...current, ...row } : current);
    }
    function refreshVisibleChat() {
      if (!document.hidden) refreshChat();
    }
    // The connection was away (a sleeping tab, no internet): ask for what came in meanwhile, the newest first.
    let joinedBefore = false;
    let awayFrom = null; // the newest message when it went away: your own, sent meanwhile, doesn't count
    async function catchUp() {
      const upTo = awayFrom ?? newestRef.current;
      awayFrom = null;
      const { data } = await supabase.from('messages').select('*').eq('chat_id', chatId).gt('id', upTo).order('id', { ascending: false }).limit(PAGE);
      if (closed || !data?.length) return;
      const block = data.reverse();
      setMessages((list) => joinNews(list, block, PAGE, upTo));
      if (leavesHole(block, PAGE, upTo)) setHasMore(true);
    }
    const channel = supabase
      .channel(`chat-${chatId}-${Math.random().toString(36).slice(2)}`)
      .on('postgres_changes', { event: '*', schema: 'public', table: 'messages', filter: `chat_id=eq.${chatId}` }, (p) => {
        if (!p.new?.id) return;
        if (p.new.kind === 'system' && p.eventType === 'INSERT') refreshChat();
        setMessages((list) => {
          const i = list.findIndex((m) => m.id === p.new.id);
          if (i >= 0) return list.map((m) => (m.id === p.new.id ? p.new : m));
          return [...list, p.new].sort((a, b) => a.id - b.id);
        });
        setTyping((tp) => {
          const c = { ...tp };
          delete c[p.new.sender_id];
          return c;
        });
      })
      .subscribe((status) => {
        if (status !== 'SUBSCRIBED') { awayFrom ??= newestRef.current; return; }
        refreshChat();
        if (joinedBefore) catchUp();
        joinedBefore = true;
      });
    document.addEventListener('visibilitychange', refreshVisibleChat);
    return () => {
      closed = true;
      document.removeEventListener('visibilitychange', refreshVisibleChat);
      supabase.removeChannel(channel);
    };
  }, [chatId]);

  // Mark everything on screen as seen, and keep the view at the bottom.
  const newest = messages.length ? messages[messages.length - 1].id : 0;
  useEffect(() => {
    if (!newest || !mine || document.hidden) return;
    if (newest > (mine.last_read_id || 0)) {
      supabase
        .from('chat_members')
        .update({ last_read_id: newest })
        .match({ chat_id: chatId, profile_id: me.id })
        .then(() => {});
    }
  }, [newest, mine, chatId, me.id]);

  // The chats list you go back to already knows this message, and that you've read it.
  useEffect(() => {
    const last = messages[messages.length - 1];
    if (ready && last && listMemory?.owner === me.id && !viewAs) listMemory = { ...listMemory, chats: withLast(listMemory.chats, last, me.id) };
  }, [ready, messages, me.id]);

  // Coming back to the app marks what's on screen as seen.
  useEffect(() => {
    const onVisible = () => {
      if (document.hidden || !newest) return;
      supabase.from('chat_members').update({ last_read_id: newest }).match({ chat_id: chatId, profile_id: me.id }).then(() => {});
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => document.removeEventListener('visibilitychange', onVisible);
  }, [newest, chatId, me.id]);

  // A change in the group that the server writes a grey line for: the line shows at once, and the real one is
  // asked for instead of waited for. Returns what to call when the change is done (or failed).
  function showSoon(body) {
    const after = messages[messages.length - 1]?.id || 0;
    const line = { id: -Date.now(), kind: 'system', sender_id: me.id, body, after, created_at: new Date().toISOString() };
    if (body) setSoon((list) => [...list, line]);
    return async (ok) => {
      if (ok) {
        const { data } = await supabase.from('messages').select('*').eq('chat_id', chatId).gt('id', after).order('id').limit(PAGE);
        if (data?.length) setMessages((list) => { const have = new Set(list.map((m) => m.id)); return [...list, ...data.filter((m) => !have.has(m.id))].sort((a, b) => a.id - b.id); });
      }
      setSoon((list) => list.filter((e) => e !== line));
    };
  }

  async function loadEarlier() {
    const oldest = messages[0]?.id;
    const { data } = await supabase
      .from('messages')
      .select('*')
      .eq('chat_id', chatId)
      .lt('id', oldest)
      .order('id', { ascending: false })
      .limit(PAGE);
    const b = boxRef.current;
    if (b) keepFromBottom.current = b.scrollHeight - b.scrollTop;
    setMessages((list) => [...(data || []).reverse(), ...list]);
    setHasMore((data || []).length === PAGE);
  }

  // Open a search result: load the messages back to it (if they aren't on screen yet),
  // scroll to it and light it up for a moment.
  async function jumpTo(id) {
    const oldest = messages.find((m) => m.id > 0)?.id;
    if (oldest && id < oldest) {
      const { data, error } = await supabase.from('messages').select('*')
        .eq('chat_id', chatId).gte('id', id).lt('id', oldest)
        .order('id', { ascending: true }).limit(CHAT_JUMP_MAX);
      if (error) return showError(error);
      if ((data || []).length >= CHAT_JUMP_MAX) return toast(t('searchTooFar'));
      setMessages((list) => [...(data || []), ...list.filter((m) => !(data || []).some((d) => d.id === m.id))]);
      setHasMore(true);
    }
    setFlash(id);
    // wait for the messages to be drawn, then bring it into view
    requestAnimationFrame(() => requestAnimationFrame(() => {
      boxRef.current?.querySelector(`[data-mid="${id}"]`)?.scrollIntoView({ block: 'center', behavior: 'smooth' });
    }));
    setTimeout(() => setFlash((f) => (f === id ? null : f)), 2200);
  }

  const lastTyping = useRef(0);
  function sendTyping(writing = true) {
    if (viewAs) return;
    if (!writing) {   // emptied without sending: the dots needn't stay for seconds more
      if (Date.now() - lastTyping.current < 5000) typingChannel(chatId).channel.send({ type: 'broadcast', event: 'stopped', payload: { id: me.id } });
      lastTyping.current = 0;
      return;
    }
    if (Date.now() - lastTyping.current < 2000) return;
    lastTyping.current = Date.now();
    typingChannel(chatId).channel.send({ type: 'broadcast', event: 'typing', payload: { id: me.id } });
  }

  // Messages you sent that are still on their way (or didn't go): shown at once,
  // faded with "Sending…", or "Not sent" with Retry and Delete.
  const [outbox, setOutbox] = useState([]);
  // A sent message keeps the place (and the photo already on screen) of its "Sending…" copy,
  // so it isn't rebuilt and its picture isn't downloaded again: client id -> { key, previews }.
  const sentKeys = useRef(new Map());
  const sentAs = (m) => (m.client_id ? sentKeys.current.get(m.client_id) : undefined);

  // Voice messages play on while you scroll, one after the other, and stop when you leave the chat.
  const voiceList = useRef(messages);
  useEffect(() => { voiceList.current = messages; }, [messages]);
  useEffect(() => {
    setNextVoice((ref) => voiceAfter(voiceList.current || [], ref, me.id, isNewVoice));
    return () => { setNextVoice(null); stopVoice(); };
  }, [chatId, me.id]);

  async function deliver(o) {
    setOutbox((list) => list.map((x) => (x.id === o.id ? { ...x, failed: false } : x)));
    try {
      let row;
      if (o.voice) {
        const audio_url = await uploadVoice(me.id, o.voice.blob, chatId);
        keepVoice(audio_url, o.voice.blob); // your own is never downloaded again
        row = { chat_id: chatId, sender_id: me.id, body: '', audio_url, audio_ms: Math.round(o.voice.ms), audio_wave: o.voice.wave, reply_to: o.reply_to };
      } else {
        // (a retry doesn't send again the photos that already went)
        o.sent ||= [];
        const [image_url = null, ...more] = o.sticker ? [await stickerUrl(me.id, o.sticker)]
          : await Promise.all(o.files.map(async (f, i) => (o.sent[i] ||= await uploadPhoto(me.id, f, undefined, { chatId }))));
        row = { chat_id: chatId, sender_id: me.id, body: o.body, image_url, reply_to: o.reply_to, ...(more.length ? { additional_image_urls: more } : {}) };
      }
      row.client_id = o.clientId;
      let { data, error } = await supabase.from('messages').insert(row).select().single();
      if (error) {
        const existing = await supabase.from('messages').select('*')
          .match({ chat_id: chatId, sender_id: me.id, client_id: o.clientId }).maybeSingle();
        if (!existing.data && error.code === '23505') {
          const { data: expired } = await supabase.rpc('chat_send_expired', { p_chat: chatId, p_client: o.clientId });
          if (expired) {
            setOutbox((list) => list.filter((x) => x.id !== o.id));
            return;
          }
        }
        if (!existing.data) throw error;
        data = existing.data;
      }
      if (o.voice) renameVoice(o.voiceUrl, data.audio_url);
      setOutbox((list) => list.filter((x) => x.id !== o.id));
      setMessages((list) => (list.some((m) => m.id === data.id) ? list : [...list, data].sort((a, b) => a.id - b.id)));
    } catch (err) {
      console.error('[Porch]', err);
      setOutbox((list) => list.map((x) => (x.id === o.id ? { ...x, failed: true } : x)));
    }
  }

  async function send({ body, files = [], voice, sticker }) {
    if (chat?.disappearing_seconds && (files.length || voice || sticker)) return toast(t('disappearingTextOnly'));
    if (editing) {
      // change it on screen at once; put it back if saving fails
      const before = editing;
      typeAgain.current = true;
      setEditing(null);
      setMessages((list) => list.map((m) => (m.id === before.id ? { ...m, body, edited_at: new Date().toISOString() } : m)));
      const { error } = await supabase.from('messages').update({ body }).eq('id', before.id);
      if (error) {
        setMessages((list) => list.map((m) => (m.id === before.id ? before : m)));
        showError(error);
      }
      return;
    }
    const o = {
      clientId: crypto.randomUUID(),
      id: `tmp${Date.now()}${Math.random().toString(36).slice(2, 6)}`, body: body || '', files, voice, sticker, voiceUrl: voice ? URL.createObjectURL(voice.blob) : null,
      previews: sticker ? [stickerSrc(sticker)] : files.map((f) => URL.createObjectURL(f)), reply_to: replyTo?.id || null, created_at: new Date().toISOString(),
    };
    if (sticker) rememberSticker(me.id, sticker);
    setReplyTo(null);
    goBottom();
    sentKeys.current.set(o.clientId, { key: o.id, previews: o.previews });
    setOutbox((list) => [...list, o]);
    deliver(o);
  }

  // Polls in groups: a vote shows at once. Quick taps go one after another, and only the last answer counts.
  const [pollMaker, setPollMaker] = useState(false);
  const [coins, setCoins] = useState(false); // sending coins to someone here
  // between two people who both accepted this chat
  const canCall = callsWork() && !banned && chat?.kind === 'direct' && members.length === 2 && members.every((x) => x.request_state === 'open' && x.profile && !x.profile.is_bot);
  const coinPeople = useMemo(() => members.map((x) => x.profile).filter((p) => p && p.id !== me.id && !p.is_bot), [members, me.id]);
  const [votesFor, setVotesFor] = useState(null);
  const votesOf = votesFor && messages.find((m) => m.id === votesFor);
  const pollSaves = useRef(Promise.resolve());
  const pollTaps = useRef({});
  const setPoll = (id, change) => setMessages((list) => list.map((m) => (m.id === id && m.poll ? { ...m, poll: change(m.poll) } : m)));
  function vote(m, choice) {
    if (viewAs || m.poll.ended) return;
    const before = m.poll.votes?.[me.id] || [];
    const picked = tapped(m.poll, me.id, choice);
    const tap = (pollTaps.current[m.id] || 0) + 1;
    pollTaps.current[m.id] = tap;
    setPoll(m.id, (p) => withVote(p, me.id, picked));
    pollSaves.current = pollSaves.current.then(async () => {
      const { data, error } = await supabase.rpc('vote_chat_poll', { p_message: m.id, p_choices: picked });
      const last = pollTaps.current[m.id] === tap;
      if (error) { if (last) setPoll(m.id, (p) => withVote(p, me.id, before)); showError(error); }
      else if (last && data?.options) setPoll(m.id, () => data);
    }).catch(() => {});
  }
  async function endPoll(m) {
    const { data, error } = await supabase.rpc('end_chat_poll', { p_message: m.id });
    if (error) return showError(error);
    if (data?.options) setPoll(m.id, () => data);
  }
  async function sendPoll({ question, options, multi, clientId }) {
    let { data, error } = await supabase.from('messages')
      .insert({ chat_id: chatId, sender_id: me.id, body: POLL_MARK + question, poll: { options, multi }, client_id: clientId }).select().single();
    if (error) ({ data } = await supabase.from('messages').select('*').match({ chat_id: chatId, sender_id: me.id, client_id: clientId }).maybeSingle());
    if (!data) { showError(error); return false; }
    goBottom();
    setMessages((list) => (list.some((x) => x.id === data.id) ? list : [...list, data].sort((a, b) => a.id - b.id)));
    return true;
  }

  async function answer(accept) {
    const { error } = await supabase.rpc('answer_chat_request', { p_chat: chatId, p_accept: accept });
    if (error) return showError(error);
    if (accept) return loadMembers();
    declinedToast(chatId, t);
    window.location.hash = '#/chats/requests';
  }
  async function blockThem() {
    if (!(await ask(t('confirmBlockProfile', { name: other.display_name })))) return;
    const { error } = await supabase.from('blocks').insert({ blocker: me.id, blocked: other.id });
    if (error) return showError(error);
    window.location.hash = '#/chats';
  }

  async function togglePin(m) {
    const on = !pinIds.has(m.id);
    if (!(await pins.set(m.id, on))) return;
    if (on) { setShowingPin(m.id); toast(t('messagePinned')); }
    else toastAction(t('messageUnpinned'), t('undo'), () => pins.set(m.id, true));
  }

  // The owner can take a message or a reaction away for everyone (131): in chats they are in, and from the read-only view.
  const [unreacting, setUnreacting] = useState(null);
  const mayRemove = (m) => Boolean(m.id > 0 && !m.deleted_at && (viewAs || (staff?.role === 'owner' && m.sender_id !== me.id)));
  const whoIs = (id) => memberById[id]?.profile?.display_name || t('deletedUser');
  async function removeForAll(m) {
    if (!(await ask(t('ownRemoveAsk', { name: whoIs(m.sender_id) }), { confirm: t('remove') }))) return;
    const error = await ownerRemove('message', m.id);
    if (error) return showError(error);
    setMessages((list) => list.map((x) => (x.id === m.id ? { ...x, deleted_at: new Date().toISOString(), body: '', image_url: null, additional_image_urls: [], audio_url: null } : x)));
    toast(t('ownRemoved'));
  }

  const [personId, setPersonId] = useState(null); // someone's picture in a group was clicked
  const closePerson = useCallback(() => setPersonId(null), []);
  async function act(action, m) {
    if (action === 'person') return setPersonId(m.sender_id);
    if (action === 'vote') return vote(m, m.choice);
    if (action === 'votes') return setVotesFor(m.id);
    if (action === 'call') return startCall(chatId, other);
    if (action === 'pin') return togglePin(m);
    if (action === 'sticker') return send({ sticker: stickerRef(m.image_url) });
    if (action === 'reply') setReplyTo(m);
    if (action === 'edit') setEditing(m);
    if (action === 'copy') navigator.clipboard?.writeText(m.body);
    if (action === 'info') return setInfoFor(m.id);
    if (action === 'pick') return setPickIds([m.id]);
    if (action === 'forward') setForwarding([m.refs || m]); // (your own just-sent photos show from this device)
    if (action === 'remove') return removeForAll(m);
    if (action === 'unreact') return setUnreacting(m);
    if (action === 'delete' && (await ask(t('confirmDeleteMessage')))) {
      const deletedAt = new Date().toISOString();
      const { error } = await supabase.from('messages').update({ deleted_at: deletedAt }).eq('id', m.id);
      if (error) return showError(error);
      if (m.video) files.videosEnded([m.video.name]);
      setMessages((list) => list.map((message) => message.id === m.id
        ? { ...message, deleted_at: deletedAt, body: '', image_url: null, additional_image_urls: [], audio_url: null }
        : message));
    }
    if (action === 'report') {
      const reason = window.prompt(t('reportPrompt'));
      if (reason === null) return;
      const { error } = await supabase.from('reports').insert({ reporter: me.id, message_id: m.id, reason: reason.slice(0, 300) });
      (error ? showError(error) : toast(t('reportThanks')));
    }
  }

  // (one that was unsent or ran out meanwhile isn't picked any more)
  const pickedNow = pickIds ? messages.filter((m) => pickIds.includes(m.id) && canPick(m)) : [];
  function pickOne(m) {
    const next = tapPick(pickIds, m.id);
    if (next === pickIds) tooManyPicked(t);
    setPickIds(next);
  }
  async function unsendPicked() {
    const gone = pickedNow;
    if (!gone.length || !(await ask(gone.length > 1 ? t('confirmDeleteMessages', { n: gone.length }) : t('confirmDeleteMessage')))) return;
    const deletedAt = new Date().toISOString();
    const ids = new Set(gone.map((m) => m.id));
    const { error } = await supabase.from('messages').update({ deleted_at: deletedAt }).in('id', [...ids]);
    if (error) return showError(error);
    const films = gone.map((m) => m.video?.name).filter(Boolean);
    if (films.length) files.videosEnded(films);
    setMessages((list) => list.map((m) => (ids.has(m.id) ? { ...m, deleted_at: deletedAt, body: '', image_url: null, additional_image_urls: [], audio_url: null } : m)));
    stopPicking();
  }

  if (failed && !ready) return <LoadFailed error={failed} onRetry={() => { setFailed(null); setRetry((n) => n + 1); }} />;
  if (!ready) return <ChatSkeleton label={t('loading')} />;
  if (chat === null) return <p className="muted center">{t('chatGone')}</p>;

  const visibleMessages = messages.filter((m) => m.id > (mine?.cleared_id || 0) && !m.deleted_at && !messageExpired(m));
  const newestFirst = [...visibleMessages].reverse();
  // Seen markers attach to the newest visible message each other person has seen.
  // (someone who hasn't accepted your request yet: you aren't told they read it)
  const othersIn = others.filter((o) => !['pending', 'declined'].includes(o.request_state));
  const seenAt = {};
  for (const m of othersIn) {
    const seen = newestFirst.find((x) => x.id <= m.last_read_id);
    if (seen) (seenAt[seen.id] ||= []).push(m.profile);
  }
  const myLast = newestFirst.find((x) => x.sender_id === me.id && x.id > 0 && !x.sending && !x.failed);
  const myLastState = !myLast || othersIn.length === 0 && chat.kind === 'direct' || othersIn.some((o) => (o.last_read_id || 0) >= myLast.id) ? null
    : othersIn.some((o) => (o.last_delivered_id || 0) >= myLast.id) ? t('delivered') : t('sent');
  const typers = Object.keys(typing).map((id) => memberById[id]?.profile).filter(Boolean);

  // the newest copy of each pin, without those deleted, cleared away or set to disappear
  const pinned = !mine ? [] : pins.list.map((m) => byId[m.id] || m)
    .filter((m) => m.id > (mine.cleared_id || 0) && !m.deleted_at && !m.expires_at);

  const myself = chat.direct_key === `${me.id}:${me.id}`; // the chat with yourself (197)
  const title = chat.kind === 'group' ? chat.name : myself ? t('nameYou', { name: me.display_name }) : other?.display_name || t('deletedUser');
  const shown = [
    ...visibleMessages.map((m) => {
      const sent = sentAs(m);
      return sent?.previews.length && m.image_url ? { ...m, image_url: sent.previews[0], additional_image_urls: sent.previews.slice(1), refs: m } : m;
    }),
    // (the live connection can bring a message back before its "sent" answer: then it's there already)
    ...outbox.filter((o) => !messages.some((m) => m.client_id === o.clientId)).map((o) => ({
      id: o.id, sender_id: me.id, body: o.body, image_url: o.previews[0] || null, additional_image_urls: o.previews.slice(1),
      ...(o.voice ? { audio_url: o.voiceUrl, audio_ms: Math.round(o.voice.ms), audio_wave: o.voice.wave } : {}),
      reply_to: o.reply_to, created_at: o.created_at, sending: !o.failed, failed: o.failed,
    })),
    ...soon.filter((e) => !messages.some((m) => m.kind === 'system' && m.id > e.after && m.body === e.body)),
  ];  const fresh = since && !viewAs ? newHere(shown, since.readTo, since.newest, me.id, !hasMore) : null;
  const freshFirst = fresh?.first;

  // The person whose message is the last one is typing more: the dots join it and take over the picture.
  const dotsJoin = dotsFollow(shown[shown.length - 1], typers.map((p) => p.id), Date.now());
  const typingText = typingWords(typers.map((p) => p.display_name), t);

  return (
    <div className={`chat ${chat.theme ? 'themed' : ''}`} style={themeVars(chat.theme, shopTheme)}>
      <div className="chat-head">
        <a className="icon-btn" href="#/chats" aria-label={t('back')}><Icon name="back" size={24} /></a>
        {chat.kind === 'direct' && other ? (
          <a className="row grow" href={`#/u/${encodeURIComponent(other.username)}`}>
            <StoryPicture profile={other} size={36} />
            <span className="chat-who">
              <span className="ellipsis"><strong><PersonName profile={{ ...other, display_name: title }} /></strong> <NameBadges profile={other} /></span>
              <span className="chat-sub"><LastSeen profile={other} live={statusOf(other.id)} /><StreakDays streak={streaks[chatId]} /></span>
            </span>
          </a>
        ) : (
          <button className="row grow plain" onClick={() => setShowInfo(!showInfo)}>
            <Avatar profile={myself ? me : { display_name: chat.name, avatar_url: chat.avatar_url }} size={36} />
            <span className="ellipsis">
              <strong>{title}</strong>
              {!myself && <span className="muted small"> · {t('membersCount', { n: members.length })}</span>}
            </span>
          </button>
        )}
        {isMuted(mine?.muted_until) && <Icon name="bellOff" size={18} className="muted" label={t('mutedChat')} />}
        {canCall && <CallButton chatId={chatId} person={other} />}
        <button className={`icon-btn ${searching ? 'on' : ''}`} aria-label={t('searchChat')} title={t('searchChat')} onClick={() => setSearching(!searching)}><Icon name="search" size={22} /></button>
        <button className="icon-btn" aria-label={t('chatInfo')} onClick={() => setShowInfo(!showInfo)}><Icon name="info" size={22} /></button>
        <ChatMenu
          chatId={chatId}
          meId={me.id}
          unread={false}
          mutedUntil={mine?.muted_until}
          onChanged={loadMembers}
          onCoins={!viewAs && !banned && coinPeople.length > 0 ? () => setCoins(true) : null}
          onDeleted={() => { window.location.hash = '#/chats'; }}
        />
      </div>

      {searching && <ChatSearch chatId={chatId} clearedId={mine?.cleared_id || 0} members={memberById} onPick={jumpTo} onClose={() => setSearching(false)} />}
      {showInfo && <ChatInfo chat={chat} members={members} onPerson={setPersonId} clearedId={mine?.cleared_id || 0} onJump={jumpTo} onChanged={loadMembers} onEvent={showSoon} onStyle={(c) => setChat((old) => ({ ...old, ...c }))} onClose={() => setShowInfo(false)}
        pinnedCount={pinned.length} onPinned={() => { setShowInfo(false); setPinsOpen(true); }} />}

      {personId && memberById[personId] && <PersonCard chat={chat} member={memberById[personId]} members={members} onChanged={loadMembers} onEvent={showSoon} onClose={closePerson} />}

      {pinned.length > 0 && !searching && (
        <PinnedBar pins={pinned} showing={showingPin} onAll={() => setPinsOpen(true)}
          onOpen={(m) => { jumpTo(m.id); setShowingPin(nextPin(pinned, m.id)); }} />
      )}
      {pinsOpen && (
        <PinnedList pins={pinned} meId={me.id} members={memberById} onUnpin={canPin && !viewAs ? togglePin : null}
          onClose={() => setPinsOpen(false)} onOpen={(m) => { setPinsOpen(false); setShowingPin(m.id); jumpTo(m.id); }} />
      )}
      <div className="messages-wrap">
      <div className="messages" ref={boxRef} onScroll={onScroll}>
        <div className="messages-inner" ref={innerRef}>
        {hasMore && !(mine?.cleared_id && messages[0]?.id <= mine.cleared_id) && (
          <button className="btn small ghost center-btn" onClick={loadEarlier}>{t('loadEarlier')}</button>
        )}
        {shown.length === 0 && (other ? (
          <div className="chat-intro">
            <Avatar profile={other} size={96} />
            <h2><PersonName profile={{ ...other, display_name: title }} /> <NameBadges profile={other} /></h2>
            <p className="muted">@{other.username}</p>
            <a className="btn small ghost" href={`#/u/${encodeURIComponent(other.username)}`}>{t('viewProfile')}</a>
            <p className="muted small">{t('sayHi')}</p>
          </div>
        ) : <p className="muted center empty">{myself ? t('messageYourselfHint') : t('sayHi')}</p>)}
        {shown.map((m, i) => {
          const prev = shown[i - 1];
          const next = shown[i + 1];
          const timeLine = needsTimeLine(prev, m) ? <p className="chat-time-line">{chatTimeLabel(m.created_at, t)}</p> : null;
          if (m.kind === 'system') {
            return <Fragment key={m.id}>{timeLine}{timerNews(m.body) ? <TimerEvent news={timerNews(m.body)} mine={m.sender_id === me.id} /> : <p className="chat-event">{emojify(m.body)}</p>}</Fragment>;
          }
          const fromMe = m.sender_id === me.id;
          const sender = memberById[m.sender_id]?.profile;
          // Messages from one person within a few minutes sit together, like the app.
          const firstOfRun = Boolean(timeLine) || m.id === freshFirst || !sameRun(prev, m);
          const lastOfRun = (!sameRun(m, next) && !(dotsJoin && !next)) || (next && (next.id === freshFirst || needsTimeLine(m, next)));
          const seen = seenAt[m.id];
          return (
            <Fragment key={sentAs(m)?.key || m.id}>
              {timeLine}
              {m.id === freshFirst && <NewLine onSeen={sawLine} />}
              <Message
                removes={mayRemove(m)}
                info={!viewAs && hasInfo(m, me.id, chat.kind === 'group')}
                pick={pickIds && canPick(m) ? pickIds.includes(m.id) : null}
                onPick={() => pickOne(m)}
                flash={flash === m.id}
                canPin={canPin && m.id > 0 && !m.expires_at}
                pinned={pinIds.has(m.id)}
                first={firstOfRun}
                last={lastOfRun}
                drawnFirst={firstOfRun || !wearsBubble(prev, LOOKS)}
                drawnLast={lastOfRun || !wearsBubble(next, LOOKS)}
                m={m}
                fromMe={fromMe}
                sender={sender}
                inGroup={chat.kind === 'group' && Boolean(memberById[m.sender_id]) && memberById[m.sender_id].role !== 'former'}
                showSender={chat.kind === 'group' && !fromMe && prev?.sender_id !== m.sender_id}
                showAvatar={!fromMe && lastOfRun}
                replied={(() => {
                  const q = m.reply_to && (byId[m.reply_to] || extraQuotes[m.reply_to]);
                  return q && !messageExpired(q) && q.id > (mine?.cleared_id || 0) ? q : null;
                })()}
                repliedSender={m.reply_to ? memberById[(byId[m.reply_to] || extraQuotes[m.reply_to])?.sender_id]?.profile : null}
                onJump={m.reply_to && m.reply_to > (mine?.cleared_id || 0) ? () => jumpTo(m.reply_to) : null}
                members={memberById}
                onAction={act}
                canCall={canCall}
                reacts={reactions[m.id]}
                meId={me.id}
                onReact={(emoji) => react(m, emoji)}
                onRetry={() => { const o = outbox.find((x) => x.id === m.id); if (o) deliver(o); }}
                onDiscard={() => setOutbox((list) => list.filter((x) => x.id !== m.id))}
              />
              {myLastState && m.id === myLast.id && <div className="msg-delivery">{myLastState}</div>}
              {seen && (
                <div className={`seen-by ${fromMe ? 'mine' : ''} ${next ? 'beside' : ''}`}>
                  {seen.map((p) => (
                    <span key={p.id} title={t('seenBy', { name: p.display_name })}>
                      <Avatar profile={{ ...p, id: null }} size={16} />
                    </span>
                  ))}
                </div>
              )}
            </Fragment>
          );
        })}
        {typers.length > 0 && (
          <div className={`typing-row ${dotsJoin ? 'follows' : ''}`} role="status" aria-label={typingText} title={typingText}>
            <span className="typing-faces">{typers.slice(0, 3).map((p) => <Avatar key={p.id} profile={{ ...p, id: null }} size={28} />)}</span>
            <span className="typing-bubble"><i /><i /><i /></span>
          </div>
        )}
        </div>
      </div>
      {fresh && !since.seen && (
        <button className="new-pill" onClick={() => { sawLine(); jumpTo(fresh.first || since.readTo); }}>
          <Icon name="up" size={16} /> {t('newMessagesCount', { n: `${fresh.count}${fresh.more ? '+' : ''}` })}
        </button>
      )}
      {away && (
        <button className="jump-newest" onClick={goBottom} aria-label={t('jumpNewest')}>
          <Icon name="down" size={20} />
        </button>
      )}
      </div>

      {mine?.request_state === 'pending' ? (
        <RequestBar name={title} isGroup={chat.kind === 'group'} onAnswer={answer} onBlock={other ? blockThem : null} />
      ) : mine?.request_state === 'declined' ? (
        <DeclinedBar name={title} onAccept={() => answer(true)} />
      ) : chat.kind === 'direct' && othersIn.length === 0 && others.length > 0 && messages.length > 0 ? (
        // whether they said no is theirs to know
        <WaitingBar name={title} />
      ) : viewAs ? (
        <p className="muted center">{t('viewAsChatNote')}</p>
      ) : banned ? (
        <p className="muted center">{t(ban?.until ? 'suspendedChat' : 'bannedNotice')}</p>
      ) : limited === 'messages' ? (
        <p className="muted center">{t('limitedChat')} <a className="link" href="#/">{t('suspendedSeeWhy')}</a></p>
      ) : pickIds ? (
        <PickBar picked={pickedNow} meId={me.id} onStop={stopPicking} onUnsend={unsendPicked} onForward={() => setForwarding(pickedNow)}
          onCopy={() => { navigator.clipboard?.writeText(pickedWords(pickedNow, whoIs)); toast(t('pickCopied')); stopPicking(); }} />
      ) : (
        <Composer
          key={editing?.id || chatId}
          draftKey={editing ? null : [me.id, chatId, !chat.disappearing_seconds]}
          members={members.filter((x) => x.profile.id !== me.id).map((x) => x.profile)}
          lately={lately}
          replyTo={replyTo}
          replySender={replyTo ? memberById[replyTo.sender_id]?.profile : null}
          editing={editing}
          onCancel={() => {
            typeAgain.current = Boolean(editing);
            setReplyTo(null);
            setEditing(null);
          }}
          onEditLast={editLast}
          typeAgain={typeAgain}
          onTyping={sendTyping}
          quick={chat.quick_emoji}
          textOnly={Boolean(chat.disappearing_seconds)}
          timer={chatTimerLabels.find(([s]) => s === chat.disappearing_seconds)?.[1]}
          onTimer={() => setShowInfo(true)}
          allowEveryone={chat.kind === 'group'}
          onSend={send}
          onPoll={chat.kind === 'group' || (other && !other.is_bot) ? () => setPollMaker(true) : null}
        />
      )}
      {coins && <ChatCoins chatId={chatId} people={coinPeople} onClose={() => setCoins(false)} />}
      {pollMaker && <PollMaker group={chat.kind === 'group'} onSend={sendPoll} onClose={() => setPollMaker(false)} />}
      {votesOf?.poll && (
        <PollVotes m={votesOf} members={memberById} onEnd={() => endPoll(votesOf)} onClose={() => setVotesFor(null)}
          canEnd={!viewAs && !votesOf.poll.ended && (votesOf.sender_id === me.id || mine?.role === 'admin')} />
      )}
      {unreacting && (
        <RemoveReactions rows={(reactions[unreacting.id] || []).filter((r) => viewAs || r.profile_id !== me.id)} nameOf={whoIs} onClose={() => setUnreacting(null)}
          onRemove={async (r) => {
            const error = await ownerRemove('reaction', unreacting.id, r.profile_id);
            if (error) return showError(error);
            setSavedReactions((all) => ({ ...all, [unreacting.id]: (all[unreacting.id] || []).filter((x) => x.profile_id !== r.profile_id) }));
            toast(t('ownRemoved'));
            setUnreacting(null);
          }} />
      )}
      {infoFor && byId[infoFor] && <MessageInfo m={byId[infoFor]} members={members} meId={me.id} onClose={() => setInfoFor(null)} />}
      {forwarding && <SendPostSheet messages={forwarding} onClose={() => { setForwarding(null); stopPicking(); }} />}
    </div>
  );
}

// Shows @mentions (of people in this chat), #hashtags and web addresses as links.
function Body({ text, members, shortLinks = false }) {
  const byName = new Map(Object.values(members).map((m) => [m.profile.username, m.profile.display_name]));
  return tokenize(text).map((part, i) => {
    if (part.type === 'mention' && part.username === 'everyone') return <span key={i} className="mention">{part.value}</span>;
    if (part.type === 'mention') {   // "@Name", whoever it is and whatever their username
      const name = byName.get(part.username) || mentionName(part.username);
      if (name) return <a key={i} className="mention" href={`#/u/${encodeURIComponent(part.username)}`}>{emojify(`@${name}`)}</a>;
    }
    if (part.type === 'tag') return <a key={i} className="msg-link" href={`#/tag/${encodeURIComponent(part.tag)}`}>{part.value}</a>;
    if (part.type === 'url') {
      const inside = sameSiteHash(part.value) || porchPlace(part.value);
      return inside
        ? <a key={i} className="msg-link" href={inside}>{shortLinks ? shortLink(part.value) : part.value}</a>
        : <a key={i} className="msg-link" href={part.value} target="_blank" rel="noopener noreferrer nofollow ugc" title={part.value}>{shortLinks ? shortLink(part.value) : part.value}</a>;
    }
    return <Fragment key={i}>{emojify(part.value)}</Fragment>;
  });
}

// Same person, both ordinary messages, less than 5 minutes apart.
const LOOKS = {
  card: (words) => Boolean(sharedPostId(words) || sharedProfileName(words) || sharedGroup(words)),
  alone: (words, voice) => Boolean(bigEmoji(words) || (!voice && isOnlyLink(words))),
};
function sameRun(a, b) {
  return Boolean(a && b && a.kind !== 'system' && b.kind !== 'system' && a.sender_id === b.sender_id &&
    new Date(b.created_at) - new Date(a.created_at) < 5 * 60000);
}
// A centred time between messages after a 20-minute gap or a new day.
function needsTimeLine(prev, m) {
  if (!prev) return true;
  const a = new Date(prev.created_at); const b = new Date(m.created_at);
  return b - a >= 20 * 60000 || a.toDateString() !== b.toDateString();
}
function chatTimeLabel(iso, t) {
  const d = new Date(iso);
  const time = d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  const today = new Date();
  const yesterday = new Date(Date.now() - 86400000);
  if (d.toDateString() === today.toDateString()) return t('todayAt', { time });
  if (d.toDateString() === yesterday.toDateString()) return t('yesterdayAt', { time });
  if (today - d < 6 * 86400000) return `${d.toLocaleDateString([], { weekday: 'short' })} ${time}`;
  return d.toLocaleDateString([], { day: 'numeric', month: 'short', year: d.getFullYear() === today.getFullYear() ? undefined : 'numeric' }) + ` ${time}`;
}

// A small picture of a quoted photo.
function QuoteThumb({ ref_, viewer }) {
  const url = useAttachment(ref_, viewer);
  return <span className="quote-thumb">{url && <img src={url} alt="" loading="lazy" />}</span>;
}

function Message({ m: msg, removes = false, info = false, pick = null, onPick, onJump = null, flash = false, canPin, pinned, fromMe, sender, inGroup = false, showSender, showAvatar, first, last, drawnFirst = first, drawnLast = last, replied, repliedSender, members, onAction, reacts, meId, onReact: saveReact, onRetry, onDiscard, canCall = false }) {
  // the one you just picked pops up; the ones that load with the chat are simply there
  const [picked, setPicked] = useState(null);
  const onReact = (kind) => { setPicked(kind); saveReact(kind); };
  const t = useT();
  const reactSet = forMessages(useReactionSet(meId), useUsual());
  // Press and hold (or right-click, or the 😊 on a computer): reactions and actions float over
  // the chat. A tap only shows the time, under the message (the bubble keeps its size).
  const [actions, setActions] = useState(null); // where the message is on screen, while they show
  const [showTime, setShowTime] = useState(false);
  const [allEmojis, setAllEmojis] = useState(false); // the + : every emoji
  const closeAll = useCallback(() => setAllEmojis(false), []);
  const bubbleRef = useRef(null);
  // Swipe right to reply, like Messenger.
  const [drag, setDrag] = useState(0);
  const gesture = useRef(null);
  useEffect(() => () => clearTimeout(gesture.current?.timer), []);
  // A reply to a note: the note shows as a small quote above, the reply as the message.
  const note = !msg.deleted_at && !msg.image_url && !msg.audio_url ? parseNoteReply(msg.body) : null;
  const m = { ...msg, body: note ? note.reply : videoBody(msg) };
  const deleted = Boolean(m.deleted_at);
  const usable = !deleted && !m.sending && !m.failed;
  const myReact = reacts?.find((r) => r.profile_id === meId)?.emoji;
  // group the reactions: 👍 2 ❤️ 1, with who reacted in the tooltip
  const groups = {};
  for (const r of reacts || []) (groups[r.emoji] ||= []).push(members[r.profile_id]?.profile?.display_name || '');

  const openPhoto = (url, ref) => {
    if (Date.now() - lastGesture.current < 400) return;
    // only what was sent together: "1 of 2" (every photo of the chat is on its info page)
    const list = isSticker(url) ? [] : [m.image_url, ...(m.additional_image_urls || [])].map((x) => ({ ref: x, viewer: m.expires_at ? null : meId }));
    const start = list.findIndex((x) => x.ref === ref);
    setViewing({ url, start, list: start < 0 ? null : list.map((x, i) => (i === start ? { ...x, src: url } : x)) });
  };

  const openActions = () => {
    if (!usable || !bubbleRef.current) return;
    setShowTime(false);
    setActions(bubbleRef.current.getBoundingClientRect());
  };
  const onPointerDown = (e) => {
    if (!usable || e.pointerType === 'mouse' || e.isPrimary === false) return;
    clearTimeout(gesture.current?.timer);
    const g = { x: e.clientX, y: e.clientY, swiping: false, held: false };
    g.timer = setTimeout(() => { g.held = true; navigator.vibrate?.(12); openActions(); }, 420);
    gesture.current = g;
  };
  // You answer by pulling a message towards the middle: theirs to the right, your own to the left.
  const way = fromMe ? -1 : 1;
  const onPointerMove = (e) => {
    const g = gesture.current;
    if (!g || g.held) return;
    const dx = e.clientX - g.x;
    const dy = e.clientY - g.y;
    if (!g.swiping && (Math.abs(dx) > 8 || Math.abs(dy) > 8)) {
      clearTimeout(g.timer);
      if (dx * way > 8 && Math.abs(dx) > Math.abs(dy) * 1.4) g.swiping = true;
      else { gesture.current = null; return; } // scrolling: let the page have it
    }
    if (g.swiping) {
      const d = Math.max(0, dx * way);
      setDrag(d < 64 ? d : 64 + (d - 64) * 0.25); // gets stiffer past the reply point
      if (d >= 64 && !g.buzzed) { g.buzzed = true; navigator.vibrate?.(8); }
    }
  };
  const endGesture = (cancelled) => {
    const g = gesture.current;
    gesture.current = null;
    if (!g) return;
    clearTimeout(g.timer);
    if (g.swiping) {
      if (!cancelled && drag >= 64) onAction('reply', m);
      setDrag(0);
    }
    if (g.held || g.swiping) lastGesture.current = Date.now();
  };
  const lastGesture = useRef(0);
  const taps = useRef({});
  useEffect(() => () => clearTimeout(taps.current.timer), []);
  const [viewing, setViewing] = useState(null);
  const closePhoto = useCallback(() => setViewing(null), []);

  // in a group a click opens the person's card; a new tab still opens the profile
  const onPerson = inGroup ? (e) => { if (e.ctrlKey || e.metaKey || e.shiftKey) return; e.preventDefault(); onAction('person', m); } : undefined;

  // their bubble from the shop, or yours; pictures, cards and big emoji have a look of their own
  const worn = bubbleOf(useWorn(m.sender_id, 'bubble'), drawnFirst, drawnLast);
  const bubble = wearsBubble(m, LOOKS, Boolean(replied)) ? worn : null;

  const time = new Date(m.created_at).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  return (
    <div data-mid={m.id} className={`msg-row ${fromMe ? 'mine' : ''} ${first ? 'first' : ''} ${last ? 'last' : ''} ${m.sending ? 'is-sending' : ''} ${actions ? 'is-picked' : ''} ${flash ? 'flash' : ''} ${pick !== null ? 'picking' : ''}`}>
      {pick !== null && <PickOver on={pick} onPick={onPick} />}
      {viewing && (isSticker(viewing.url)
        ? usable && <StickerPreview sticker={stickerRef(viewing.url)} onSend={() => onAction('sticker', m)} onClose={() => setViewing(null)} />
        : <PhotoViewer src={viewing.url} list={viewing.list} start={viewing.start} onClose={closePhoto} />)}
      {!fromMe && <span className="msg-avatar">{showAvatar && sender ? <a href={`#/u/${encodeURIComponent(sender.username)}`} onClick={onPerson}><Avatar profile={sender} size={28} /></a> : null}</span>}
      {drag > 0 && (
        <span className="swipe-reply" style={{ opacity: Math.min(1, drag / 64), transform: `scale(${0.6 + Math.min(1, drag / 64) * 0.4})` }}>
          <Icon name="reply" size={18} />
        </span>
      )}
      <div className="msg-col" style={drag ? { transform: `translateX(${drag * way}px)`, transition: 'none' } : undefined}>
        {showSender && (
          <span className="msg-sender">
            {sender ? <a href={`#/u/${encodeURIComponent(sender.username)}`} onClick={onPerson}>{sender.display_name}</a> : t('deletedUser')} <NameBadges profile={sender} />
          </span>
        )}
        {note && (
          <div className="note-quote">
            <span className="small muted">{fromMe ? t('youRepliedToNote') : t('repliedToYourNote')}</span>
            <span className="note-quote-pill">{note.note}</span>
          </div>
        )}
        {m.story_ref && !deleted && (
          // a reply or reaction to a story: a small picture of it, like Instagram
          <div className="story-quote">
            <span className="small muted">
              {m.body === SUPER_HEART ? t(fromMe ? 'storySuperThem' : 'storySuperYou') : bigEmoji(m.body)
                ? t(fromMe ? 'storyReactedThem' : 'storyReactedYou')
                : t(fromMe ? 'storyRepliedThem' : 'storyRepliedYou')}
            </span>
            <StoryThumb storyRef={m.story_ref} sent={m.created_at} meId={meId} />
          </div>
        )}
        {m.forwarded && !deleted && <span className="fwd-label"><Icon name="reply" size={13} /> {t('forwardedLabel')}</span>}
        <div className="msg-bubble-anchor">
        <div
          ref={bubbleRef}
          className={`bubble ${deleted ? 'deleted' : m.poll ? 'has-poll' : m.coins ? 'has-coins' : m.call ? 'has-call' : ''} ${!deleted && !replied && !m.image_url && bigEmoji(m.body) ? `emoji-only e${bigEmoji(m.body)}` : ''} ${!m.body && m.image_url && !replied ? 'photo-only' : ''} ${!deleted && m.body && m.image_url && !replied && !m.audio_url && !sharedPostId(m.body) ? 'photo-caption' : ''} ${!m.body && isSticker(m.image_url) && !m.additional_image_urls?.length ? 'sticker-only' : ''} ${!deleted && !replied && !m.image_url && (sharedPostId(m.body) || sharedProfileName(m.body) || sharedGroup(m.body)) ? 'post-only' : ''} ${!deleted && !replied && !m.image_url && !m.audio_url && isOnlyLink(m.body) ? 'link-only' : ''} ${bubble ? 'worn-bubble' : ''}`}
          style={bubble?.css}
          title={new Date(m.created_at).toLocaleString([], { weekday: 'short', hour: 'numeric', minute: '2-digit' })}
          onPointerDown={onPointerDown}
          onPointerMove={onPointerMove}
          onPointerUp={() => endGesture(false)}
          onPointerCancel={() => endGesture(true)}
          onContextMenu={(e) => {
            if (!usable) return;
            e.preventDefault();
            const g = gesture.current;
            if (g) {
              clearTimeout(g.timer);
              if (g.swiping) return;
              g.held = true;
            }
            if (!actions) openActions();
          }}
          onClick={(e) => { if (Date.now() - lastGesture.current < 400 || e.detail > 1) return; if (!deleted) setShowTime((v) => !v); }}
          onClickCapture={(e) => { if (usable && Date.now() - lastGesture.current > 400) tapOrTwice(e, taps.current, () => { setShowTime(false); onReact(reactSet[0].kind); }); }}
          onDoubleClick={(e) => { if (!usable || Date.now() - (taps.current.at || 0) < 600) return; e.preventDefault(); setShowTime(false); onReact(reactSet[0].kind); }}
        >
          {bubble && <WornBubble b={bubble} words={m.body} />}
          {replied && (
            // tap to go to the message it answers, like WhatsApp
            <button type="button" className="quote quote-btn" disabled={!onJump || Boolean(replied.deleted_at)} aria-label={t('goToOriginal')}
              onClick={(e) => { e.stopPropagation(); onJump?.(); }}>
              {replied.image_url && !replied.deleted_at && <QuoteThumb ref_={replied.image_url} viewer={replied.expires_at ? null : meId} />}
              <span className="quote-text">
                <strong>{repliedSender?.display_name || ''}</strong>
                <span>{replied.deleted_at ? t('messageDeleted') : sharedPostId(replied.body) ? t('sharedAPost') : sharedProfileName(replied.body) ? `@${sharedProfileName(replied.body)}` : sharedGroup(replied.body) ? t('gc_link') : plainNames(replied.body, true) || (replied.audio_url ? t('voiceMessage') : (replied.additional_image_urls?.length ? t('nPhotos', { n: replied.additional_image_urls.length + 1 }) : isSticker(replied.image_url) ? t('sticker') : t('photo')))}</span>
              </span>
            </button>
          )}
          {m.reply_to && !replied && <div className="quote">{t('earlierMessage')}</div>}
          {deleted ? (
            <em>{t('messageDeleted')}</em>
          ) : m.poll ? (
            <ChatPollCard m={m} meId={meId} members={members} onVote={(choice) => onAction('vote', { ...m, choice })} onVotes={() => onAction('votes', m)} />
          ) : m.call ? (
            <CallLine call={m.call} fromMe={fromMe} time={chatTimeLabel(m.created_at, t)} onCall={canCall ? () => onAction('call', m) : null} />
          ) : m.coins ? (
            <CoinCard coins={m.coins} fromMe={fromMe} to={Object.keys(members).length > 2 ? (m.coins.to === meId ? t('coinsYou') : members[m.coins.to]?.profile?.display_name || t('deletedProfile')) : null} />
          ) : (
            <>
              {m.video && <ChatVideo video={m.video} cover={m.image_url} viewer={m.expires_at ? null : meId} />}
              {m.image_url && !m.video && (m.additional_image_urls?.length ? (
                <div className="chat-photo-grid">
                  {[m.image_url, ...m.additional_image_urls].map((ref) =>
                    <ChatAttachmentPhoto key={ref} photoRef={ref} viewer={m.expires_at ? null : meId} onOpen={openPhoto} />)}
                </div>
              ) : <ChatAttachmentPhoto photoRef={stickerShown(m.image_url)} viewer={m.expires_at ? null : meId} onOpen={openPhoto} />)}
              {m.audio_url && <VoicePlayer at={m.audio_url} ms={m.audio_ms} wave={m.audio_wave} id={m.id} unheard={!fromMe && isNewVoice(m)} />}
              {m.body && (sharedPostId(m.body)
                ? <SharedPostCard id={sharedPostId(m.body)} />
                : sharedProfileName(m.body) ? <SharedProfileCard name={sharedProfileName(m.body)} />
                : sharedGroup(m.body) ? <GroupCard group={sharedGroup(m.body)} here={m.chat_id} />
                : <>
                  {(m.image_url || !isOnlyLink(m.body)) && <span className="msg-text"><Body text={withoutGameCode(m.body, t)} members={members} shortLinks /></span>}
                  {!m.image_url && <LinkCard text={m.body} chat />}
                </>)}
            </>
          )}
          {m.edited_at && !deleted && <span className="msg-time">{t('edited')}</span>}
        </div>
        {usable && (
          <span className="msg-hover">
            <button type="button" aria-label={t('reactToMessage')} title={t('reactToMessage')} onClick={(e) => { e.stopPropagation(); openActions(); }}>
              <Icon name="smile" size={16} />
            </button>
            <button type="button" aria-label={t('reply')} title={t('reply')} onClick={(e) => { e.stopPropagation(); onAction('reply', m); }}>
              <Icon name="reply" size={16} />
            </button>
          </span>
        )}
        </div>
        {!deleted && Object.keys(groups).length > 0 && (
          <div className="msg-reacts">
            {Object.entries(groups).map(([e, names]) => (
              <button key={e} className={[myReact === e && 'mine', myReact === e && picked === e && 'pop'].filter(Boolean).join(' ')} title={names.filter(Boolean).join(', ')} onClick={() => onReact(e)}>
                <Emoji e={reactionEmoji(e)} />{names.length > 1 ? ` ${names.length}` : ''}
              </button>
            ))}
          </div>
        )}
        {m.expires_at && last && !deleted && !m.failed && <TimeLeft until={Date.parse(m.expires_at)} />}
        {showTime && !deleted && <span className="msg-time-out">{time}</span>}
        {actions && (
          <MessageActions info={info} removes={removes} hasReacts={reacts?.some((r) => viewAs || r.profile_id !== meId)} canPin={canPin} pinned={pinned}
            at={actions} fromMe={fromMe} m={m} reactSet={reactSet} myReact={myReact} t={t}
            onReact={(k) => { setActions(null); onReact(k); }}
            onMore={() => { setActions(null); setAllEmojis(true); }}
            onAction={(a) => { setActions(null); onAction(a, m); }}
            onClose={() => setActions(null)}
          />
        )}
        {allEmojis && (
          <Suspense fallback={null}><EmojiPicker meId={meId} selected={myReact ? reactionEmoji(myReact) : null} onClose={closeAll}
            onPick={(e) => onReact(toKind(e))} /></Suspense>
        )}
        {m.sending && <span className="msg-status sending">{t('sending')}</span>}
        {m.failed && (
          <span className="msg-status failed">
            <Icon name="info" size={13} /> {t('notSent')}
            <button type="button" className="link-btn" onClick={onRetry}>{t('retry')}</button>
            <button type="button" className="link-btn muted" onClick={onDiscard}>{t('delete')}</button>
          </span>
        )}

      </div>
    </div>
  );
}

// Search this chat's messages; tap a result to jump to it.
/** The small picture of a story a message replied to. Tapping it opens the story while it is still up. */
function StoryThumb({ storyRef, sent, meId }) {
  const t = useT();
  const over = storyOver(storyRef, sent);
  const [open, setOpen] = useState(null);
  const [busy, setBusy] = useState(false);
  const show = async () => {
    if (busy) return;
    if (!storyRef.id) return toast(t('storyGone'));
    setBusy(true);
    try {
      const group = await storyFromReply(meId, storyRef.id);
      if (group) setOpen(group); else toast(t('storyGone'));
    } catch (e) {
      showError(e);
    } finally {
      setBusy(false);
    }
  };
  return (
    <>
      {over !== null ? <button type="button" className={`story-ended ${busy ? 'busy' : ''}`} onClick={show}><Icon name="clock" size={14} /><span className="ellipsis">{over || t('storyEnded')}</span></button>
        : <button type="button" className={`story-thumb ${busy ? 'busy' : ''}`} aria-label={t('openStory')} onClick={show}
        style={storyRef.image_url ? undefined : { background: storyRef.bg || '#333' }}>
        {storyRef.image_url ? <img src={storyRef.image_url} alt="" loading="lazy" /> : <span>{storyRef.text}</span>}
      </button>}
      {open && createPortal(<StoryViewer groups={[open]} start={0} startStory={storyRef.id} onClose={() => setOpen(null)} />, document.body)}
    </>
  );
}

function ChatSearch({ chatId, clearedId, members, onPick, onClose }) {
  const t = useT();
  const [q, setQ] = useState('');
  const pattern = chatSearchPattern(q);
  return (
    <div className="chat-search">
      <div className="row tight">
        <input className="input grow" autoFocus placeholder={t('searchChat')} value={q} maxLength={80}
          onChange={(e) => setQ(e.target.value)} onKeyDown={(e) => { if (e.key === 'Escape') onClose(); }} />
        <button className="icon-btn" aria-label={t('close')} onClick={onClose}><Icon name="close" size={20} /></button>
      </div>
      {pattern && <ChatMatches key={JSON.stringify([chatId, clearedId, pattern])}
        {...{ chatId, clearedId, pattern, members, onPick, q }} />}
    </div>
  );
}

/** The line above the first new message; says when it has been in sight. */
function NewLine({ onSeen }) {
  const t = useT();
  const ref = useRef(null);
  useEffect(() => {
    const eye = new window.IntersectionObserver((seen) => { if (seen.some((x) => x.isIntersecting)) onSeen(); });
    const later = setTimeout(() => { if (ref.current) eye.observe(ref.current); }, 300);   // once the chat stands at its newest message
    return () => { clearTimeout(later); eye.disconnect(); };
  }, [onSeen]);
  return <p className="new-line" ref={ref}><span>{t('newMessagesLine')}</span></p>;
}

/** The words looked for, in bold. */
function markWords(text, q) {
  const words = q.trim().replace(/\s+/g, ' ');
  const at = text.toLowerCase().indexOf(words.toLowerCase());
  return at < 0 || !words ? text : <>{text.slice(0, at)}<b>{text.slice(at, at + words.length)}</b>{text.slice(at + words.length)}</>;
}

function ChatMatches({ chatId, clearedId, pattern, members, onPick, q }) {
  const t = useT();
  const [results, setResults] = useState(null);
  const [failure, setFailure] = useState(null);
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    const id = setTimeout(async () => {
      try {
        const { data, error } = await supabase.from('messages')
          .select('id, body, sender_id, created_at, expires_at')
          .eq('chat_id', chatId).is('deleted_at', null).neq('kind', 'system').gt('id', clearedId)
          .or(`expires_at.is.null,expires_at.gt.${new Date().toISOString()}`)
          .ilike('body', pattern)
          .order('id', { ascending: false }).limit(CHAT_SEARCH_LIMIT).abortSignal(signal);
        if (signal.aborted) return;
        if (error) throw error;
        setResults(liveMatches((data || []).filter(m => !sharedPostId(m.body)), Date.now()).visible);
      } catch (error) {
        if (!signal.aborted) setFailure(error);
      }
    }, 300);
    return () => { controller.abort(); clearTimeout(id); };
  }, [pattern, chatId, clearedId, retry]);

  useEffect(() => {
    if (!results?.some(m => m.expires_at)) return;
    let timer;
    function check() {
      clearTimeout(timer);
      const now = Date.now();
      const { visible, next } = liveMatches(results, now);
      if (visible.length !== results.length) setResults(visible);
      else if (Number.isFinite(next)) timer = setTimeout(check, Math.min(next - now, 2147483647));
    }
    check();
    document.addEventListener('visibilitychange', check);
    return () => { clearTimeout(timer); document.removeEventListener('visibilitychange', check); };
  }, [results]);

  if (failure) return <LoadFailed error={failure} onRetry={() => { setFailure(null); setRetry(n => n + 1); }} />;
  if (!results) return <p className="muted small" role="status">{t('loading')}</p>;
  return (
    <div className="chat-search-results">
      {results.length === 0 && <p className="muted small">{t('searchChatNone')}</p>}
      {results.map((m) => (
        <button key={m.id} type="button" className="chat-search-row" onClick={() => { if (!messageExpired(m)) onPick(m.id); }}>
          <strong className="small">{members[m.sender_id]?.profile?.display_name || t('deletedUser')}</strong>
          <span className="muted small"> · {t.ago(m.created_at)}</span>
          <span className="ellipsis">{markWords(searchSnippet(m.body, q), q)}</span>
        </button>
      ))}
    </div>
  );
}

// Reactions and actions for a message, floating over the chat next to it (like Messenger):
// the reactions above the message (below it if there's no room), the actions under them.
/** Everyone who reacted, for the owner: take one away. */
function RemoveReactions({ rows, nameOf, onRemove, onClose }) {
  const t = useT();
  return (
    <div className="sheet-backdrop" onClick={onClose}>
      <div className="sheet card" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={t('ownUnreact')}>
        <h3>{t('ownUnreact')}</h3>
        <p className="small muted">{t('ownUnreactHelp')}</p>
        {rows.map((r) => (
          <div key={r.profile_id} className="send-row">
            <Emoji e={reactionEmoji(r.emoji)} /><strong className="grow">{nameOf(r.profile_id)}</strong>
            <button type="button" className="btn small danger" onClick={() => onRemove(r)}>{t('remove')}</button>
          </div>
        ))}
      </div>
    </div>
  );
}

function MessageActions({ info, removes, hasReacts, canPin, pinned, at, fromMe, m, reactSet, myReact, t, onReact, onMore, onAction, onClose }) {
  // the finger lifting after a long press can send a click: it mustn't close what just opened
  const openedAt = useRef(Date.now());
  const sheetRef = useRef(null);
  const closeByTap = () => { if (Date.now() - openedAt.current > 450) onClose(); };
  useEffect(() => {
    const onKey = (e) => { if (e.key === 'Escape') onClose(); };
    const onScroll = () => onClose();
    window.addEventListener('keydown', onKey);
    window.addEventListener('resize', onScroll);
    return () => { window.removeEventListener('keydown', onKey); window.removeEventListener('resize', onScroll); };
  }, [onClose]);
  const items = [
    ['reply', t('reply'), 'reply'],
    canPin && ['pin', t(pinned ? 'unpinItem' : 'pinItem'), 'pushpin'],
    m.body && ['copy', t('copy'), 'copy'],
    canForward(m) && ['forward', t('forward'), 'send'],
    !viewAs && canPick(m) && ['pick', t('pickMessages'), 'check'],
    info && ['info', t('messageInfo'), 'info'],
    fromMe && !viewAs && canEdit(m, m.sender_id) && ['edit', t('edit'), 'edit'],
    removes && hasReacts && ['unreact', t('actReactions'), 'smile', t('ownUnreact')],
    removes ? ['remove', t('remove'), 'trash', t('ownRemoveAll')] : fromMe && ['delete', t('unsendMessage'), 'trash'],
    !fromMe && ['report', t('report'), 'flag'],
  ].filter(Boolean);
  const vw = window.innerWidth;
  const vh = window.innerHeight;
  const width = Math.min(vw - 16, 364);
  const left = Math.min(Math.max(8, fromMe ? at.right - width : at.left), vw - width - 8);
  useLayoutEffect(() => {
    const sheet = sheetRef.current;
    if (sheet) sheet.style.top = `${messageActionTop(at, sheet.offsetHeight, vh)}px`;
  }, [at, vh, width]);
  return createPortal(
    <div className="msg-sheet-back" onClick={closeByTap} onContextMenu={(e) => { e.preventDefault(); closeByTap(); }}>
      <div ref={sheetRef} className={`msg-sheet ${fromMe ? 'mine' : ''}`} style={{ left, width, maxHeight: Math.max(0, vh - 16) }} onClick={(e) => e.stopPropagation()} role="menu">
        <div className="msg-sheet-reacts">
          {reactSet.map(({ kind: key, emoji }) => (
            <button key={key} className={myReact === key ? 'on' : ''} aria-label={reactionLabel(t, key)} onClick={() => onReact(key)}>
              <Emoji e={emoji} />
            </button>
          ))}
          <button type="button" className="rx-more" aria-label={t('ep_more')} title={t('ep_more')} onClick={onMore}>
            <Icon name="plus" size={18} />
          </button>
        </div>
        {/* one row of short words; two rows when there are many */}
        <div className={`msg-sheet-actions ${items.length > 6 ? 'many' : ''}`}>
          {items.map(([key, label, icon, says]) => (
            <button key={key} title={says} aria-label={says} className={['delete', 'remove', 'report'].includes(key) ? 'danger' : ''} onClick={() => onAction(key)}>
              <Icon name={icon} size={18} />
              <span>{label}</span>
            </button>
          ))}
        </div>
      </div>
    </div>,
    document.body,
  );
}

// A photo in a chat: a steady size from the first frame (its shape is remembered in this
// browser), with a soft placeholder while it loads, so the chat doesn't jump.
function ChatAttachmentPhoto({ photoRef, viewer, onOpen }) {
  const src = useAttachment(photoRef, viewer);
  return <ChatPhoto src={src} shapeKey={photoRef} onOpen={src ? () => onOpen(src, photoRef) : undefined} />;
}

function ChatPhoto({ src, shapeKey = src, onLoad, onOpen }) {
  const [ratio, setRatio] = useState(() => shapeOf(shapeKey) || 1);
  const [ready, setReady] = useState(false);
  const shape = Math.min(2.6, Math.max(0.4, ratio)); // a tall photo is narrower: nothing cut off, no bars beside it
  return (
    <img className={`msg-img ${ready ? 'ready' : ''}`} src={src} alt="" loading="lazy"
      style={{ aspectRatio: shape, '--wide': `${Math.round(320 * shape)}px`, cursor: onOpen ? 'zoom-in' : undefined }}
      onClick={onOpen ? (e) => { e.stopPropagation(); onOpen(); } : undefined}
      onLoad={(e) => {
        const { naturalWidth: w, naturalHeight: h } = e.currentTarget;
        if (w && h) { setRatio(w / h); rememberShape(shapeKey, w / h); }
        setReady(true);
        onLoad?.();
      }} />
  );
}

// Under the name: "Active now", or when they were last here (never for people who hide it, like in the app).
function LastSeen({ profile, live }) {
  const t = useT();
  const [at, setAt] = useState(null);
  const away = !live;
  useEffect(() => {
    if (!away || profile.is_bot) return undefined;
    let active = true;
    supabase.from('presence').select('state, updated_at').eq('user_id', profile.id).maybeSingle()
      .then(({ data }) => { if (active) setAt(data && data.state !== 'invisible' ? data.updated_at : null); });
    return () => { active = false; };
  }, [profile.id, profile.is_bot, away]);
  const on = live && (live.state === 'online' || live.state === 'playing');
  return <span className="ellipsis">{on ? t('activeNow') : live?.state === 'dnd' ? t('ms_dnd') : !live && at ? lastSeenText(at, t) : `@${profile.username}`}</span>;
}

const MAX_PHOTOS = 10;

function TrayPhoto({ file, onRemove, onEdited }) {
  const t = useT();
  const [src, setSrc] = useState(null);
  useEffect(() => {
    const url = URL.createObjectURL(file);
    setSrc(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);
  return (
    <span className="tray-photo">
      {src && <img src={src} alt={file.name} />}
      <button type="button" onClick={onRemove} aria-label={t('removePhoto')}><Icon name="close" size={14} /></button>
      <EditPhotoButton file={file} className="tray-edit" onEdited={onEdited} />
    </span>
  );
}

function Composer({ members, lately, replyTo, replySender, editing, onCancel, onTyping, onSend, quick, textOnly, timer, onTimer, allowEveryone, onPoll, onEditLast, typeAgain, draftKey }) {
  const t = useT();
  const [text, setText] = useState(() => editing?.body || (draftKey?.[2] ? draftOf(...draftKey) : ''));
  // writing an @name: where the cursor is, which one is marked, and the names chosen from the list
  const [cursor, setCursor] = useState(0);
  const [active, setActive] = useState(0);
  const [closedAt, setClosedAt] = useState(-1);
  const chosen = useRef(new Set());
  const [draftMe, draftChat, keepsDraft] = draftKey || [];
  useEffect(() => { if (draftChat) keepDraft(draftMe, draftChat, keepsDraft ? text : ''); }, [draftMe, draftChat, keepsDraft, text]);
  const [files, setFiles] = useState([]); // photos waiting to be sent, up to ten in one message
  const pick = (more) => {
    const { files: next, tooMany } = addPhotos(files, more, MAX_PHOTOS);
    if (tooMany) toast(t('photosMost', { n: MAX_PHOTOS }));
    setFiles(next);
  };
  const [stickers, setStickers] = useState(false);
  const [busy, setBusy] = useState(false);
  const inputRef = useRef(null);
  const voice = useVoiceRecorder();
  const [held, setHeld] = useState(null); // a finger is on the microphone, and how close it is to throwing it away

  async function startVoice() {
    try {
      setStickers(false);
      return await voice.start();
    } catch {
      showError(new Error(t('micBlocked')), t('micBlocked'));
      return false;
    }
  }

  async function finishVoice(keep) {
    const clip = await voice.stop(keep);
    setHeld(null);
    if (!clip) { if (keep) toast(t('voiceTooShort')); return; }
    onSend({ voice: clip });
  }

  useEffect(() => {
    if (replyTo || editing) inputRef.current?.focus();
    if (editing) inputRef.current?.setSelectionRange(editing.body.length, editing.body.length); // carry on at the end
  }, [replyTo, editing]);
  useEffect(() => {
    if (typeAgain.current && !editing && window.matchMedia('(pointer: fine)').matches) inputRef.current?.focus();
    typeAgain.current = false;
  }, [editing, typeAgain]);

  // An emoji from the panel goes where the cursor is; the panel stays open for more.
  function writeEmoji(e) {
    const box = inputRef.current;
    const from = box?.selectionStart ?? text.length;
    const to = box?.selectionEnd ?? from;
    if (text.length - (to - from) + e.length > 4000) return;
    setText(text.slice(0, from) + e + text.slice(to));
    onTyping();
    requestAnimationFrame(() => {
      if (window.matchMedia('(pointer: fine)').matches) box?.focus();
      box?.setSelectionRange(from + e.length, from + e.length);
    });
  }

  // The box grows with what you write, up to about five lines.
  useLayoutEffect(() => {
    const box = inputRef.current;
    if (!box) return;
    box.style.height = 'auto';
    box.style.height = `${box.scrollHeight + box.offsetHeight - box.clientHeight}px`;
  }, [text]);

  // A tap on a button leaves the keyboard up (the button would take the cursor and close it).
  const keepKeyboard = (e) => { if (document.activeElement === inputRef.current) e.preventDefault(); };

  // @mention suggestions while typing a name
  const typed = typingName(text, cursor);
  const mentionQuery = typed === null || closedAt === cursor || chosen.current.has(typed.toLowerCase()) ? null : typed;
  const suggestions = mentionQuery === null ? [] : fitting(mentionQuery, latelyFirst(members.filter((p) => !allowEveryone || p.username !== 'everyone'), lately));
  if (allowEveryone && mentionQuery !== null && 'everyone'.startsWith(mentionQuery.toLowerCase())) {
    suggestions.unshift({ id: 'chat-everyone', username: 'everyone', display_name: t('mentionEveryone') });
  }
  const activeOne = Math.min(active, suggestions.length - 1);

  function moveCursor(at) {
    setCursor(at);
    requestAnimationFrame(() => { inputRef.current?.focus(); inputRef.current?.setSelectionRange(at, at); });
  }

  function pickMention(p) {
    const start = cursor - mentionQuery.length - 1;
    chosen.current.add(p.username.toLowerCase());
    setText(`${text.slice(0, start)}@${p.username} ${text.slice(cursor).replace(/^ /, '')}`);
    moveCursor(start + p.username.length + 2);
  }

  // The list of people takes the arrows, Enter and Escape while it is open.
  function mentionKey(e) {
    if (!suggestions.length) return false;
    if (e.key === 'ArrowDown') setActive((activeOne + 1) % suggestions.length);
    else if (e.key === 'ArrowUp') setActive((activeOne - 1 + suggestions.length) % suggestions.length);
    else if (e.key === 'Tab' || (e.key === 'Enter' && !e.shiftKey && window.matchMedia('(pointer: fine)').matches)) pickMention(suggestions[activeOne]);
    else if (e.key === 'Escape') setClosedAt(cursor);
    else return false;
    e.preventDefault();
    return true;
  }

  async function submit(e) {
    e?.preventDefault();
    const body = text.trim();
    if (textOnly && files.length) return toast(t('disappearingTextOnly'));
    if (!body && !files.length) return;
    // clear the box at once: the message shows in the chat as "Sending…"
    setText('');
    setFiles([]);
    onSend({ body, files });
  }

  return (
    <form className="composer-bar" onSubmit={submit}>
      {textOnly && <button type="button" className="timer-pill" onClick={onTimer}><Icon name="timer" size={14} /> {t('disappearingAfter', { time: t(timer) })}</button>}
      {(replyTo || editing) && (
        <div className="replying">
          <span className="ellipsis">
            {editing
              ? t('editingMessage')
              : `${t('replyingTo', { name: replySender?.display_name || '' })}: ${replyTo.body || t(replyTo.audio_url ? 'voiceMessage' : isSticker(replyTo.image_url) ? 'sticker' : 'photo')}`}
          </span>
          <button type="button" className="icon-btn small" onClick={onCancel} aria-label={t('cancel')}><Icon name="close" size={18} /></button>
        </div>
      )}
      {files.length > 0 && !editing && (
        <div className="photo-tray">
          {files.map((f, i) => <TrayPhoto key={`${f.name}${f.size}${f.lastModified}${i}`} file={f} onRemove={() => setFiles(files.filter((x) => x !== f))} onEdited={(n) => setFiles((all) => all.map((x) => (x === f ? n : x)))} />)}
          {files.length < MAX_PHOTOS && (
            <label className="tray-add" title={t('addMorePhotos')} aria-label={t('addMorePhotos')}>
              <Icon name="plus" size={22} />
              <input type="file" accept="image/*" multiple hidden onChange={(e) => { pick(e.target.files || []); e.target.value = ''; }} />
            </label>
          )}
        </div>
      )}
      {suggestions.length > 0 && (
        <MentionList people={suggestions} query={mentionQuery} active={window.matchMedia('(pointer: fine)').matches ? activeOne : -1} onPick={pickMention} />
      )}
      {/* While recording, the message box stays underneath, out of sight, so the finger on the microphone keeps its place. */}
      <div className={`composer-under ${voice.on ? 'recording' : ''}`}>
        {stickers && !voice.on && <EmojiAndStickers stickers={!editing && !textOnly && !files.length} onSticker={(ref) => { setStickers(false); onSend({ sticker: ref }); }} onEmoji={writeEmoji} />}
        <div className={`row composer-row ${text ? 'writing' : ''}`}>
          {!editing && !textOnly && (
            <>
              <label className="icon-btn accent" title={t('sendPhoto')} aria-label={t('sendPhoto')}>
                <Icon name="image" size={22} />
                <input type="file" accept="image/*" multiple hidden onChange={(e) => { pick(e.target.files || []); e.target.value = ''; }} />
              </label>
              <label className="icon-btn accent" title={t('sendGif')} aria-label={t('sendGif')} data-gif>
                <Icon name="gif" size={22} />
                <input type="file" accept="image/gif" multiple hidden onChange={(e) => { pick(e.target.files || []); e.target.value = ''; }} />
              </label>
            </>
          )}
            <button type="button" className={`icon-btn accent ${stickers ? 'on' : ''}`} title={t('emojiAndStickers')} aria-label={t('emojiAndStickers')} data-sticker
              aria-expanded={stickers} onClick={() => setStickers((v) => !v)}>
              <Icon name="smile" size={22} />
            </button>
          {onPoll && !editing && !text && (
            <button type="button" className="icon-btn accent poll-btn" title={t('pollAdd')} aria-label={t('pollAdd')} onClick={onPoll}><Icon name="poll" size={22} /></button>
          )}
          <textarea
            ref={inputRef}
            rows={1}
            className="grow"
            placeholder={t('typeMessage')}
            value={text}
            maxLength={4000}
            onChange={(e) => {
              const at = e.target.selectionStart ?? e.target.value.length;
              // Backspace right behind a whole name takes all of it
              const cut = withoutName(text, e.target.value, at, (u) => chosen.current.has(u));
              setText(cut ? cut.text : e.target.value);
              if (cut) moveCursor(cut.cursor); else setCursor(at);
              setActive(0);
              setClosedAt(-1);
              onTyping((cut ? cut.text : e.target.value).trim() !== '');
            }}
            onSelect={(e) => setCursor(e.target.selectionStart ?? 0)}
            onKeyDown={(e) => {
              if (mentionKey(e)) return;
              if (e.key === 'Enter' && !e.shiftKey && window.matchMedia('(pointer: fine)').matches) submit(e);
              // Up in an empty box: edit your last message. Escape: leave it as it was.
              else if (e.key === 'ArrowUp' && !text && !files.length && !editing && !e.shiftKey && !e.ctrlKey && !e.altKey && !e.metaKey) { if (onEditLast()) e.preventDefault(); }
              else if (e.key === 'Escape' && (editing || replyTo)) { e.preventDefault(); onCancel(); }
            }}
            onPaste={(e) => { const got = editing || textOnly ? null : pastedPictures(e); if (got) { e.preventDefault(); got.then(pick); } }}
          />
          {!editing && !text.trim() && !files.length ? (
            <>
              {window.MediaRecorder && !textOnly && (
                <MicButton onStart={startVoice} onHeld={setHeld}
                  onRelease={(how) => { if (how === 'cancel') finishVoice(false); else if (how === 'send' && !voice.paused) finishVoice(true); }} />
              )}
              <button type="button" className="quick-btn" onMouseDown={keepKeyboard} onClick={() => onSend({ body: quick || QUICK_DEFAULT })}
                aria-label={t('sendQuick', { emoji: quick || QUICK_DEFAULT })} title={t('sendQuick', { emoji: quick || QUICK_DEFAULT })}>
                <Emoji e={quick || QUICK_DEFAULT} />
              </button>
            </>
          ) : (
            <button className="send-btn" onMouseDown={keepKeyboard} disabled={busy || (!text.trim() && !files.length)} aria-label={editing ? t('save') : t('send')}>
              <Icon name={editing ? 'check' : 'send'} size={20} />
            </button>
          )}
        </div>
        {voice.on && <VoiceBar voice={voice} held={held} onDiscard={() => finishVoice(false)} onSend={() => finishVoice(true)} />}
      </div>
    </form>
  );
}

// ---------------------------------------------------------------- theme and quick reaction

function ChatCustomize({ chat, onStyle }) {
  const { me } = useApp();
  const t = useT();
  const [picking, setPicking] = useState(false);
  // Themes from the coin shop: yours, and the ones you can buy (their price shows).
  const [shop, setShop] = useState(null);
  const [buying, setBuying] = useState(null);
  const loadShop = useCallback(() => fetchShop().then(({ data }) => { if (data?.items) setShop(data); }, () => {}), []);
  useEffect(() => { loadShop(); }, [loadShop]);
  const shopThemes = (shop?.items || []).filter((i) => i.kind === 'theme' && (i.owned || i.on_sale));
  const needs019 = !('theme' in chat);

  async function save(fn, args, change) {
    const before = { theme: chat.theme ?? null, quick_emoji: chat.quick_emoji ?? null };
    onStyle(change); // show it at once
    const { error } = await supabase.rpc(fn, args);
    if (error) {
      onStyle(before);
      showError(error, /function|does not exist|schema cache/.test(error.message) ? t('needUpdate019') : null);
    }
  }

  return (
    <div className="chat-customize">
      <h4>{t('customizeChat')}</h4>
      {needs019 && <p className="small muted">{t('needUpdate019')}</p>}
      <p className="small muted">{t('chatTheme')}</p>
      <div className="theme-grid" role="radiogroup" aria-label={t('chatTheme')}>
        {THEMES.map((th) => (
          <button key={th.key || 'classic'} type="button" role="radio" aria-checked={(chat.theme || null) === th.key}
            className={`theme-swatch ${(chat.theme || null) === th.key ? 'on' : ''} ${th.key ? '' : 'classic'}`}
            style={th.key ? { background: `linear-gradient(135deg, ${th.a}, ${th.b})` } : undefined}
            title={t(`theme_${th.key || 'classic'}`)} aria-label={t(`theme_${th.key || 'classic'}`)}
            disabled={needs019}
            onClick={() => save('set_chat_theme', { p_chat: chat.id, p_theme: th.key || 'default' }, { theme: th.key })}>
            {(chat.theme || null) === th.key && <Icon name="check" size={18} />}
          </button>
        ))}
      </div>
      {shopThemes.length > 0 && (
        <>
          <p className="small muted">{t('shopThemes')}</p>
          <div className="theme-grid">
            {shopThemes.map((i) => {
              const on = chat.theme === i.id;
              return (
                <button key={i.id} type="button" className={`theme-swatch ${on ? 'on' : ''}`} aria-pressed={on} title={i.name}
                  aria-label={i.owned ? i.name : `${i.name}, ${t('shopCosts', { n: i.price })}`}
                  style={{ background: `linear-gradient(135deg, ${i.colors[0]}, ${i.colors[1]})` }}
                  onClick={() => (i.owned ? save('set_chat_theme', { p_chat: chat.id, p_theme: i.id }, { theme: i.id }) : setBuying(i))}>
                  {on ? <Icon name="check" size={18} /> : !i.owned && <span className="swatch-price">{i.price}</span>}
                </button>
              );
            })}
          </div>
        </>
      )}
      {buying && <ShopItemSheet item={shop.items.find((i) => i.id === buying.id) || buying} shop={shop} onClose={() => setBuying(null)} onShop={(d) => (d ? setShop(d) : loadShop())} />}
      <div className="row between quick-row">
        <span className="small muted">{t('quickReaction')}</span>
        <button type="button" className="btn small" disabled={needs019} onClick={() => setPicking(true)}>
          <span className="quick-now"><Emoji e={chat.quick_emoji || QUICK_DEFAULT} /></span> {t('changeIt')}
        </button>
      </div>
      {picking && (
        <Suspense fallback={null}><EmojiPicker meId={me.id} selected={null} onClose={() => setPicking(false)}
          onPick={(e) => { setPicking(false); save('set_chat_emoji', { p_chat: chat.id, p_emoji: e }, { quick_emoji: e === QUICK_DEFAULT ? null : e }); }} /></Suspense>
      )}
    </div>
  );
}

// ---------------------------------------------------------------- chat info

// The photos sent in this chat, newest first; tap one to go to its message.
function ChatPhotos({ chatId, clearedId, onJump }) {
  const t = useT();
  const [list, setList] = useState(null);
  const [all, setAll] = useState(false);
  useEffect(() => {
    supabase.from('messages').select('id, image_url, additional_image_urls').eq('chat_id', chatId).gt('id', clearedId)
      .is('video', null).not('image_url', 'like', '%/stickers/%')   // stickers aren't photos (and no picture at all isn't either)
      .is('deleted_at', null).order('id', { ascending: false }).limit(all ? 90 : 9)
      .then(({ data }) => setList(data || []));
  }, [chatId, clearedId, all]);
  if (!list?.length) return null;
  return (
    <div className="chat-photos">
      <h4>{t('chatPhotos')}</h4>
      <div className="chat-photos-grid">
        {list.map((m) => <ChatPhotoTile key={m.id} m={m} onClick={() => onJump(m.id)} label={t('goToMessage')} />)}
      </div>
      {!all && list.length >= 9 && <button type="button" className="link-btn" onClick={() => setAll(true)}>{t('viewAllPhotos')}</button>}
    </div>
  );
}

function ChatPhotoTile({ m, onClick, label }) {
  const { me } = useApp();
  const url = useAttachment(m.image_url, m.expires_at ? null : me.id);
  return (
    <button type="button" className="chat-photo-tile" onClick={onClick} aria-label={label}>
      {url && <img src={url} alt="" loading="lazy" />}
      {m.additional_image_urls?.length > 0 && <span className="pill">+{m.additional_image_urls.length}</span>}
    </button>
  );
}

// who runs the group first
const memberRank = (m) => (m.creator ? 2 : m.role === 'admin' ? 1 : 0);

function ChatInfo({ chat, members, onPerson, clearedId = 0, pinnedCount = 0, onPinned, onJump = () => {}, onChanged, onEvent, onStyle, onClose }) {
  const { me } = useApp();
  const t = useT();
  const [adding, setAdding] = useState(false);
  const isGroupAdmin = chat.kind === 'group' && members.some((m) => m.profile.id === me.id && m.role === 'admin');

  const [settingTimer, setSettingTimer] = useState(false);

  async function setTimer(seconds) {
    setSettingTimer(true);
    const { error } = await supabase.rpc('set_chat_disappearing', { p_chat: chat.id, p_seconds: seconds });
    setSettingTimer(false);
    if (error) return showError(error);
    onStyle({ disappearing_seconds: seconds });
  }

  async function call(fn, args, line = null) {
    const done = onEvent(line);
    const { error } = await supabase.rpc(fn, args);
    if (error) showError(error, /not_allowed/.test(error.message) ? t('cantAdd') : null);
    done(!error);
    onChanged();
  }

  // who was asked to come in and isn't here yet (database update 193)
  const [invited, setInvited] = useState([]);
  const isGroup = chat.kind === 'group';
  const loadInvited = useCallback(async (added = null) => {
    if (!isGroup) return;
    const { data } = await supabase.rpc('group_invited', { p_chat: chat.id });
    if (!data) return;
    setInvited(data);
    const one = added && data.find((p) => p.id === added.id);
    if (one) toast(t(one.asked ? 'inv_toAdmin' : 'inv_sent', { name: one.display_name }));
  }, [chat.id, isGroup, t]);
  useEffect(() => { loadInvited(); }, [loadInvited, members.length]);
  async function answerInvited(p, yes) {
    if (p.asked) await call('answer_group_add', { p_chat: chat.id, p_profile: p.id, p_yes: yes });
    else await call('take_back_invite', { p_chat: chat.id, p_profile: p.id });
    loadInvited();
  }
  async function setApproval(on) {
    onStyle({ add_approval: on });
    const done = onEvent(null);
    const { error } = await supabase.rpc('set_group_approval', { p_chat: chat.id, p_on: on });
    if (error) { onStyle({ add_approval: !on }); showError(error); }
    done(!error);
  }

  async function rename() {
    const name = window.prompt(t('groupName'), chat.name);
    if (!name || !name.trim() || name.trim() === chat.name) return;
    const { error } = await supabase.rpc('rename_group', { p_chat: chat.id, p_name: name });
    if (error) return showError(error);
    window.location.reload();
  }

  // Group photo: admins upload one (to their own photo folder) or remove it.
  const photoInput = useRef(null);
  const [photoBusy, setPhotoBusy] = useState(false);
  const [cropping, setCropping] = useState(null);
  async function setPhoto(file) {
    setPhotoBusy(true);
    try {
      const url = file ? await uploadPhoto(me.id, file, 512, { square: true }) : null;
      const { error } = await supabase.rpc('set_group_photo', { p_chat: chat.id, p_url: url });
      if (error) return showError(error, /set_group_photo|schema cache/.test(error.message) ? t('needUpdate009') : null);
      window.location.reload();
    } catch (e) {
      showError(e);
    } finally {
      setPhotoBusy(false);
    }
  }

  async function leave() {
    if (!(await ask(t(chat.kind === 'group' ? leaveWords(me.id, members) : 'confirmHideChat')))) return;
    const { error } = await supabase.rpc('leave_chat', { p_chat: chat.id });
    if (error) return showError(error);
    window.location.hash = '#/chats';
  }

  return (
    <div className="card chat-info">
      <div className="row between">
        <h3>{chat.kind === 'group' ? chat.name : t('chatInfo')}</h3>
        <button className="icon-btn" onClick={onClose} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
      </div>
      <button type="button" className="chat-info-row" onClick={onPinned}>
        <Icon name="pushpin" size={20} /> <span className="grow">{t('pinnedMessages')}</span>
        {pinnedCount > 0 && <span className="muted">{pinnedCount}</span>} <Icon name="chevron" size={18} />
      </button>
      <ChatPhotos chatId={chat.id} clearedId={clearedId} onJump={(id) => { onClose(); onJump(id); }} />
      {chat.disappearing_seconds != null && members.length > 0 && members.every((m) => m.request_state === 'open')
        && (chat.kind !== 'group' || isGroupAdmin) && (
          <label className="row between">
            {t('disappearingMessages')}
            <select value={chat.disappearing_seconds} disabled={settingTimer} onChange={(e) => setTimer(Number(e.target.value))}>
              {chatTimerLabels.map(([seconds, label]) => <option key={seconds} value={seconds}>{t(label)}</option>)}
            </select>
          </label>
      )}
      {chat.kind === 'group' && (
        <>
          <div className="group-photo-row">
            <Avatar profile={{ display_name: chat.name, avatar_url: chat.avatar_url }} size={64} />
            {isGroupAdmin && (
              <div className="row wrap">
                <button className="btn small" disabled={photoBusy} onClick={() => photoInput.current?.click()}>
                  <Icon name="image" size={16} /> {photoBusy ? t('saving') : chat.avatar_url ? t('changeGroupPhoto') : t('addGroupPhoto')}
                </button>
                {chat.avatar_url && <button className="btn small" disabled={photoBusy} onClick={() => setPhoto(null)}>{t('removePhoto')}</button>}
                <input ref={photoInput} type="file" accept="image/*" hidden onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ''; if (f) (f.type === 'image/gif' ? setPhoto(f) : setCropping(f)); }} />
                {cropping && <PhotoCrop file={cropping} onCancel={() => setCropping(null)} onDone={(f) => { setCropping(null); setPhoto(f); }} />}
              </div>
            )}
          </div>
          <p className="small muted">{t('membersCount', { n: members.length })}</p>
          {[...members].sort((a, b) => memberRank(b) - memberRank(a)).map((m) => (
            <button key={m.profile.id} type="button" className="person member-row" onClick={() => onPerson(m.profile.id)}>
              <Avatar profile={m.profile} size={40} />
              <span className="grow">
                <strong>{m.profile.display_name} <NameBadges profile={m.profile} /></strong>
                <span className="muted small">{m.profile.id === me.id ? `${t('youWord')} · ` : ''}@{m.profile.username}</span>
              </span>
              {m.role === 'admin' && <span className={`pill${m.creator ? ' creator-pill' : ''}`}>{m.creator && <Icon name="star" size={12} />}{t(m.creator ? 'groupCreator' : 'groupAdmin')}</span>}
            </button>
          ))}
          <GroupInvited people={invited} admin={isGroupAdmin} onAnswer={answerInvited} />
          <div className="row wrap">
            <button className="btn small" onClick={() => setAdding(!adding)}>{t('addPeople')}</button>
            {isGroupAdmin && <button className="btn small" onClick={rename}>{t('renameGroup')}</button>}
          </div>
          {chat.kind === 'group' && <GroupLinkRow chat={chat.id} name={chat.name} admin={isGroupAdmin} />}
          {adding && (
            <>
              <p className="small muted">{t('groupAddHint')}</p>
              <PeoplePicker exclude={[...members.map((m) => m.profile.id), ...invited.map((p) => p.id)]}
                onPick={async (p) => { await call('add_group_member', { p_chat: chat.id, p_profile: p.id }); loadInvited(p); }} />
            </>
          )}
          {isGroupAdmin && (
            <label className="set-row group-approval">
              <span className="grow"><strong>{t('inv_approval')}</strong><small>{t(chat.add_approval ? 'inv_approvalOn' : 'inv_approvalOff')}</small></span>
              <input type="checkbox" className="switch" checked={Boolean(chat.add_approval)} onChange={(e) => setApproval(e.target.checked)} />
            </label>
          )}
        </>
      )}
      <ChatCustomize chat={chat} onStyle={onStyle} />
      <details className="nick-box" open>
        <summary>{t('nicknames')}</summary>
        {members.map((m) => (
          <div key={m.profile.id} className="person">
            <Avatar profile={m.profile} size={28} />
            <div className="grow">
              {m.profile.display_name}
              {m.nickname && <span className="muted small"> · {m.profile.real_name}</span>}
            </div>
            <button
              className="btn small"
              onClick={async () => {
                const nick = window.prompt(t('nicknamePrompt', { name: m.profile.real_name }), m.nickname || '');
                if (nick === null) return;
                const { error } = await supabase.rpc('set_chat_nickname', { p_chat: chat.id, p_profile: m.profile.id, p_nickname: nick });
                if (error) return showError(error, /function|does not exist/.test(error.message) ? t('needUpdate005') : null);
                onChanged();
              }}
            >
              <Icon name="edit" size={16} /> {t('setNickname')}
            </button>
          </div>
        ))}
      </details>
      <div className="row wrap">
        <button className="btn small danger" onClick={leave}>
          {chat.kind === 'group' ? t('leaveGroup') : t('hideChat')}
        </button>
      </div>
    </div>
  );
}
