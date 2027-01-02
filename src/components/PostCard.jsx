import { songOnly } from '../lib/songs.js';
import { SongCard } from './Song.jsx';
import { useHoverOpen } from '../lib/hoverOpen.js';
import ListLoading from './ListLoading.jsx';
import { usePin } from '../lib/pins.js';
import { LinkCard } from './LinkCard.jsx';
import { firstGroupLink, wordsBesideCard } from '../lib/groupCard.js';
import { GroupCard } from './GroupCard.jsx';
import { Fragment, useCallback, useEffect, useMemo, useRef, useState, Suspense } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { noteFollow } from '../lib/friends.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { ownerRemove } from '../lib/ownerRemove.js';
import { useT } from '../lib/i18n.jsx';
import { pastedPictures } from '../lib/pasted.js';
import { deletePhotos, uploadPhoto } from '../lib/util.js';
import { PhotoViewer } from './PhotoViewer.jsx';
import { VideoCard } from './Video.jsx';
import { files } from '../lib/files.js';
import { Avatar, NameBadges, ProfileLink } from './Bits.jsx';
import { ask, askText, showError, toast, toastAction } from '../lib/feedback.jsx';
import { MentionInput, MentionText } from './Mentions.jsx';
import { Icon } from './Icons.jsx';
import { PostTalk } from './FeedCards.jsx';
import { takeComment } from '../lib/commentNotes.js';
import { QUICK_EMOJIS, addQuick, showQuick } from '../lib/quickEmojis.js';
import { noteTalk, talkDone } from '../lib/feedTalk.js';
import { SendPostSheet } from './SendPost.jsx';
import { GiftSheet } from './GiftSheet.jsx';
import { CollectionSheet } from './Saved.jsx';
import Poll from './Poll.jsx';
import { mutedMatch, useMutedWords } from '../lib/mutedWords.js';
import { AUDIENCES, REACH_LEVELS, audienceIcon, loadPost, reactionEmoji, reactionLabel, startQuote } from '../lib/posts.js';
import { useReactionSet, toKind } from '../lib/reactions.js';
import { lazyPage } from '../lib/lazyPage.js';
import { rememberShape, shapeOf } from '../lib/photoShapes.js';
import { holdPhotos } from '../lib/dataSaver.js';
import { Emoji } from '../lib/emoji.jsx';
import { watchPost } from '../lib/views.js';

const EmojiPicker = lazyPage(() => import('./EmojiPicker.jsx'), 'EmojiPicker'); // all the emoji: only when opened

