import { Fragment, useCallback, useEffect, useRef, useState } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges } from '../lib/util.js';
import { Avatar, BadgeIcons, NameBadges, ProfileLink } from './Bits.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { MentionInput, MentionText } from './Mentions.jsx';
import { Icon } from './Icons.jsx';
import { SendPostSheet } from './SendPost.jsx';
import { AUDIENCES, REACTIONS, audienceIcon, loadPost, reactionEmoji, startQuote } from '../lib/posts.js';

export default function PostCard({ post, badges, onChanged, startOpen = false, repostedBy = null, canModerate = false, group = null, canFollow = false, onFollowed }) {
  const { me, can } = useApp();
  const t = useT();
  const [open, setOpen] = useState(startOpen);
  const [menu, setMenu] = useState(false);
  const [busy, setBusy] = useState(false);
  const [picker, setPicker] = useState(false);
  const [repostMenu, setRepostMenu] = useState(false);
  const [sending, setSending] = useState(false);
  const [whoReacted, setWhoReacted] = useState(false);
  const [local, setLocal] = useState(null); // instant feedback before the reload
  // fresh numbers from the server replace the instant feedback
  useEffect(() => { setLocal(null); }, [post.likeCount, post.myReaction]);
  const [following, setFollowing] = useState(false);
  const holdTimer = useRef(null);

  const menuRef = useDismiss(menu, useCallback(() => setMenu(false), []));
  const repostRef = useDismiss(repostMenu, useCallback(() => setRepostMenu(false), []));
  const pickerRef = useDismiss(picker, useCallback(() => setPicker(false), []));
  const mine = post.author_id === me.id;
  const reaction = local ? local.reaction : post.myReaction;
  const likeCount = local ? local.count : post.likeCount;
  const top = reaction && !post.topReactions.includes(reaction) ? [reaction, ...post.topReactions].slice(0, 3) : post.topReactions;
  const canRepost = post.audience === 'public' && !post.community_id;

  async function react(kind) {
    setPicker(false);
    if (busy) return;
    setBusy(true);
    const prev = reaction;
    const next = prev === kind ? null : kind;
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
  function photoTap(e) {
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    const now = Date.now();
    if (now - lastTap.current < 320) {
      lastTap.current = 0;
      setBurst((n) => n + 1);
      if (!reaction) react('love');
    } else lastTap.current = now;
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
    try { await navigator.clipboard.writeText(url); toast(t('linkCopied')); } catch { window.prompt(t('shareLink'), url); }
  }

  async function remove() {
    setMenu(false);
    if (!(await ask(t('confirmDeletePost')))) return;
    // Your own posts (and group admins) delete directly; staff use the logged moderation function.
    const { error } = !mine && !canModerate && can('content.remove')
      ? await supabase.rpc('mod_remove_post', { p_post: post.id })
      : await supabase.from('posts').delete().eq('id', post.id);
    if (error) return showError(error);
    // Also remove the photo file when it is your own.
    if (mine && post.image_url) {
      const path = post.image_url.split('/photos/')[1];
      if (path) await supabase.storage.from('photos').remove([decodeURIComponent(path)]);
    }
    onChanged({ removed: post.id });
  }

  async function options(args, done) {
    setMenu(false);
    const { error } = await supabase.rpc('set_post_options', { p_post: post.id, ...args });
    if (error) return showError(error, /function|does not exist/i.test(error.message) ? t('needUpdate006') : null);
    if (done) toast(done);
    onChanged();
  }

  async function boost() {
    setMenu(false);
    const v = window.prompt(t('boostPrompt'), String(post.boost ?? 1));
    if (v === null) return;
    const n = Number(v);
    if (!Number.isFinite(n)) return;
    const { error } = await supabase.rpc('set_post_boost', { p_post: post.id, p_boost: n });
    if (error) return showError(error);
    toast(t('saved'));
    onChanged();
  }

  async function report() {
    setMenu(false);
    const reason = window.prompt(t('reportPrompt'));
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
    toast(t('nowFollowing', { name: post.author.display_name }));
    onFollowed?.();
  }

  return (
    <article className="card post">
      {repostedBy && (
        <div className="repost-line">
          <Icon name="repost" size={14} /> {repostedBy.id === me.id ? t('youReposted') : t('nameReposted', { name: repostedBy.display_name })}
        </div>
      )}
      <div className="row top">
        <ProfileLink profile={post.author}>
          <Avatar profile={post.author} />
        </ProfileLink>
        <div className="grow">
          <div className="post-head">
            <div className="post-who">
              <div className="name-line">
                <ProfileLink profile={post.author}>
                  <strong>{post.author.display_name}</strong>
                </ProfileLink>
                <NameBadges profile={post.author} />
                <BadgeIcons badges={badges} />
                {group && (
                  <>
                    <Icon name="chevron" size={14} className="in-group-arrow" />
                    <a className="in-group" href={`#/g/${group.slug}`} title={t('postedInGroup', { name: group.name })}>{group.name}</a>
                  </>
                )}
                {canFollow && !mine && (
                  <>
                    <span className="follow-dot" aria-hidden="true">·</span>
                    <button className="follow-link" disabled={following} onClick={follow}>{t('follow')}</button>
                  </>
                )}
              </div>
              <div className="meta-line muted small">
                <ProfileLink profile={post.author}><span className="handle">@{post.author.username}</span></ProfileLink>
                <span>· {t.ago(post.created_at)} ·</span>
                <span className="aud" title={t(`aud_${post.audience}`)}><Icon name={audienceIcon(post.audience)} size={13} /></span>
                {post.hidden && mine && <span title={t('hiddenFromProfile')}><Icon name="eye" size={13} /></span>}
              </div>
            </div>
            <div className="menu-wrap" ref={menuRef}>
              <button className="icon-btn" aria-label={t('postOptions')} onClick={() => setMenu(!menu)}><Icon name="more" size={20} /></button>
              {menu && (
                <div className="menu">
                  <button onClick={shareLink}><Icon name="link" size={18} /> {t('shareLink')}</button>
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
                  {can('content.boost') && <button onClick={boost}><Icon name="star" size={18} /> {t('boostPost')}</button>}
                  {(mine || can('content.remove') || canModerate) && <button className="danger-text" onClick={remove}><Icon name="trash" size={18} /> {t('deletePost')}</button>}
                  {!mine && <button onClick={report}><Icon name="flag" size={18} /> {t('reportPost')}</button>}
                  {!mine && <button onClick={block}><Icon name="close" size={18} /> {t('blockName', { name: post.author.display_name })}</button>}
                </div>
              )}
            </div>
          </div>
          <PostExtras post={post} />
          {post.body && <PostBody text={post.body} />}
          {post.image_url && (
            // double-tap (or double-click) a photo to love it, like the app
            <div className="post-img-wrap" onPointerUp={photoTap}>
              <img className="post-img" src={post.image_url} alt="" loading="lazy" draggable="false" />
              {burst > 0 && <span key={burst} className="big-heart" aria-hidden="true"><Icon name="heartFilled" size={88} /></span>}
            </div>
          )}
          {post.quoteOf && <QuotedPost id={post.quoteOf} />}
          <div className="post-actions">
            <div className="react-wrap" ref={pickerRef} onMouseEnter={() => window.matchMedia('(hover: hover)').matches && setPicker(true)} onMouseLeave={() => setPicker(false)}>
              {picker && (
                <div className="react-picker" role="menu">
                  {REACTIONS.map(([k, e]) => (
                    <button key={k} title={t(`r_${k}`)} aria-label={t(`r_${k}`)} onClick={() => react(k)}>{e}</button>
                  ))}
                </div>
              )}
              <button
                className={`action ${reaction ? `reacted r-${reaction}` : ''}`}
                onClick={() => react(reaction || 'love')}
                onPointerDown={holdStart}
                onPointerUp={holdEnd}
                onPointerLeave={holdEnd}
                onContextMenu={(e) => e.preventDefault()}
                aria-label={reaction ? t(`r_${reaction}`) : t('r_love')}
              >
                {reaction && reaction !== 'love' ? <span className="r-emoji">{reactionEmoji(reaction)}</span> : <Icon name={reaction ? 'heartFilled' : 'heart'} size={20} />}
              </button>
              {/* the count sits right next to the heart, as in the app */}
              {likeCount > 0 && (
                <button className="reaction-count" onClick={() => setWhoReacted(true)} aria-label={t('whoReacted')}>
                  {t.num(likeCount)}
                </button>
              )}
            </div>
            <button className="action" onClick={() => setOpen(!open)} aria-label={t('comments')}>
              <Icon name="comment" size={20} /> {post.commentCount > 0 && t.num(post.commentCount)}
            </button>
            <div className="menu-wrap action-menu" ref={repostRef}>
              <button
                className={`action ${post.repostedByMe ? 'reposted' : ''}`}
                onClick={() => setRepostMenu(!repostMenu)}
                disabled={!canRepost}
                title={canRepost ? t('repost') : t('cantRepostFriends')}
              >
                <Icon name="repost" size={20} /> {post.repostCount > 0 && t.num(post.repostCount)}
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
              <Icon name="send" size={20} />
            </button>
            {sending && <SendPostSheet post={post} onClose={() => setSending(false)} />}
            {/* other reactions (haha, wow…) as small emojis at the far right */}
            {likeCount > 0 && top.some((k) => k !== 'love') && (
              <button className="reaction-others" onClick={() => setWhoReacted(true)} aria-label={t('whoReacted')}>
                {top.filter((k) => k !== 'love').map((k) => <span key={k}>{reactionEmoji(k)}</span>)}
              </button>
            )}
          </div>
          {open && <Comments postId={post.id} postAuthor={post.author_id || post.author?.id} onChanged={onChanged} />}
        </div>
      </div>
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
  if (p === undefined) return <div className="quoted muted small">{t('loading')}</div>;
  if (!p) return <div className="quoted muted small">{t('postGone')}</div>;
  return (
    <a className="quoted" href={`#/p/${p.id}`}>
      <div className="row">
        <Avatar profile={p.author} size={20} />
        <strong className="small">{p.author.display_name}</strong>
        <span className="muted small">@{p.author.username} · {t.ago(p.created_at)}</span>
      </div>
      {p.body && <p className="small clamp-4">{p.body}</p>}
      {p.image_url && <img src={p.image_url} alt="" loading="lazy" />}
    </a>
  );
}

// Who reacted, with a tab per reaction.
function ReactionsList({ postId, onClose }) {
  const t = useT();
  const [rows, setRows] = useState(null);
  const [tab, setTab] = useState('all');
  useEffect(() => {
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
            <button key={k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{reactionEmoji(k)} {rows.filter((r) => r.kind === k).length}</button>
          ))}
        </div>
        {!rows && <p className="muted center">{t('loading')}</p>}
        {shown.map((r) => (
          <a key={r.profile_id} className="person" href={`#/u/${encodeURIComponent(r.username)}`} onClick={onClose}>
            <span className="avatar-react">
              <Avatar profile={{ id: r.profile_id, display_name: r.display_name, avatar_url: r.avatar_url }} size={36} />
              <span className="mini-react">{reactionEmoji(r.kind)}</span>
            </span>
            <span className="grow"><strong>{r.display_name}</strong> <NameBadges profile={r} /><span className="muted small"> @{r.username}</span></span>
          </a>
        ))}
      </div>
    </div>
  );
}

function Comments({ postId, postAuthor, onChanged }) {
  const { me, version, can } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);
  const [badges, setBadges] = useState({});
  const [text, setText] = useState('');
  // comments you just wrote: shown at once, faded while saving, with Retry if it failed
  const [pending, setPending] = useState([]);
  const [editing, setEditing] = useState(null);

  const load = useCallback(async () => {
    const cols = 'id, body, created_at, author_id, author:profiles!comments_author_id_fkey(id, username, display_name, avatar_url, is_bot, verified)';
    let { data, error } = await supabase.from('comments').select(`${cols}, edited_at`).eq('post_id', postId).order('created_at', { ascending: true });
    // before database update 008 there is no "edited_at"
    if (error && /edited_at/.test(error.message)) ({ data } = await supabase.from('comments').select(cols).eq('post_id', postId).order('created_at', { ascending: true }));
    const rows = (data || []).filter((c) => c.author);
    setItems(rows);
    setBadges(await fetchBadges(rows.map((c) => c.author_id)));
  }, [postId]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function save(c) {
    setPending((list) => list.map((x) => (x.id === c.id ? { ...x, failed: false } : x)));
    const { error } = await supabase.from('comments').insert({ post_id: postId, author_id: me.id, body: c.body });
    if (error) {
      setPending((list) => list.map((x) => (x.id === c.id ? { ...x, failed: true } : x)));
      return;
    }
    await load();
    setPending((list) => list.filter((x) => x.id !== c.id));
    onChanged();
  }

  async function send(e) {
    e.preventDefault();
    const body = text.trim();
    if (!body) return;
    setText('');
    if (editing) {
      // change it on screen at once; put it back if saving fails
      const before = items;
      const id = editing;
      setEditing(null);
      setItems((list) => list.map((c) => (c.id === id ? { ...c, body, edited_at: new Date().toISOString() } : c)));
      const { data, error } = await supabase.from('comments').update({ body }).eq('id', id).select('id');
      if (error || !data?.length) { setItems(before); showError(error || new Error('not saved'), error ? null : t('needUpdate008')); }
      return;
    }
    const c = { id: `tmp${Date.now()}`, body, created_at: new Date().toISOString(), author_id: me.id, author: me, pending: true };
    setPending((list) => [...list, c]);
    save(c);
  }

  function startEdit(c) {
    setEditing(c.id);
    setText(c.body);
  }

  async function remove(id) {
    if (!(await ask(t('confirmDeleteComment')))) return;
    const c = items?.find((x) => x.id === id);
    const own = c?.author_id === me.id || postAuthor === me.id;
    const before = items;
    setItems((list) => list.filter((x) => x.id !== id));
    const { error } = !own && can('content.remove')
      ? await supabase.rpc('mod_remove_comment', { p_comment: id })
      : await supabase.from('comments').delete().eq('id', id);
    if (error) { setItems(before); return showError(error); }
    onChanged();
  }

  return (
    <div className="comments">
      {items === null && <p className="muted small">{t('loading')}</p>}
      {[...(items || []), ...pending].map((c) => (
        <div key={c.id} className={`comment ${c.pending && !c.failed ? 'is-pending' : ''}`}>
          <ProfileLink profile={c.author}>
            <Avatar profile={c.author} size={28} />
          </ProfileLink>
          <div className="grow">
            <ProfileLink profile={c.author}>
              <strong className="small">{c.author.display_name}</strong>
            </ProfileLink>
            <NameBadges profile={c.author} />
            <BadgeIcons badges={badges[c.author_id]} />
            {!c.failed && <span className="muted small"> · {c.pending ? t('posting') : t.ago(c.created_at)}{c.edited_at ? ` · ${t('edited')}` : ''}</span>}
            <p className="comment-body"><MentionText text={c.body} /></p>
            {c.failed && (
              <p className="comment-failed small">
                <Icon name="info" size={14} /> {t('notPosted')}
                <button type="button" className="link-btn" onClick={() => save(c)}>{t('retry')}</button>
                <button type="button" className="link-btn muted" onClick={() => setPending((l) => l.filter((x) => x.id !== c.id))}>{t('remove')}</button>
              </p>
            )}
            {!c.pending && c.author_id === me.id && (
              <button type="button" className="link-btn muted small comment-edit" onClick={() => startEdit(c)}>{t('edit')}</button>
            )}
          </div>
          {!c.pending && (c.author_id === me.id || postAuthor === me.id || can('content.remove')) && (
            <button className="icon-btn small" aria-label={t('deleteComment')} onClick={() => remove(c.id)}><Icon name="close" size={16} /></button>
          )}
        </div>
      ))}
      {editing && (
        <p className="comment-editing small muted">
          <Icon name="pen" size={14} /> {t('editingComment')}
          <button type="button" className="link-btn" onClick={() => { setEditing(null); setText(''); }}>{t('cancel')}</button>
        </p>
      )}
      <form className="row" onSubmit={send}>
        <MentionInput
          as="input"
          className="grow"
          placeholder={t('writeComment')}
          value={text}
          maxLength={500}
          onChange={(e) => setText(e.target.value)}
        />
        <button className="btn small primary" disabled={!text.trim()}>{editing ? t('save') : t('send')}</button>
      </form>
    </div>
  );
}

// Long posts are cut short with "Show more", like Facebook.
const SHORT = 420;
function PostBody({ text }) {
  const t = useT();
  const [full, setFull] = useState(false);
  const long = text.length > SHORT + 80 || text.split('\n').length > 9;
  if (!long || full) return <p className="post-body"><MentionText text={text} /></p>;
  const cut = text.split('\n').slice(0, 8).join('\n').slice(0, SHORT).replace(/\s+\S*$/, '');
  return (
    <p className="post-body">
      <MentionText text={cut} />… <button type="button" className="link-btn" onClick={() => setFull(true)}>{t('showMore')}</button>
    </p>
  );
}
