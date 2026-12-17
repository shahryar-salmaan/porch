import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges } from '../lib/util.js';
import { Avatar, BadgeIcons, NameBadges, ProfileLink } from './Bits.jsx';

export default function PostCard({ post, badges, onChanged, startOpen = false, repostedBy = null, canModerate = false }) {
  const { me, isAdmin } = useApp();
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
    if (error) return window.alert(error.message);
    onChanged();
  }

  async function remove() {
    setMenu(false);
    if (!window.confirm(t('confirmDeletePost'))) return;
    const { error } = await supabase.from('posts').delete().eq('id', post.id);
    if (error) return window.alert(error.message);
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
    window.alert(error ? error.message : t('reportThanks'));
  }

  async function block() {
    setMenu(false);
    if (!window.confirm(t('confirmBlock', { name: post.author.display_name }))) return;
    const { error } = await supabase.from('blocks').insert({ blocker: me.id, blocked: post.author_id });
    if (error) return window.alert(error.message);
    onChanged();
  }

  return (
    <article className="card post">
      {repostedBy && (
        <div className="repost-line">
          🔁 {repostedBy.id === me.id ? t('youReposted') : t('nameReposted', { name: repostedBy.display_name })}
        </div>
      )}
      <div className="row top">
        <ProfileLink profile={post.author}>
          <Avatar profile={post.author} />
        </ProfileLink>
        <div className="grow">
          <div className="post-head">
            <ProfileLink profile={post.author}>
              <strong>{post.author.display_name}</strong>
            </ProfileLink>
            <NameBadges profile={post.author} />
            <BadgeIcons badges={badges} />
            <span className="muted small">
              @{post.author.username} · {t.ago(post.created_at)} ·{' '}
              <span title={post.audience === 'friends' ? t('aud_friends') : t('aud_public')}>{post.audience === 'friends' ? '👥' : '🌍'}</span>
            </span>
            <div className="menu-wrap">
              <button className="icon-btn" aria-label={t('postOptions')} onClick={() => setMenu(!menu)}>⋯</button>
              {menu && (
                <div className="menu" onMouseLeave={() => setMenu(false)}>
                  {(mine || isAdmin || canModerate) && <button onClick={remove}>{t('deletePost')}</button>}
                  {!mine && <button onClick={report}>{t('reportPost')}</button>}
                  {!mine && <button onClick={block}>{t('blockName', { name: post.author.display_name })}</button>}
                </div>
              )}
            </div>
          </div>
          {post.body && <p className="post-body">{post.body}</p>}
          {post.image_url && <img className="post-img" src={post.image_url} alt="" loading="lazy" />}
          <div className="post-actions">
            <button className={`action ${liked ? 'liked' : ''}`} onClick={toggleLike}>
              {liked ? '❤️' : '🤍'} {t.num(likeCount)}
            </button>
            <button className="action" onClick={() => setOpen(!open)}>💬 {t.num(commentCount)}</button>
            <button
              className={`action ${reposted ? 'reposted' : ''}`}
              onClick={toggleRepost}
              disabled={mine || post.audience === 'friends'}
              title={mine ? t('cantRepostOwn') : post.audience === 'friends' ? t('cantRepostFriends') : reposted ? t('undoRepost') : t('repost')}
            >
              🔁 {t.num(repostCount)}
            </button>
          </div>
          {open && <Comments postId={post.id} onChanged={onChanged} />}
        </div>
      </div>
    </article>
  );
}

function Comments({ postId, onChanged }) {
  const { me, version, isAdmin } = useApp();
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
    if (error) return window.alert(error.message);
    setText('');
    load();
    onChanged();
  }

  async function remove(id) {
    if (!window.confirm(t('confirmDeleteComment'))) return;
    await supabase.from('comments').delete().eq('id', id);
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
            <p className="comment-body">{c.body}</p>
          </div>
          {(c.author_id === me.id || isAdmin) && (
            <button className="icon-btn small" aria-label={t('deleteComment')} onClick={() => remove(c.id)}>✕</button>
          )}
        </div>
      ))}
      <form className="row" onSubmit={send}>
        <input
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