export default function PostCard({ post, pinned, onPin, onChanged, startOpen = false, repostedBy = null, canModerate = false, group = null, canFollow = false, followsMe = false, onFollowed, onHide = null, onSnooze = null, onInterest = null, preview = false }) {
  const { me, can, staff } = useApp();
  const isOwner = staff?.role === 'owner';
  const t = useT();
  const reactSet = useReactionSet(me?.id);
  const [open, setOpen] = useState(startOpen);
  const [menu, setMenu] = useState(false);
  // who can comment (086): read when your own post's menu opens
  const [whoComments, setWhoComments] = useState(null);
  const [editText, setEditText] = useState(null); // editing the post's text
  const [edited, setEdited] = useState(null); // the saved edit, until the feed reloads
  const [busy, setBusy] = useState(false);
  const [picker, setPicker] = useState(false);
  const hoverPicker = useHoverOpen(setPicker);
  const [gifting, setGifting] = useState(false);
  const [gifts, setGifts] = useState(post.giftCoins || 0);
  useEffect(() => setGifts(post.giftCoins || 0), [post.giftCoins]);
  const [allEmojis, setAllEmojis] = useState(false); // the + : every emoji
  const closeAllEmojis = useCallback(() => setAllEmojis(false), []);
  const [repostMenu, setRepostMenu] = useState(false);
  const [sending, setSending] = useState(false);
  const [whoReacted, setWhoReacted] = useState(false);
  const [shareUrl, setShareUrl] = useState(null);
  const [local, setLocal] = useState(null); // instant feedback before the reload
  // fresh numbers from the server replace the instant feedback
  useEffect(() => { setLocal(null); }, [post.likeCount, post.myReaction]);
  // saved by you (private): shown at once, then kept in step with the list
  const [mark, setMark] = useState({ id: post.bookmarkId, collection: post.collection });
  useEffect(() => { setMark({ id: post.bookmarkId, collection: post.collection }); }, [post.bookmarkId, post.collection]);
  const [collecting, setCollecting] = useState(false);
  const [following, setFollowing] = useState(false);
  const holdTimer = useRef(null);
  const cardRef = useRef(null);
  useEffect(() => (preview ? undefined : watchPost(cardRef.current, post.id)), [post.id, preview]);

  const menuRef = useDismiss(menu, useCallback(() => setMenu(false), []));
  const repostRef = useDismiss(repostMenu, useCallback(() => setRepostMenu(false), []));
  const pickerRef = useDismiss(picker, useCallback(() => setPicker(false), []));
  const mine = !preview && post.author_id === me.id; // preview: "View as", so not as its author
  const reaction = local ? local.reaction : post.myReaction;
  const likeCount = local ? local.count : post.likeCount;
  const top = reaction && !post.topReactions.includes(reaction) ? [reaction, ...post.topReactions].slice(0, 3) : post.topReactions;
  const canRepost = post.audience === 'public' && !post.community_id;

  const [hop, setHop] = useState(null); // the heart jumps only when you tapped it, never while the page loads
  async function react(kind) {
    setPicker(false);
    if (busy) return;
    setBusy(true);
    const prev = reaction;
    const next = prev === kind ? null : kind;
    setHop(next ? 'in' : 'out');
    setLocal({ reaction: next, count: likeCount + (prev ? -1 : 0) + (next ? 1 : 0) });
    let res;
    if (!next) res = await supabase.from('likes').delete().match({ post_id: post.id, user_id: me.id });
    else if (prev) res = await supabase.from('likes').update({ kind: next }).match({ post_id: post.id, user_id: me.id });
    else res = await supabase.from('likes').insert({ post_id: post.id, user_id: me.id, kind: next });
    // before database update 006 there is only "like"
    if (res.error && /kind/.test(res.error.message) && next && !prev) {
      res = await supabase.from('likes').insert({ post_id: post.id, user_id: me.id });
    }
    setBusy(false);
    if (res.error) { setLocal(null); return showError(res.error); }
    onChanged();
  }

  const lastTap = useRef(0);
  const [burst, setBurst] = useState(0);
  const [held, setHeld] = useState(holdPhotos);
  const [history, setHistory] = useState(false);
  function photoTap(e) {
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    const now = Date.now();
    if (now - lastTap.current < 320) {
      lastTap.current = 0;
      clearTimeout(openTimer.current);
      setBurst((n) => n + 1);
      if (!reaction) react('love');
    } else {
      // one tap opens it, once it's sure that no second one follows
      lastTap.current = now;
      const n = e.target.closest?.('[data-photo]')?.dataset.photo;
      clearTimeout(openTimer.current);
      if (n !== undefined) openTimer.current = setTimeout(() => setViewing(Number(n)), 320);
    }
  }
  const openTimer = useRef(null);
  useEffect(() => () => clearTimeout(openTimer.current), []);
  const [viewing, setViewing] = useState(null); // the photo open full screen (its number)

  async function toggleSave() {
    setMenu(false);
    if (busy) return;
    setBusy(true);
    const row = { profile_id: me.id, post_id: post.id };
    let id = null;
    let error;
    if (mark.id) ({ error } = await supabase.from('post_bookmarks').delete().match(row));
    else {
      let data;
      ({ data, error } = await supabase.from('post_bookmarks').insert(row).select('id').single());
      // already saved, on your phone for example
      if (error?.code === '23505') ({ data, error } = await supabase.from('post_bookmarks').select('id').match(row).single());
      id = data?.id;
    }
    setBusy(false);
    if (error) return showError(error);
    setMark({ id, collection: null });
    onChanged({ saved: { id: post.id, bookmarkId: id, collection: null } });
    if (id) toastAction(t('postSaved'), t('addToCollection'), () => setCollecting(true));
    else toast(t('postUnsaved'));
  }

  async function toggleRepost() {
    setRepostMenu(false);
    if (busy) return;
    setBusy(true);
    const { error } = post.repostedByMe
      ? await supabase.from('reposts').delete().match({ post_id: post.id, profile_id: me.id })
      : await supabase.from('reposts').insert({ post_id: post.id, profile_id: me.id });
    setBusy(false);
    if (error) return showError(error);
    toast(post.repostedByMe ? t('undoRepost') : t('reposted'));
    onChanged();
  }

  // A link anyone can open: the phone's share sheet where there is one, else copy it.
  async function shareLink() {
    setMenu(false);
    const url = `${window.location.origin}${window.location.pathname}#/p/${post.id}`;
    if (navigator.share && window.matchMedia('(pointer: coarse)').matches) {
      try { await navigator.share({ url }); return; } catch (e) { if (e?.name === 'AbortError') return; }
    }
    try { await navigator.clipboard.writeText(url); toast(t('linkCopied')); } catch { setShareUrl(url); }
  }

  async function remove() {
    setMenu(false);
    if (viewAs) {
      if (!(await ask(t('ownRemoveThing'), { confirm: t('remove') }))) return;
      const failed = await ownerRemove('post', post.id);
      return failed ? showError(failed) : onChanged({ removed: post.id });
    }
    // Your own posts (and group admins) delete directly; staff use the logged moderation function,
    // which also tells the author why.
    const asStaff = !mine && !canModerate && can('content.remove');
    let reason = '';
    if (asStaff) {
      reason = await askText(t('adm_removePostAsk'), { placeholder: t('adm_reasonShown'), danger: true, confirm: t('adm_remove') });
      if (reason === null) return;
    } else if (!(await ask(t('confirmDeletePost')))) return;
    const { error } = asStaff
      ? await supabase.rpc('mod_remove_post', { p_post: post.id, p_reason: reason })
      : await supabase.from('posts').delete().eq('id', post.id);
    if (error) return showError(error);
    if (post.video) files.videosEnded([post.video.name]);
    if (mine && post.image_url) await deletePhotos(me.id, [post.image_url, ...(post.additional_image_urls || [])]);
    onChanged({ removed: post.id });
  }

  useEffect(() => {
    if (!menu || post.author_id !== me.id) return;
    supabase.from('posts').select('who_can_comment').eq('id', post.id).maybeSingle()
      .then(({ data }) => setWhoComments(data?.who_can_comment || 'everyone'));
  }, [menu, post.id, post.author_id, me.id]);

  async function setComments(who) {
    setMenu(false);
    const { error } = await supabase.rpc('set_post_comments', { p_post: post.id, p_who: who });
    if (error) return showError(error);
    setWhoComments(who);
    toast(who === 'off' ? t('commentsTurnedOff') : t('saved'));
    onChanged();
  }

  async function options(args, done) {
    setMenu(false);
    const { error } = await supabase.rpc('set_post_options', { p_post: post.id, ...args });
    if (error) return showError(error, /function|does not exist/i.test(error.message) ? t('needUpdate006') : null);
    if (done) toast(done);
    onChanged();
  }

  async function boost(n) {
    setMenu(false);
    const { error } = await supabase.rpc('set_post_boost', { p_post: post.id, p_boost: n });
    if (error) return showError(error);
    toast(t('saved'));
    onChanged();
  }

  async function saveEdit() {
    const body = (editText || '').trim();
    if (!body && !post.image_url) return;
    let reason = null;
    if (!mine) {
      // the owner corrects someone's post: the reason is optional, and the author gets a notice
      reason = await askText(t('ownerEditWhy'), { placeholder: t('ownerEditReason'), confirm: t('save') });
      if (reason === null) return;
    }
    const { error } = mine
      ? await supabase.from('posts').update({ body }).eq('id', post.id)
      : await supabase.rpc('owner_edit_post', { p_post: post.id, p_body: body, p_reason: reason.trim().length >= 3 ? reason : 'No reason given' });
    if (error) return showError(error, /edited_at|permission denied|policy/i.test(error.message) ? t('needUpdate022') : null);
    setEdited(body);
    setEditText(null);
    toast(t('saved'));
    onChanged();
  }

  async function report() {
    setMenu(false);
    const reason = await askText(t('reportPrompt'));
    if (reason === null) return;
    const { error } = await supabase
      .from('reports')
      .insert({ reporter: me.id, post_id: post.id, reason: reason.slice(0, 300) });
    (error ? showError(error) : toast(t('reportThanks')));
  }

  async function block() {
    setMenu(false);
    if (!(await ask(t('confirmBlock', { name: post.author.display_name })))) return;
    const { error } = await supabase.from('blocks').insert({ blocker: me.id, blocked: post.author_id });
    if (error) return showError(error);
    onChanged({ blocked: post.author_id });
  }

  // Hold the like button (or hover on a computer) to pick a reaction.
  const holdStart = () => { holdTimer.current = setTimeout(() => setPicker(true), 380); };
  const holdEnd = () => clearTimeout(holdTimer.current);

  async function follow() {
    setFollowing(true);
    const { error } = await supabase.from('follows').insert({ follower: me.id, followee: post.author_id });
    setFollowing(false);
    if (error) { showError(error.code === '42501' ? t('cantFollow') : error); return; }
    noteFollow(post.author_id, 'following');
    toastAction(t('nowFollowing', { name: post.author.display_name }), t('undo'), async () => {
      const { error: still } = await supabase.from('follows').delete().eq('follower', me.id).eq('followee', post.author_id);
      if (still) showError(still); else noteFollow(post.author_id, null);
    });
    onFollowed?.();
  }

  return (
    <article className="card post" ref={cardRef}>
      {pinned && <div className="repost-line"><Icon name="pushpin" size={14} /> {t('pinnedPost')}</div>}
      {repostedBy && (
        <div className="repost-line">
          <Icon name="repost" size={14} /> {repostedBy.id === me.id ? t('youReposted') : t('nameReposted', { name: repostedBy.display_name })}
        </div>
      )}
      <div className="row top">
        <div className="post-face">
          <ProfileLink profile={post.author}>
            <Avatar profile={post.author} size={38} />
          </ProfileLink>
          {canFollow && !mine && (
            <button type="button" className="follow-plus" disabled={following} onClick={follow} title={t(followsMe ? 'followBack' : 'follow')} aria-label={`${t(followsMe ? 'followBack' : 'follow')}: ${post.author.display_name}`}>
              <span><Icon name="plus" size={12} strokeWidth={3} /></span>
            </button>
          )}
        </div>
        <div className="grow">
          <div className="post-head">
            <div className="post-who" style={{ minWidth: 0, overflowWrap: 'anywhere' }}>
              <div className="name-line">
                <ProfileLink profile={post.author}>
                  <strong>{post.author.display_name}</strong>
                </ProfileLink>
                <NameBadges profile={post.author} />
                {group && (
                  <>
                    <Icon name="chevron" size={14} className="in-group-arrow" />
                    <a className="in-group" href={`#/g/${group.slug}`} title={t('postedInGroup', { name: group.name })}>{group.name}</a>
                  </>
                )}
                <span className="meta-in muted">
                  <span className="handle">@{post.author.username}</span>
                  <span className="when">· {t.ago(post.created_at)}</span>
                </span>
                {(post.editedAt || edited !== null) && <button type="button" className="link-btn edited-btn" onClick={() => setHistory(true)}>{t('edited')}</button>}
                {post.audience !== 'public' && <span className="aud muted" title={t(`aud_${post.audience}`)}><Icon name={audienceIcon(post.audience)} size={13} /></span>}
                {post.hidden && mine && <span title={t('hiddenFromProfile')}><Icon name="eye" size={13} /></span>}
              </div>
            </div>
            <div className="menu-wrap" ref={menuRef}>
              <button className="icon-btn" aria-label={t('postOptions')} onClick={() => setMenu(!menu)}><Icon name="more" size={20} /></button>
              {menu && (
                <div className="menu">
                  <button onClick={shareLink}><Icon name="link" size={18} /> {t('shareLink')}</button>
                  {!mine && !post.author?.is_bot && <button onClick={() => { setMenu(false); setGifting(true); }}><Icon name="coins" size={18} /> {t('giftCoins')}</button>}
                  {mark.id && <button onClick={() => { setMenu(false); setCollecting(true); }}><Icon name="plus" size={18} /> {t(mark.collection ? 'moveCollection' : 'addToCollection')}</button>}
                  {mine && !post.community_id && (
                    <>
                      <div className="menu-label">{t('whoCanSee')}</div>
                      {AUDIENCES.filter((a) => a !== 'custom').map((a) => (
                        <button key={a} className={post.audience === a ? 'on' : ''} onClick={() => options({ p_audience: a }, t('saved'))}>
                          <Icon name={audienceIcon(a)} size={18} /> {t(`aud_${a}`)}
                        </button>
                      ))}
                      <button onClick={() => options({ p_hidden: !post.hidden }, post.hidden ? t('shownOnProfile') : t('hiddenFromProfileDone'))}>
                        <Icon name="eye" size={18} /> {post.hidden ? t('showOnProfile') : t('hideFromProfile')}
                      </button>
                    </>
                  )}
                  {mine && onPin && <button onClick={() => { setMenu(false); onPin(); }}><Icon name="pushpin" size={18} /> {t(pinned ? 'unpinItem' : 'pinProfile')}</button>}
                  {mine && (
                    <>
                      <div className="menu-label">{t('whoCanComment')}</div>
                      {['everyone', 'friends', 'off'].map((w) => (
                        <button key={w} className={whoComments === w ? 'on' : ''} disabled={!whoComments} onClick={() => setComments(w)}>
                          <Icon name={w === 'everyone' ? 'globe' : w === 'friends' ? 'friends' : 'lock'} size={18} /> {t(`comments_${w}`)}
                        </button>
                      ))}
                    </>
                  )}
                  {(mine || isOwner) && <button onClick={() => { setMenu(false); setEditText(edited ?? post.body ?? ''); }}><Icon name="pen" size={18} /> {t(mine ? 'editPost' : 'ownerEdit')}</button>}
                  {can('content.boost') && (
                    <>
                      <div className="menu-label">{t('reachLabel')}</div>
                      {REACH_LEVELS.map((v) => (
                        <button key={v} className={(post.boost ?? 1) === v ? 'on' : ''} onClick={() => boost(v)}>
                          <Icon name="star" size={18} /> {t(`reach_${String(v).replace('.', '')}`)}
                        </button>
                      ))}
                    </>
                  )}
                  {(mine || can('content.remove') || canModerate || viewAs) && <button className="danger-text" onClick={remove}><Icon name="trash" size={18} /> {t('deletePost')}</button>}
                  {!mine && onInterest && (
                    <>
                      <button onClick={() => { setMenu(false); onInterest(1); }}><Icon name="thumbUp" size={18} /> {t('interested')}</button>
                      <button onClick={() => { setMenu(false); onInterest(-1); }}><Icon name="thumbDown" size={18} /> {t('notInterested')}</button>
                    </>
                  )}
                  {!mine && onHide && <button onClick={() => { setMenu(false); onHide(); }}><Icon name="eye" size={18} /> {t('hidePost')}</button>}
                  {!mine && onSnooze && <button onClick={() => { setMenu(false); onSnooze(); }}><Icon name="clock" size={18} /> {t('snoozeName', { name: post.author.display_name })}</button>}
                  {!mine && <button onClick={report}><Icon name="flag" size={18} /> {t('reportPost')}</button>}
                  {!mine && <button onClick={block}><Icon name="close" size={18} /> {t('blockName', { name: post.author.display_name })}</button>}
                </div>
              )}
            </div>
          </div>
          <PostExtras post={post} />
          {editText !== null ? (
            <div className="post-edit">
              <textarea className="input" rows={3} maxLength={5000} autoFocus value={editText} onChange={(e) => setEditText(e.target.value)} />
              <div className="row gap">
                <button className="btn small primary" disabled={!editText.trim() && !post.image_url} onClick={saveEdit}>{t('save')}</button>
                <button className="btn small ghost" onClick={() => setEditText(null)}>{t('cancel')}</button>
              </div>
            </div>
          ) : postWords(post, edited ?? post.body) && <PostBody text={postWords(post, edited ?? post.body)} />}
          {editText === null && cardOnly(post) && <LinkCard text={edited ?? post.body} />}
          {post.poll && <Poll postId={post.id} poll={post.poll} />}
          {post.song && <SongCard song={post.song} id={`post/${post.id}`} />}
          {/* a photo, and what stands under it, starts at the left edge (the owner's wish, 2 Jan 2027) */}
          <div className={post.image_url ? 'post-from-edge' : undefined}>
          {post.image_url && held && (
            <button type="button" className="photo-held" onClick={() => setHeld(false)}>
              <Icon name="image" size={22} />
              <span>{post.additional_image_urls?.length ? t('loadPhotos', { n: post.additional_image_urls.length + 1 }) : t('loadPhoto')}</span>
            </button>
          )}
          {post.video && !held && <VideoCard video={post.video} cover={post.image_url} until auto />}
          {post.image_url && !post.video && !held && (
            // double-tap (or double-click) a photo to love it, like the app
            <div className="post-img-wrap" onPointerUp={photoTap}>
              <div className={post.additional_image_urls?.length ? 'post-photo-gallery' : undefined}
                tabIndex={post.additional_image_urls?.length ? 0 : undefined}
                aria-label={post.additional_image_urls?.length ? t('photosLabel') : undefined}>
                {[post.image_url, ...(post.additional_image_urls || [])].map((url, n) => (
                  <img key={url} data-photo={n} className="post-img" src={url} alt="" loading="lazy" decoding="async" draggable="false"
                    style={{ aspectRatio: Math.min(2.4, Math.max(0.8, shapeOf(url) || 1.33)) }}
                    onLoad={(e) => { const { naturalWidth: w, naturalHeight: h } = e.currentTarget; if (w && h) { rememberShape(url, w / h); e.currentTarget.style.aspectRatio = String(Math.min(2.4, Math.max(0.8, w / h))); } }} />
                ))}
              </div>
              {burst > 0 && <span key={burst} className="big-heart" aria-hidden="true"><Icon name="heartFilled" size={88} /></span>}
            </div>
          )}
          {viewing !== null && post.image_url && <PhotoViewer list={[post.image_url, ...(post.additional_image_urls || [])]} start={viewing} onClose={() => setViewing(null)} />}
          {editText === null && <PhotoGroup post={post} text={edited ?? post.body} />}
          {post.quoteOf && <QuotedPost id={post.quoteOf} />}
          {/* giving is in the menu; what a post got stands here, once somebody gave some */}
          {gifts > 0 && (
            <button className="post-coins" onClick={() => setGifting(true)} title={t(mine ? 'giftYours' : 'giftCoins')}><Icon name="coins" size={17} /> {t(gifts === 1 ? 'giftOne' : 'giftMany', { n: t.num(gifts) })}</button>
          )}
          <div className="post-actions">
            <div className="react-wrap" ref={pickerRef} {...hoverPicker}>
              {picker && (
                <div className="react-picker" role="menu">
                  {reactSet.map(({ kind: k, emoji: e }) => (
                    <button key={k} className={reaction === k ? 'on' : ''} title={reactionLabel(t, k)} aria-label={reactionLabel(t, k)} onClick={() => react(k)}><Emoji e={e} /></button>
                  ))}
                  <button type="button" className="rx-more" title={t('ep_more')} aria-label={t('ep_more')} onClick={() => { setPicker(false); setAllEmojis(true); }}><Icon name="plus" size={16} /></button>
                </div>
              )}
              {allEmojis && (
                <Suspense fallback={null}><EmojiPicker meId={me?.id} selected={reaction ? reactionEmoji(reaction) : null} onClose={closeAllEmojis} onPick={(e) => react(toKind(e))} /></Suspense>
              )}
              <button
                className={`action ${reaction ? `reacted r-${reaction}` : ''}`}
                onClick={() => react(reaction || 'love')}
                onPointerDown={holdStart}
                onPointerUp={holdEnd}
                onPointerLeave={holdEnd}
                onPointerCancel={holdEnd}
                onContextMenu={(e) => e.preventDefault()}
                aria-label={reactionLabel(t, reaction || 'love')}
                aria-pressed={Boolean(reaction)}
              >
                <span key={hop && `${reaction}`} className={`react-heart ${hop ? `hop-${hop}` : ''}`}>
                  {reaction && reaction !== 'love' ? <span className="r-emoji"><Emoji e={reactionEmoji(reaction)} /></span>
                    : <Icon name={reaction ? 'heartFilled' : 'heart'} size={22} /> /* always the heart: your quick reaction is for chats */}
                </span>
              </button>
              {/* the count sits right next to the heart, as in the app */}
              {likeCount > 0 && (
                <button className="reaction-count" onClick={() => setWhoReacted(true)} aria-label={t('whoReacted')}>
                  {t.short(likeCount)}
                </button>
              )}
            </div>
            <button className="action" onClick={() => setOpen(!open)} aria-expanded={open} aria-label={t('comments')}>
              <Icon name="comment" size={22} /> {post.commentCount > 0 && t.short(post.commentCount)}
            </button>
            <div className="menu-wrap action-menu" ref={repostRef}>
              <button
                className={`action ${post.repostedByMe ? 'reposted' : ''}`}
                onClick={() => setRepostMenu(!repostMenu)}
                aria-expanded={repostMenu}
                aria-label={t('repost')}
                disabled={!canRepost}
                title={canRepost ? t('repost') : t('cantRepostFriends')}
              >
                <Icon name="repost" size={22} /> {post.repostCount > 0 && t.short(post.repostCount)}
              </button>
              {repostMenu && (
                <div className="menu menu-left">
                  <button onClick={toggleRepost}><Icon name="repost" size={18} /> {post.repostedByMe ? t('undoRepost') : t('repost')}</button>
                  <button onClick={() => { setRepostMenu(false); startQuote(post.id); }}>
                    <Icon name="pen" size={18} /> {t('quotePost')}
                  </button>
                </div>
              )}
            </div>
            <button className="action" onClick={() => setSending(true)} aria-label={t('sendPost')} title={t('sendPost')}>
              <Icon name="send" size={22} />
            </button>
            {sending && <SendPostSheet post={post} onClose={() => setSending(false)} />}
            <button className="action" onClick={toggleSave} aria-pressed={Boolean(mark.id)} aria-label={t(mark.id ? 'unsavePost' : 'savePost')} title={t(mark.id ? 'unsavePost' : 'savePost')}>
              <Icon name={mark.id ? 'bookmarkFilled' : 'bookmark'} size={22} />
            </button>
            {gifting && <GiftSheet post={post} mine={mine} onTotal={setGifts} onClose={() => setGifting(false)} />}
            {/* other reactions (haha, wow…) as small emojis at the far right */}
            {likeCount > 0 && top.some((k) => k !== 'love') && (
              // shown only when they fit whole: a narrow phone with big numbers has no room left
              <div className="reaction-room">
                <i />
                <button className="reaction-others" onClick={() => setWhoReacted(true)} aria-label={t('whoReacted')}>
                  {top.filter((k) => k !== 'love').map((k) => <span key={k}><Emoji e={reactionEmoji(k)} /></span>)}
                </button>
              </div>
            )}
          </div>
          {!open && <PostTalk post={post} feed={Boolean(onHide)} {...talkDone(me.id, post.id)} onComments={() => setOpen(true)} />}
          {open && <Comments postId={post.id} postAuthor={post.author_id || post.author?.id} authorName={post.author?.display_name} onChanged={onChanged} write={!startOpen && !post.commentCount} />}
          </div>
        </div>
      </div>
      {history && <EditHistory postId={post.id} current={edited ?? post.body} onClose={() => setHistory(false)} />}
      {shareUrl && (
        <div className="modal-backdrop" onClick={() => setShareUrl(null)}>
          <div className="modal card" role="dialog" aria-modal="true" aria-label={t('shareLink')} onClick={e => e.stopPropagation()} onKeyDown={e => { if (e.key === 'Escape') setShareUrl(null); }}>
            <h3>{t('shareLink')}</h3>
            <input aria-label={t('shareLink')} value={shareUrl} readOnly autoFocus onFocus={e => e.target.select()} style={{ width: '100%', marginBlock: 12 }} />
            <div className="row end gap">
              <button type="button" className="btn" onClick={() => setShareUrl(null)}>{t('cancel')}</button>
            </div>
          </div>
        </div>
      )}
      {collecting && (
        <CollectionSheet postId={post.id} current={mark.collection} onClose={() => setCollecting(false)}
          onMoved={(to) => { setMark((m) => ({ ...m, collection: to })); onChanged({ saved: { id: post.id, bookmarkId: mark.id, collection: to } }); }} />
      )}
      {whoReacted && <ReactionsList postId={post.id} onClose={() => setWhoReacted(false)} />}
    </article>
  );
}

