import { useCallback, useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { MentionInput } from './Mentions.jsx';
import { Icon } from './Icons.jsx';
import { POST_MAX } from '../config.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { fetchBadges, friendlyError, uploadPhoto } from '../lib/util.js';
import { Avatar } from './Bits.jsx';
import PostCard from './PostCard.jsx';
import StoriesRow from './Stories.jsx';

export default function Feed() {
  const t = useT();
  const [filter, setFilter] = useState('everyone'); // everyone (shown as "For You") | following | friends
  return (
    <>
      <StoriesRow />
      <Composer />
      <div className="segmented">
        <button className={filter === 'everyone' ? 'on' : ''} onClick={() => setFilter('everyone')}>{t('everyone')}</button>
        <button className={filter === 'following' ? 'on' : ''} onClick={() => setFilter('following')}>{t('followingTab')}</button>
        <button className={filter === 'friends' ? 'on' : ''} onClick={() => setFilter('friends')}>{t('friends')}</button>
      </div>
      <PostList friendsOnly={filter === 'friends'} followingOnly={filter === 'following'} />
    </>
  );
}

export function Composer({ communityId = null }) {
  const { me } = useApp();
  const t = useT();
  const [text, setText] = useState('');
  const [audience, setAudience] = useState('public');
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const fileInput = useRef(null);

  useEffect(() => {
    if (!file) return setPreview(null);
    const url = URL.createObjectURL(file);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [file]);

  const left = POST_MAX - text.length;
  const canPost = !busy && left >= 0 && (text.trim().length > 0 || file);

  async function post() {
    setBusy(true);
    setError('');
    try {
      const image_url = file ? await uploadPhoto(me.id, file) : null;
      const { error: err } = await supabase.from('posts').insert({ author_id: me.id, body: text.trim(), image_url, audience: communityId || me.is_page ? 'public' : audience, community_id: communityId });
      if (err) throw err;
      setText('');
      setFile(null);
      if (fileInput.current) fileInput.current.value = '';
    } catch (err) {
      console.error(err); setError(friendlyError(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="card composer">
      <div className="row top">
        <Avatar profile={me} />
        <MentionInput
          placeholder={t('whatsHappening', { name: me.display_name.split(' ')[0] })}
          value={text}
          onChange={(e) => setText(e.target.value)}
          rows={3}
        />
      </div>
      {preview && (
        <div className="preview">
          <img src={preview} alt="" />
          <button className="btn small" onClick={() => setFile(null)}>{t('removePhoto')}</button>
        </div>
      )}
      {error && <p className="error">{error}</p>}
      <div className="row between">
        <label className="icon-btn photo-btn" title={t('photo')} aria-label={t('photo')}>
          <Icon name="image" size={22} />
          <input
            ref={fileInput}
            type="file"
            accept="image/*"
            hidden
            onChange={(e) => setFile(e.target.files?.[0] || null)}
          />
        </label>
        <div className="row">
          {!communityId && !me.is_page && <select className="audience" value={audience} onChange={(e) => setAudience(e.target.value)} aria-label={t('whoCanSee')}>
            <option value="public">{t('aud_public')}</option>
            <option value="friends">{t('aud_friends')}</option>
          </select>}
          <span className={`counter ${left < 0 ? 'over' : left < 20 ? 'near' : ''}`}>{t.num(left)}</span>
          <button className="btn primary" disabled={!canPost} onClick={post}>
            {busy ? t('posting') : t('post')}
          </button>
        </div>
      </div>
    </div>
  );
}

const POST_FIELDS =
  'id, body, audience, image_url, created_at, author_id, author:profiles!posts_author_id_fkey(id, username, display_name, avatar_url, is_bot, verified), likes(user_id), reposts(profile_id), comments(count)';

// Shared by the feed, profile and single-post pages.
// On a profile, the person's reposts are mixed in, newest first.
export function PostList({ authorId = null, friendsOnly = false, followingOnly = false, postId = null, communityId = null, canModerate = false }) {
  const { me, rel, version } = useApp();
  const t = useT();
  const [items, setItems] = useState(null);
  const [badges, setBadges] = useState({});
  const [error, setError] = useState('');

  const friendKey = [...rel.friends].sort().join(',');

  const load = useCallback(async () => {
    let q = supabase.from('posts').select(POST_FIELDS).order('created_at', { ascending: false }).limit(50);
    if (authorId) q = q.eq('author_id', authorId);
    if (postId) q = q.eq('id', postId);
    // Group posts show only inside their group.
    if (communityId) q = q.eq('community_id', communityId);
    else if (!postId) q = q.is('community_id', null);
    if (friendsOnly) q = q.in('author_id', [me.id, ...(friendKey ? friendKey.split(',') : [])]);
    if (followingOnly) {
      const { data: f } = await supabase.from('follows').select('followee').eq('follower', me.id);
      // people you follow, plus your friends (friends aren't auto-followed)
      q = q.in('author_id', [me.id, ...(f || []).map((x) => x.followee), ...(friendKey ? friendKey.split(',') : [])]);
    }

    const reposts = authorId
      ? supabase
          .from('reposts')
          .select(`created_at, reposter:profiles!reposts_profile_id_fkey(id, username, display_name), post:posts!reposts_post_id_fkey(${POST_FIELDS})`)
          .eq('profile_id', authorId)
          .order('created_at', { ascending: false })
          .limit(50)
      : Promise.resolve({ data: [] });

    const [{ data, error: err }, { data: reposted }] = await Promise.all([q, reposts]);
    if (err) { console.error(err); return setError(friendlyError(err)); }

    const list = (data || [])
      .filter((p) => p.author)
      .map((p) => ({ key: `p${p.id}`, post: p, at: p.created_at, repostedBy: null }));
    for (const r of reposted || []) {
      if (r.post?.author) list.push({ key: `r${r.post.id}`, post: r.post, at: r.created_at, repostedBy: r.reposter });
    }
    list.sort((a, b) => b.at.localeCompare(a.at));
    setItems(list);
    setBadges(await fetchBadges(list.map((i) => i.post.author_id)));
  }, [authorId, friendsOnly, followingOnly, postId, communityId, friendKey, me.id]);

  useEffect(() => {
    load();
  }, [load, version]);

  if (error) return <p className="error">{error}</p>;
  if (!items) return <p className="muted center">{t('loadingPosts')}</p>;
  if (items.length === 0) {
    return (
      <p className="muted center empty">
        {postId ? t('postGone') : friendsOnly ? t('noFriendPosts') : followingOnly ? t('noFollowingPosts') : t('noPosts')}
      </p>
    );
  }
  return items.map((i) => (
    <PostCard
      key={i.key}
      post={i.post}
      repostedBy={i.repostedBy}
      badges={badges[i.post.author_id]}
      onChanged={load}
      startOpen={Boolean(postId)}
      canModerate={canModerate}
    />
  ));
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
