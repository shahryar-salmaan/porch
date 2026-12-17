import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges } from '../lib/util.js';
import { Avatar, BadgeIcons, NameBadges, ProfileLink } from './Bits.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { MentionInput, MentionText } from './Mentions.jsx';
import { Icon } from './Icons.jsx';

export default function PostCard({ post, badges, onChanged, startOpen = false, repostedBy = null, canModerate = false }) {
  const { me, can } = useApp();
  const t = useT();
  const [open, setOpen] = useState(startOpen);
  const [menu, setMenu] = useState(false);
  const [busy, setBusy] = useState(false);

  const mine = post.author_id === me.id;
  const liked = post.likes.some((l) => l.user_id === me.id);
  const likeCount = post.likes.length;
  const reposted = (post.reposts || []).some((r) => r.profile_id === me.id);
  const repostCount = (post.reposts || []).length;
  const commentCount = post.comments?.[0]?.count ?? 0;

  async function toggleLike() {
    if (busy) return;
    setBusy(true);
    if (liked) await supabase.from('likes').delete().match({ post_id: post.id, user_id: me.id });
    else await supabase.from('likes').insert({ post_id: post.id, user_id: me.id });
    setBusy(false);
    onChanged();
  }

  async function toggleRepost() {
    if (busy || mine) return;
    setBusy(true);
    const { error } = reposted
      ? await supabase.from('reposts').delete().match({ post_id: post.id, profile_id: me.id })
      : await supabase.from('reposts').insert({ post_id: post.id, profile_id: me.id });
    setBusy(false);
    if (error) return showError(error);
    onChanged();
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
    onChanged();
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
              </div>
              <div className="meta-line muted small">
                <ProfileLink profile={post.author}><span className="handle">@{post.author.username}</span></ProfileLink>
                <span>· {t.ago(post.created_at)} ·</span>
                <span className="aud" title={post.audience === 'friends' ? t('aud_friends') : t('aud_public')}><Icon name={post.audience === 'friends' ? 'friends' : 'globe'} size={13} /></span>
              </div>
            </div>
            <div className="menu-wrap">
              <button className="icon-btn" aria-label={t('postOptions')} onClick={() => setMenu(!menu)}><Icon name="more" size={20} /></button>
              {menu && (
                <div className="menu" onMouseLeave={() => setMenu(false)}>
                  {(mine || can('content.remove') || canModerate) && <button onClick={remove}>{t('deletePost')}</button>}
                  {!mine && <button onClick={report}>{t('reportPost')}</button>}
                  {!mine && <button onClick={block}>{t('blockName', { name: post.author.display_name })}</button>}
                </div>
              )}
            </div>
          </div>
          {post.body && <PostBody text={post.body} />}
          {post.image_url && <img className="post-img" src={post.image_url} alt="" loading="lazy" />}
          <div className="post-actions">
            <button className={`action ${liked ? 'liked' : ''}`} onClick={toggleLike} aria-label={t('like')}>
              <Icon name={liked ? 'heartFilled' : 'heart'} size={20} /> {likeCount > 0 && t.num(likeCount)}
            </button>
            <button className="action" onClick={() => setOpen(!open)} aria-label={t('comments')}><Icon name="comment" size={20} /> {commentCount > 0 && t.num(commentCount)}</button>
            <button
              className={`action ${reposted ? 'reposted' : ''}`}
              onClick={toggleRepost}
              disabled={mine || post.audience === 'friends'}
              title={mine ? t('cantRepostOwn') : post.audience === 'friends' ? t('cantRepostFriends') : reposted ? t('undoRepost') : t('repost')}
            >
              <Icon name="repost" size={20} /> {repostCount > 0 && t.num(repostCount)}
            </button>
          </div>
          {open && <Comments postId={post.id} postAuthor={post.author_id || post.author?.id} onChanged={onChanged} />}
        </div>
      </div>
    </article>
  );
}

function Comments({ postId, postAuthor, onChanged }) {
  const { me, version, can } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);
  const [badges, setBadges] = useState({});
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    const { data } = await supabase
      .from('comments')
      .select('id, body, created_at, author_id, author:profiles!comments_author_id_fkey(id, username, display_name, avatar_url, is_bot, verified)')
      .eq('post_id', postId)
      .order('created_at', { ascending: true });
    const rows = (data || []).filter((c) => c.author);
    setItems(rows);
    setBadges(await fetchBadges(rows.map((c) => c.author_id)));
  }, [postId]);

  useEffect(() => {
    load();
  }, [load, version]);

  async function send(e) {
    e.preventDefault();
    const body = text.trim();
    if (!body || busy) return;
    setBusy(true);
    const { error } = await supabase.from('comments').insert({ post_id: postId, author_id: me.id, body });
    setBusy(false);
    if (error) return showError(error);
    setText('');
    load();
    onChanged();
  }

  async function remove(id) {
    if (!(await ask(t('confirmDeleteComment')))) return;
    const c = items?.find((x) => x.id === id);
    const own = c?.author_id === me.id || postAuthor === me.id;
    const { error } = !own && can('content.remove')
      ? await supabase.rpc('mod_remove_comment', { p_comment: id })
      : await supabase.from('comments').delete().eq('id', id);
    if (error) return showError(error);
    load();
    onChanged();
  }

  return (
    <div className="comments">
      {items === null && <p className="muted small">{t('loading')}</p>}
      {items?.map((c) => (
        <div key={c.id} className="comment">
          <ProfileLink profile={c.author}>
            <Avatar profile={c.author} size={28} />
          </ProfileLink>
          <div className="grow">
            <ProfileLink profile={c.author}>
              <strong className="small">{c.author.display_name}</strong>
            </ProfileLink>
            <NameBadges profile={c.author} />
            <BadgeIcons badges={badges[c.author_id]} />
            <span className="muted small"> · {t.ago(c.created_at)}</span>
            <p className="comment-body"><MentionText text={c.body} /></p>
          </div>
          {(c.author_id === me.id || postAuthor === me.id || can('content.remove')) && (
            <button className="icon-btn small" aria-label={t('deleteComment')} onClick={() => remove(c.id)}><Icon name="close" size={16} /></button>
          )}
        </div>
      ))}
      <form className="row" onSubmit={send}>
        <MentionInput
          as="input"
          className="grow"
          placeholder={t('writeComment')}
          value={text}
          maxLength={500}
          onChange={(e) => setText(e.target.value)}
        />
        <button className="btn small primary" disabled={!text.trim() || busy}>{t('send')}</button>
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