// "feeling happy · at Dhaka · with Rafi and Nadia"
function PostExtras({ post }) {
  const t = useT();
  if (!post.feeling && !post.location && !post.tagged?.length) return null;
  return (
    <p className="post-extras muted small">
      {post.feeling && <span><Icon name="star" size={13} /> {t('feelingWord', { what: post.feeling })}</span>}
      {post.location && <span><Icon name="pin" size={13} /> {post.location}</span>}
      {post.tagged?.length > 0 && (
        <span>
          <Icon name="tag" size={13} /> {t('withWord')}{' '}
          {post.tagged.map((p, i) => (
            <Fragment key={p.id}>
              {i > 0 && (i === post.tagged.length - 1 ? ` ${t('andWord')} ` : ', ')}
              <a className="link" href={`#/u/${encodeURIComponent(p.username)}`}>{p.display_name}</a>
            </Fragment>
          ))}
        </span>
      )}
    </p>
  );
}

// The post being quoted, shown small inside the new post.
export function QuotedPost({ id }) {
  const t = useT();
  const [p, setP] = useState(undefined);
  useEffect(() => { loadPost(id).then(setP).catch(() => setP(null)); }, [id]);
  if (p === undefined) return (
    <div className="quoted" role="status" aria-label={t('loading')} aria-busy="true">
      <div aria-hidden="true" style={{ display: 'grid', gap: 8 }}>
        <div className="row" style={{ gap: 8 }}>
          <div style={{ width: 20, height: 20, borderRadius: '50%', background: 'currentColor', opacity: 0.09, flexShrink: 0 }} />
          <div style={{ width: '45%', height: 10, borderRadius: 5, background: 'currentColor', opacity: 0.09 }} />
        </div>
        <div style={{ width: '85%', height: 12, borderRadius: 6, background: 'currentColor', opacity: 0.09 }} />
        <div style={{ width: '60%', height: 12, borderRadius: 6, background: 'currentColor', opacity: 0.09 }} />
      </div>
    </div>
  );
  if (!p) return <div className="quoted muted small">{t('postGone')}</div>;
  return (
    <a className="quoted" href={`#/p/${p.id}`}>
      <div className="row">
        <Avatar profile={p.author} size={20} />
        <strong className="small">{p.author.display_name}</strong>
        <span className="muted small">@{p.author.username} · {t.ago(p.created_at)}</span>
      </div>
      {p.body && <p className="small clamp-4" style={{ overflowWrap: 'anywhere' }}>{p.body}</p>}
      {p.image_url && <img src={p.image_url} alt="" loading="lazy" decoding="async" style={{ aspectRatio: Math.min(2.4, Math.max(0.8, shapeOf(p.image_url) || 1.33)), objectFit: 'contain' }} onLoad={e => { const { naturalWidth, naturalHeight } = e.currentTarget; if (naturalWidth && naturalHeight) rememberShape(p.image_url, naturalWidth / naturalHeight); }} />}
    </a>
  );
}

