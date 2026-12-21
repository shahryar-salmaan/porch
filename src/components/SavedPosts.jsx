import { useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';

const PAGE_SIZE = 20;
const isUnavailable = (error) => ['42P01', 'PGRST205', 'PGRST200'].includes(error?.code);

function toggleSave(profileId, postId, remove) {
  return remove
    ? supabase.from('saved_posts').delete().eq('profile_id', profileId).eq('post_id', postId)
    : supabase.from('saved_posts').upsert({ profile_id: profileId, post_id: postId }, {
      onConflict: 'profile_id,post_id', ignoreDuplicates: true,
    });
}

// Only look up saved state when the post menu is opened, not for every feed card.
export function SavePostMenuItem({ profileId, postId }) {
  const t = useT();
  const [saved, setSaved] = useState(null);
  const [error, setError] = useState(null);
  const [retry, setRetry] = useState(0);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    const request = new AbortController();
    setError(null);
    supabase.from('saved_posts').select('id').eq('profile_id', profileId).eq('post_id', postId)
      .maybeSingle().abortSignal(request.signal).then(({ data, error }) => {
        if (request.signal.aborted) return;
        if (error) setError(error);
        else setSaved(Boolean(data));
      });
    return () => request.abort();
  }, [profileId, postId, retry]);

  if (isUnavailable(error)) return null;
  if (error) return <button type="button" onClick={() => setRetry((n) => n + 1)}><Icon name="bookmark" size={18} /> {t('tryAgain')}</button>;
  async function toggle() {
    setBusy(true);
    const { error } = await toggleSave(profileId, postId, saved);
    setBusy(false);
    if (error) return showError(error);
    setSaved(!saved);
    toast(t(saved ? 'postUnsaved' : 'postSaved'));
  }
  return (
    <button type="button" disabled={busy || saved === null} onClick={toggle}>
      <Icon name="bookmark" size={18} /> {t(saved === null ? 'loading' : saved ? 'removeSavedPost' : 'savePost')}
    </button>
  );
}

export default function SavedPosts() {
  const { me } = useApp();
  const t = useT();
  const [rows, setRows] = useState(null);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [more, setMore] = useState(false);
  const [removing, setRemoving] = useState(null);
  const request = useRef(null);
  const removed = useRef(new Set());

  async function load(before = null) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setBusy(true);
    setError(null);
    // One request per page. The inner joins honor ordinary post and author visibility.
    let query = supabase.from('saved_posts').select(
      'id, post_id, post:posts!inner(id, body, image_url, created_at, author:profiles!posts_author_id_fkey!inner(display_name, avatar_url))'
    ).eq('profile_id', me.id).order('id', { ascending: false }).limit(PAGE_SIZE + 1);
    if (before !== null) query = query.lt('id', before);
    const result = await query.abortSignal(controller.signal);
    if (controller.signal.aborted) return;
    request.current = null;
    setBusy(false);
    if (result.error) return setError(result.error);
    const page = (result.data || []);
    const visible = page.slice(0, PAGE_SIZE).filter((entry) => !removed.current.has(entry.id));
    setMore(page.length > PAGE_SIZE);
    setRows((old) => before === null ? visible : [...old, ...visible]);
    cursor.current = page[Math.min(page.length, PAGE_SIZE) - 1]?.id ?? null;
  }

  const cursor = useRef(null);
  useEffect(() => {
    load();
    return () => {
      request.current?.abort();
      request.current = null;
    };
  }, [me.id]);

  async function remove(entry) {
    if (removing !== null) return;
    setRemoving(entry.id);
    const { error } = await toggleSave(me.id, entry.post_id, true);
    setRemoving(null);
    if (error) return showError(error);
    removed.current.add(entry.id);
    setRows((old) => old?.filter((row) => row.id !== entry.id));
    toast(t('postUnsaved'));
  }

  return (
    <>
      <h1 className="page-title">{t('savedPosts')}</h1>
      <p className="small muted">{t('savedPostsHelp')}</p>
      {rows === null && !error && <p role="status" className="muted">{t('loading')}</p>}
      {error && <p role="alert" className="error">{t('savedPostsUnavailable')}</p>}
      {!error && rows?.length === 0 && !more && <p className="muted center empty">{t('savedPostsEmpty')}</p>}
      {rows?.map((entry) => {
        const { post } = entry;
        return (
          <article key={entry.id} className="card">
            <div className="row between wrap">
              <strong>{post.author.display_name}</strong>
              <span className="small muted">{t.ago(post.created_at)}</span>
            </div>
            <p style={{ overflowWrap: 'anywhere', whiteSpace: 'pre-wrap' }}>{post.body || t('photo')}</p>
            <div className="row wrap">
              <a className="btn small" href={`#/p/${post.id}`}>{t('openPost')}</a>
              <button type="button" className="btn small" disabled={removing !== null} onClick={() => remove(entry)}>
                {t('removeSavedPost')}
              </button>
            </div>
          </article>
        );
      })}
      {(more || (error && !isUnavailable(error))) && (
        <button type="button" className="btn wide" disabled={busy} onClick={() => load(rows === null ? null : cursor.current)}>
          {t(busy ? 'loading' : error ? 'tryAgain' : 'loadMore')}
        </button>
      )}
    </>
  );
}