// Who reacted to a post, or to a comment (given: its reactions), with a tab per reaction.
function ReactionsList({ postId, given, onClose }) {
  const t = useT();
  const [rows, setRows] = useState(null);
  const [tab, setTab] = useState('all');
  useEffect(() => {
    if (given) {
      supabase.from('profiles').select('id, username, display_name, avatar_url, verified, is_bot').in('id', given.map((r) => r.profile_id)).then(({ data, error }) => {
        if (error) { showError(error); return onClose(); }
        const people = new Map(data.map((p) => [p.id, p]));
        setRows(given.filter((r) => people.has(r.profile_id)).map((r) => ({ ...people.get(r.profile_id), profile_id: r.profile_id, kind: r.emoji })));
      });
      return;
    }
    supabase.rpc('post_reactions', { p_post: postId }).then(async ({ data, error }) => {
      if (!error) return setRows(data || []);
      // before database update 006
      const { data: old } = await supabase.from('likes').select('created_at, profile:profiles!likes_user_id_fkey(id, username, display_name, avatar_url, verified)').eq('post_id', postId);
      setRows((old || []).filter((x) => x.profile).map((x) => ({ ...x.profile, profile_id: x.profile.id, kind: 'love' })));
    });
  }, [postId]);
  const kinds = rows ? [...new Set(rows.map((r) => r.kind))] : [];
  const shown = rows?.filter((r) => tab === 'all' || r.kind === tab) || [];
  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={t('whoReacted')}>
        <div className="row between">
          <h3>{t('whoReacted')}</h3>
          <button className="icon-btn" onClick={onClose} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
        </div>
        <div className="segmented small-seg">
          <button className={tab === 'all' ? 'on' : ''} onClick={() => setTab('all')}>{t('allWord')} {rows?.length || ''}</button>
          {kinds.map((k) => (
            <button key={k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}><Emoji e={reactionEmoji(k)} /> {rows.filter((r) => r.kind === k).length}</button>
          ))}
        </div>
        {!rows && <ListLoading />}
        {shown.map((r) => (
          <a key={r.profile_id} className="person" href={`#/u/${encodeURIComponent(r.username)}`} onClick={onClose}>
            <span className="avatar-react">
              <Avatar profile={{ id: r.profile_id, display_name: r.display_name, avatar_url: r.avatar_url }} size={36} />
              <span className="mini-react"><Emoji e={reactionEmoji(r.kind)} /></span>
            </span>
            <span className="grow react-who">
              <span className="react-name"><strong>{r.display_name}</strong><NameBadges profile={r} /></span>
              <span className="muted small">@{r.username}</span>
            </span>
          </a>
        ))}
      </div>
    </div>
  );
}

// What a post said before each edit (database update 083), newest first.
function EditHistory({ postId, current, onClose }) {
  const t = useT();
  const [rows, setRows] = useState(null);
  useEffect(() => {
    supabase.from('post_edits').select('*').eq('post_id', postId).order('id', { ascending: false })
      .then(({ data, error }) => { if (error) { showError(error); onClose(); } else setRows(data || []); });
  }, [postId]); // eslint-disable-line react-hooks/exhaustive-deps
  return (
    <div className="modal-back" onClick={onClose}>
      <div className="modal card" onClick={(e) => e.stopPropagation()} role="dialog" aria-label={t('editHistory')}
        onKeyDown={(e) => { if (e.key === 'Escape') onClose(); }}>
        <div className="row between">
          <h3>{t('editHistory')}</h3>
          <button className="icon-btn" onClick={onClose} aria-label={t('cancel')}><Icon name="close" size={20} /></button>
        </div>
        {!rows && <ListLoading />}
        {rows && (
          <div className="edit-history">
            <div className="edit-version now"><span className="muted small">{t('editNow')}</span><p>{current || t('editNoText')}</p></div>
            {rows.length === 0 && <p className="muted small">{t('editNoneKept')}</p>}
            {rows.map((r, i) => (
              <div key={r.id} className="edit-version">
                <span className="muted small">{i === rows.length - 1 ? `${t('editOriginal')} · ` : ''}{t(r.by_porch ? 'editByPorch' : 'editChanged', { when: new Date(r.replaced_at).toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' }) })}</span>
                <p>{r.body || t('editNoText')}</p>
              </div>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

const COMMENT_COLS = 'id, body, image_url, created_at, author_id, author:profiles!comments_author_id_fkey(id, username, display_name, avatar_url, is_bot, verified)';
const SHOWN_REPLIES = 2;
const REACT_NAMES = new Set(['love', 'haha', 'wow', 'sad', 'angry']);

// The comment order you last chose (until the page is reloaded).
let commentOrderChoice = 'top';

function Comments({ postId, postAuthor, authorName, onChanged, write = false }) {
  const { me, version, can } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);
  // who commented, the last one first: offered first when writing "@"
  const people = useMemo(() => (items || []).map((c) => c.author).filter((a) => a && a.id !== me.id).reverse().filter((a, n, all) => all.findIndex((x) => x.id === a.id) === n).slice(0, 12), [items, me.id]);
  const [text, setText] = useState('');
  // a photo to go with the comment you're writing: { file, url }
  const [photo, setPhoto] = useState(null);
  const takePhoto = (file) => {
    if (!file) return;
    if (!file.type.startsWith('image/')) return toast(t('err_notImage'), 'error');
    setPhoto({ file, url: URL.createObjectURL(file) });
  };
  // comments you just wrote: shown at once, faded while saving, with Retry if it failed
  const [pending, setPending] = useState([]);
  const [editing, setEditing] = useState(null);
  // the comment you are answering (replies sit under the first comment of the thread)
  const [replyTo, setReplyTo] = useState(null);
  const pin = usePin('comment', postId, me.id);
  const [openThreads, setOpenThreads] = useState(() => new Set());
  const [order, setOrder] = useState(() => commentOrderChoice);
  // comment id -> [{ profile_id, emoji }]
  const [reactions, setReactions] = useState({});
  const inputRef = useRef(null);
  const firstOne = useRef(write);
  useEffect(() => { if (firstOne.current) inputRef.current?.focus(); }, []); // nothing to read yet: ready to write
  // who can comment (086); null until known
  const [who, setWho] = useState('everyone');
  const [allowed, setAllowed] = useState(true);
  useEffect(() => {
    supabase.from('posts').select('who_can_comment').eq('id', postId).maybeSingle()
      .then(({ data }) => setWho(data?.who_can_comment || 'everyone'));
    supabase.rpc('comment_allowed', { p_post: postId, p_author: me.id })
      .then(({ data, error }) => setAllowed(error ? true : data !== false));
  }, [postId, me.id, version]);
  const isAuthor = postAuthor === me.id;

  // `saved`: the "Posting…" copy to drop in the same step as the real comment appears (never both)
  const load = useCallback(async (saved) => {
    const q = (cols) => supabase.from('comments').select(cols).eq('post_id', postId).order('created_at', { ascending: true });
    let { data, error } = await q(`${COMMENT_COLS}, edited_at, reply_to, comment_reactions(comment_id, profile_id, emoji)`);
    // older databases: no "reply_to" (update 015) or no "edited_at" (update 008)
    if (error && /reply_to/.test(error.message)) ({ data, error } = await q(`${COMMENT_COLS}, edited_at`));
    if (error && /edited_at/.test(error.message)) ({ data } = await q(COMMENT_COLS));
    const rows = (data || []).filter((c) => c.author);
    setItems(rows);
    if (saved) setPending((list) => list.filter((x) => x.id !== saved));
    // in the same answer: asked for afterwards, they put the comments in another order on the screen
    setReactions(Object.fromEntries(rows.map((c) => [c.id, c.comment_reactions || []])));
  }, [postId]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function save(c) {
    setPending((list) => list.map((x) => (x.id === c.id ? { ...x, failed: false } : x)));
    const failed = () => setPending((list) => list.map((x) => (x.id === c.id ? { ...x, failed: true } : x)));
    let url = c.uploaded || null;
    if (c.file && !url) {
      // the photo first; "Retry" doesn't send it a second time
      try { url = await uploadPhoto(me.id, c.file, 1400); } catch (err) { failed(); return showError(err); }
      setPending((list) => list.map((x) => (x.id === c.id ? { ...x, uploaded: url } : x)));
    }
    const row = { post_id: postId, author_id: me.id, body: c.body, ...(url && { image_url: url }) };
    let { error } = await supabase.from('comments').insert(c.reply_to ? { ...row, reply_to: c.reply_to } : row);
    // database without update 015: post it as a normal comment
    if (error && c.reply_to && /reply_to/.test(error.message)) ({ error } = await supabase.from('comments').insert(row));
    if (error) return failed();
    if (!c.reply_to) noteTalk(me.id, postId, { said: c.body.replace(/\s+/g, ' ').trim().slice(0, 140) });
    onChanged();
    await load(c.id);
  }

  async function send(e) {
    e.preventDefault();
    const body = text.trim();
    if (!ready) return;
    setText('');
    if (editing) {
      // change it on screen at once; put it back if saving fails
      const before = items;
      const id = editing;
      setEditing(null);
      setItems((list) => list.map((c) => (c.id === id ? { ...c, body, edited_at: new Date().toISOString() } : c)));
      const own = before.find((c) => c.id === id)?.author_id === me.id;
      if (!own) {
        const reason = await askText(t('ownerEditWhy'), { placeholder: t('ownerEditReason'), confirm: t('save') });
        const res = reason === null ? null : await supabase.rpc('owner_edit_comment', { p_comment: id, p_body: body, p_reason: reason.trim().length >= 3 ? reason : 'No reason given' });
        if (!res || res.error) { setItems(before); if (res) showError(res.error); }
        return;
      }
      const { data, error } = await supabase.from('comments').update({ body }).eq('id', id).select('id');
      if (error || !data?.length) { setItems(before); showError(error || new Error('not saved'), error ? null : t('needUpdate008')); }
      else if (talkDone(me.id, postId).said) noteTalk(me.id, postId, { said: null }); // the old words
      return;
    }
    const root = replyTo ? (replyTo.reply_to || replyTo.id) : null;
    const c = { id: `tmp${Date.now()}`, body, created_at: new Date().toISOString(), author_id: me.id, author: me, pending: true, reply_to: root, image_url: photo?.url || null, file: photo?.file || null };
    setPhoto(null);
    if (root) setOpenThreads((s) => new Set(s).add(root));
    setReplyTo(null);
    setPending((list) => [...list, c]);
    save(c);
  }

  function startEdit(c) {
    setReplyTo(null);
    setEditing(c.id);
    setText(c.body);
    inputRef.current?.focus();
  }

  function startReply(c) {
    setEditing(null);
    setReplyTo(c);
    // answering a reply: start with their @name, like Facebook
    if (c.reply_to && c.author_id !== me.id && c.author?.username) setText(`@${c.author.username} `);
    inputRef.current?.focus();
  }

  // From a notification: the comment it is about comes into view and lights up for a moment; "Reply" also starts answering it
  const [lit, setLit] = useState(null);
  useEffect(() => {
    if (!items) return;
    const asked = takeComment(postId);
    const c = asked && items.find((x) => x.id === asked.comment);
    if (!c) return;
    if (c.reply_to) setOpenThreads((s) => new Set(s).add(c.reply_to));
    setLit(c.id);
    if (asked.write) startReply(c);
  }, [items]);
  useEffect(() => {
    if (!lit) return undefined;
    // again once the pictures above have their place
    const show = () => document.getElementById(`comment-${lit}`)?.scrollIntoView({ block: 'center' });
    show();
    const again = setTimeout(show, 450);
    const end = setTimeout(() => setLit(null), 2600);
    return () => { clearTimeout(again); clearTimeout(end); };
  }, [lit]);

  async function react(c, emoji) {
    const list = reactions[c.id] || [];
    const mine = list.find((r) => r.profile_id === me.id);
    const next = mine?.emoji === emoji ? null : emoji;
    const before = reactions;
    const others = list.filter((r) => r.profile_id !== me.id);
    setReactions({ ...reactions, [c.id]: next ? [...others, { comment_id: c.id, profile_id: me.id, emoji: next }] : others });
    let error;
    if (!next) {
      ({ error } = await supabase.from('comment_reactions').delete().eq('comment_id', c.id).eq('profile_id', me.id));
    } else {
      // change it if it is there, otherwise add it (the database only lets the emoji change)
      const { data, error: e1 } = await supabase.from('comment_reactions').update({ emoji: next }).eq('comment_id', c.id).eq('profile_id', me.id).select('comment_id');
      error = e1;
      if (!error && !data?.length) ({ error } = await supabase.from('comment_reactions').insert({ comment_id: c.id, profile_id: me.id, emoji: next }));
    }
    if (error) {
      setReactions(before);
      showError(error, /comment_reactions/.test(error.message || '') ? t('needUpdate015') : null);
    }
  }

  async function remove(id) {
    const c = items?.find((x) => x.id === id);
    const own = c?.author_id === me.id || postAuthor === me.id;
    const asStaff = !own && can('comments.remove');
    let reason = '';
    if (viewAs) {
      if (!(await ask(t('ownRemoveThing'), { confirm: t('remove') }))) return;
    } else if (asStaff) {
      reason = await askText(t('adm_removeCommentAsk'), { placeholder: t('adm_reasonShown'), danger: true, confirm: t('adm_remove') });
      if (reason === null) return;
    } else if (!(await ask(t('confirmDeleteComment')))) return;
    const before = items;
    // replies go with the comment they answer
    setItems((list) => list.filter((x) => x.id !== id && x.reply_to !== id));
    const { error } = viewAs ? { error: await ownerRemove('comment', id) } : asStaff
      ? await supabase.rpc('mod_remove_comment', { p_comment: id, p_reason: reason })
      : await supabase.from('comments').delete().eq('id', id);
    if (error) { setItems(before); return showError(error); }
    if (c?.author_id === me.id) noteTalk(me.id, postId, { said: null });
    if (!viewAs && c?.author_id === me.id && c.image_url) deletePhotos(me.id, [c.image_url]);
    onChanged();
  }

  function addEmoji(e) {
    const box = inputRef.current;
    const [next, at] = addQuick(text, box?.selectionStart ?? text.length, box?.selectionEnd ?? text.length, e);
    setText(next);
    box?.focus();
    requestAnimationFrame(() => box?.setSelectionRange?.(at, at));
  }

  const edited = editing && items?.find((c) => c.id === editing);
  // a photo may go without words, also when its words are taken away later
  const ready = Boolean(text.trim()) || (editing ? Boolean(edited?.image_url && edited.author_id === me.id) : Boolean(photo));
  const all = [...(items || []), ...pending];
  const ids = new Set(all.map((c) => c.id));
  const repliesOf = {};
  for (const c of all) if (c.reply_to && ids.has(c.reply_to)) (repliesOf[c.reply_to] ||= []).push(c);
  // pinned first, then the chosen order; your unsent ones (no number id yet) stay at the end
  const weight = (c) => (reactions[c.id]?.length || 0) + 2 * (repliesOf[c.id]?.length || 0);
  const num = (c) => (typeof c.id === 'number' && c.id > 0 ? c.id : Number.MAX_SAFE_INTEGER);
  const tops = all.filter((c) => !c.reply_to || !ids.has(c.reply_to))
    .sort((a, b) => order === 'top' ? (weight(b) - weight(a)) || (num(a) - num(b))
      : order === 'newest' ? (num(a) === Number.MAX_SAFE_INTEGER ? -1 : num(b) === Number.MAX_SAFE_INTEGER ? 1 : num(b) - num(a))
      : 0)
    .sort((a,b) => Number(b.id === pin.id) - Number(a.id === pin.id));

  const row = (c, isReply) => (
    <CommentRow
      key={c.id}
      c={c}
      lit={lit === c.id}
      pinned={pin.id === c.id}
      onPin={me.id === postAuthor && !c.reply_to && c.id > 0 ? () => pin.toggle(c.id) : null}
      isReply={isReply}
      reactions={reactions[c.id] || []}
      canDelete={c.author_id === me.id || postAuthor === me.id || can('comments.remove') || Boolean(viewAs)}
      onReact={(e) => react(c, e)}
      onReply={() => startReply(c)}
      onEdit={() => startEdit(c)}
      onDelete={() => remove(c.id)}
      onRetry={() => save(c)}
      onDrop={() => { setPending((l) => l.filter((x) => x.id !== c.id)); if (c.uploaded) deletePhotos(me.id, [c.uploaded]); }}
    />
  );

  return (
    <div className="comments">
      {items === null && <ListLoading />}
      {(items?.length || 0) > 2 && (
        <div className="comment-order" role="group" aria-label={t('commentOrder')}>
          {['top', 'newest', 'oldest'].map((k) => (
            <button key={k} type="button" className={order === k ? 'on' : ''} aria-pressed={order === k}
              onClick={() => { setOrder(k); commentOrderChoice = k; }}>{t(`order_${k}`)}</button>
          ))}
        </div>
      )}
      {tops.map((c) => {
        const replies = repliesOf[c.id] || [];
        const open = openThreads.has(c.id);
        const shown = open ? replies : replies.slice(0, SHOWN_REPLIES);
        return (
          <Fragment key={c.id}>
            {row(c, false)}
            {shown.map((r) => row(r, true))}
            {replies.length > shown.length && (
              <button type="button" className="link-btn small comment-more" onClick={() => setOpenThreads((s) => new Set(s).add(c.id))}>
                {t('viewMoreReplies', { n: replies.length - shown.length })}
              </button>
            )}
          </Fragment>
        );
      })}
      {editing && (
        <p className="comment-editing small muted">
          <Icon name="pen" size={14} /> {t('editingComment')}
          <button type="button" className="link-btn" onClick={() => { setEditing(null); setText(''); }}>{t('cancel')}</button>
        </p>
      )}
      {replyTo && (
        <p className="comment-editing small muted">
          <Icon name="reply" size={14} /> {t('replyingTo', { name: replyTo.author?.display_name || '' })}
          <button type="button" className="link-btn" onClick={() => { setReplyTo(null); setText(''); }}>{t('cancel')}</button>
        </p>
      )}
      {who !== 'everyone' && (isAuthor || allowed) && (
        <p className="comment-editing small muted"><Icon name="lock" size={14} /> {t(who === 'off' ? 'commentsOffYou' : 'commentsFriendsOnly')}</p>
      )}
      {!allowed && !isAuthor ? (
        <p className="small muted center">{t(who === 'off' ? 'commentsOffBy' : 'commentsFriendsOf', { name: authorName || '' })}</p>
      ) : (
      <>
      {photo && !editing && (
        <div className="comment-photo-new">
          <img src={photo.url} alt={t('photo')} />
          <button type="button" onClick={() => setPhoto(null)} aria-label={t('removePhotoShort')} title={t('removePhotoShort')}><Icon name="close" size={14} /></button>
        </div>
      )}
      {!editing && showQuick(text) && (
        // (pointer down would take the keyboard away on phones)
        <div className="quick-emojis" onPointerDown={(e) => e.preventDefault()} onMouseDown={(e) => e.preventDefault()}>
          {QUICK_EMOJIS.map((e) => <button key={e} type="button" aria-label={e} onClick={() => addEmoji(e)}><Emoji e={e} /></button>)}
        </div>
      )}
      <form className="row" onSubmit={send}>
        <MentionInput
          as="input"
          ref={inputRef}
          nearby={people}
          className="grow"
          placeholder={replyTo ? t('writeReply') : t('writeComment')}
          value={text}
          maxLength={500}
          onChange={(e) => setText(e.target.value)}
          onPaste={(e) => { const got = editing ? null : pastedPictures(e); if (got) { e.preventDefault(); got.then(([f]) => takePhoto(f)); } }}
        />
        {!editing && (
          <label className="icon-btn" title={t('addPhoto')} aria-label={t('addPhoto')}>
            <Icon name="image" size={21} />
            <input type="file" accept="image/*" hidden onChange={(e) => { takePhoto(e.target.files?.[0]); e.target.value = ''; }} />
          </label>
        )}
        <button className="btn small primary" disabled={!ready}>{editing ? t('save') : t('send')}</button>
      </form>
      </>
      )}
    </div>
  );
}

// The photo of a comment: its own shape, never very tall. Click to see it whole.
function CommentPhoto({ src }) {
  const t = useT();
  const [shape, setShape] = useState(() => shapeOf(src) || 1.2);
  const [viewing, setViewing] = useState(false);
  const [allowed, setAllowed] = useState(() => !holdPhotos());
  const ratio = Math.min(1.9, Math.max(0.7, shape));
  if (!allowed) return <button type="button" className="btn small comment-photo-held" onClick={() => setAllowed(true)}><Icon name="image" size={16} /> {t('loadPhoto')}</button>;
  return (
    <>
      <button type="button" className="comment-photo" style={{ width: Math.min(240, 260 * ratio), aspectRatio: ratio }} onClick={() => setViewing(true)}>
        <img src={src} alt={t('commentPhoto')} loading="lazy" decoding="async" onLoad={(e) => {
          const { naturalWidth: w, naturalHeight: h } = e.currentTarget;
          if (w && h) { setShape(w / h); rememberShape(src, w / h); }
        }} />
      </button>
      {viewing && <PhotoViewer src={src} onClose={() => setViewing(false)} />}
    </>
  );
}

// One comment: name, text, then "Love · Reply · Edit" and a small count of reactions.
function CommentRow({ c, lit, pinned, onPin, isReply, reactions, canDelete, onReact, onReply, onEdit, onDelete, onRetry, onDrop }) {
  const { me, staff } = useApp();
  const isOwner = staff?.role === 'owner';
  const t = useT();
  const reactSet = useReactionSet(me.id);
  const [pick, setPick] = useState(false);
  const hoverPick = useHoverOpen(setPick);
  const [allEmojis, setAllEmojis] = useState(false);
  const [who, setWho] = useState(false); // who reacted
  const closeAllEmojis = useCallback(() => setAllEmojis(false), []);
  const pickRef = useDismiss(pick, () => setPick(false));
  const hold = useRef(null);
  const mine = reactions.find((r) => r.profile_id === me.id)?.emoji;
  const mutedWords = useMutedWords(me.id);
  const [reveal, setReveal] = useState(false);
  const mutedBy = c.author?.id !== me.id && !reveal ? mutedMatch(c.body, mutedWords) : null;
  const counts = {};
  for (const r of reactions) counts[r.emoji] = (counts[r.emoji] || 0) + 1;
  const top = Object.entries(counts).sort((a, b) => b[1] - a[1]).slice(0, 3).map(([k]) => k);
  const live = !c.pending;

  // hold the button (touch) to pick another reaction
  const holdStart = () => { hold.current = setTimeout(() => { hold.current = 'done'; setPick(true); }, 450); };
  const holdEnd = () => { if (hold.current && hold.current !== 'done') clearTimeout(hold.current); };

  return (
    <div id={`comment-${c.id}`} className={`comment ${lit ? 'is-lit' : ''} ${isReply ? 'is-reply' : ''} ${c.pending && !c.failed ? 'is-pending' : ''}`}>
      <ProfileLink profile={c.author}>
        <Avatar profile={c.author} size={isReply ? 24 : 28} />
      </ProfileLink>
      <div className="grow">
        <ProfileLink profile={c.author}>
          <strong className="small">{c.author.display_name}</strong>
        </ProfileLink>
        <NameBadges profile={c.author} />
        {!c.failed && <span className="muted small"> · {c.pending ? t('posting') : t.ago(c.created_at)}{c.edited_at ? ` · ${t('edited')}` : ''}</span>}
        {mutedBy
          ? <p className="comment-body muted small">{t('mutedHidden', { word: mutedBy })} <button type="button" className="link-btn" onClick={() => setReveal(true)}>{t('showAnyway')}</button></p>
          : <>
            {c.body && <p className="comment-body" style={{ overflowWrap: 'anywhere' }}><MentionText text={c.body} /></p>}
            {c.image_url && <CommentPhoto src={c.image_url} />}
          </>}
        {c.failed && (
          <p className="comment-failed small">
            <Icon name="info" size={14} /> {t('notPosted')}
            <button type="button" className="link-btn" onClick={onRetry}>{t('retry')}</button>
            <button type="button" className="link-btn muted" onClick={onDrop}>{t('remove')}</button>
          </p>
        )}
        {live && (
          <div className="comment-actions small" style={{ flexWrap: 'wrap', rowGap: 2 }}>
            <span className="comment-react" ref={pickRef} {...hoverPick}>
              {pick && (
                <span className="react-picker comment-picker" role="menu">
                  {reactSet.map(({ kind: k, emoji: e }) => (
                    <button key={k} type="button" className={mine === k ? 'on' : ''} title={reactionLabel(t, k)} aria-label={reactionLabel(t, k)} onClick={() => { setPick(false); onReact(k); }}><Emoji e={e} /></button>
                  ))}
                  <button type="button" className="rx-more" title={t('ep_more')} aria-label={t('ep_more')} onClick={() => { setPick(false); setAllEmojis(true); }}><Icon name="plus" size={14} /></button>
                </span>
              )}
              {allEmojis && (
                <Suspense fallback={null}><EmojiPicker meId={me.id} selected={mine ? reactionEmoji(mine) : null} onClose={closeAllEmojis} onPick={(e) => onReact(toKind(e))} /></Suspense>
              )}
              <button
                type="button"
                className={`link-btn ${mine ? `reacted r-${mine}` : 'muted'}`}
                style={{ minHeight: 44 }}
                onClick={() => { if (hold.current === 'done') { hold.current = null; return; } onReact(mine || 'love'); }}
                onPointerDown={holdStart}
                onPointerUp={holdEnd}
                onPointerLeave={holdEnd}
                onContextMenu={(e) => e.preventDefault()}
              >
                {/* Not reacted: a heart and "React". Reacted: your emoji and its name. */}
                {mine
                  ? `${reactionEmoji(mine)} ${REACT_NAMES.has(mine) ? t(`r_${mine}`) : ''}`.trim()
                  : <span className="comment-react-btn"><Icon name="heart" size={15} /> {t('reactToMessage')}</span>}
              </button>
            </span>
            {pinned && <small>{t('pinnedComment')}</small>}
            {onPin && <button type="button" className="link-btn" onClick={onPin}>{t(pinned ? 'unpinItem' : 'pinItem')}</button>}
            <button type="button" className="comment-reply" onClick={onReply}><Icon name="reply" size={14} /> {t('reply')}</button>
            {(c.author_id === me.id || isOwner) && <button type="button" className="link-btn muted" style={{ minHeight: 44 }} onClick={onEdit}>{t('edit')}</button>}
            {reactions.length > 0 && (
              <button type="button" className="comment-react-sum" title={t('whoReacted')} aria-label={`${t('whoReacted')}: ${reactions.length}`} onClick={() => setWho(true)}>
                {top.map((k) => <Emoji key={k} e={reactionEmoji(k)} />)} <b>{reactions.length}</b>
              </button>
            )}
            {who && <ReactionsList given={reactions} onClose={() => setWho(false)} />}
          </div>
        )}
      </div>
      {live && canDelete && (
        <button className="icon-btn small" aria-label={t('deleteComment')} onClick={onDelete}><Icon name="close" size={16} /></button>
      )}
    </div>
  );
}

// Long posts are cut short with "Show more", like Facebook.
const SHORT = 420;
/** No photo, quote or poll: a link in the words gets a card. */
const cardOnly = (post) => !post.image_url && !post.quote_of && !post.poll;
const postWords = (post, text) => (songOnly(text, post.song) ? '' : post.quote_of || post.poll ? text : wordsBesideCard(text));
/** Under a photo a group's link is a card of one line. */
function PhotoGroup({ post, text }) {
  const group = post.image_url && !post.quote_of && !post.poll ? firstGroupLink(text) : null;
  return group && <GroupCard group={group} post line />;
}

function PostBody({ text }) {
  const t = useT();
  const [full, setFull] = useState(false);
  const long = text.length > SHORT + 80 || text.split('\n').length > 9;
  if (!long || full) return <p className={'post-body'}><MentionText text={text} /></p>;
  const cut = text.split('\n').slice(0, 8).join('\n').slice(0, SHORT).replace(/\s+\S*$/, '');
  return (
    <p className="post-body">
      <MentionText text={cut} />… <button type="button" className="link-btn" onClick={() => setFull(true)}>{t('showMore')}</button>
    </p>
  );
}
