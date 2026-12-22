import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { friendlyError } from '../lib/util.js';
import { Icon } from './Icons.jsx';
import { PostList } from './Feed.jsx';

// Your saved posts (#/saved), newest save first. Only you can see them.
// Collections (database update 090) sort them: "Recipes", "Jobs"…
export default function SavedPage() {
  const t = useT();
  const [collection, setCollection] = useState(null);
  const [collections, setCollections] = useState([]);
  // Before update 090 there are no collections: the page then just lists every saved post.
  const refresh = useCallback(async () => {
    const { data, error } = await supabase.rpc('saved_collections');
    if (!error) setCollections(data || []);
  }, []);
  useEffect(() => { refresh(); }, [refresh]);
  return (
    <>
      <section className="card">
        <h2>{t('savedPosts')}</h2>
        <p className="muted small">{t('savedPostsHelp')}</p>
        {(collections.length > 0 || collection) && (
          <div className="comment-order saved-collections" role="group" aria-label={t('collections')}>
            <button type="button" className={collection ? '' : 'on'} aria-pressed={!collection} onClick={() => setCollection(null)}>{t('allSaved')}</button>
            {collections.map((c) => (
              <button type="button" key={c.name} className={collection === c.name ? 'on' : ''} aria-pressed={collection === c.name}
                onClick={() => setCollection(c.name)}>{c.name} · {t.num(c.posts)}</button>
            ))}
          </div>
        )}
      </section>
      <PostList key={collection ? `c:${collection}` : 'all'} saved collection={collection} onSavedChange={refresh} />
    </>
  );
}

// Put a saved post in a collection: pick one you have, or name a new one.
export function CollectionSheet({ postId, current, onClose, onMoved }) {
  const { me } = useApp();
  const t = useT();
  const [list, setList] = useState([]);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  useEffect(() => {
    let alive = true;
    supabase.rpc('saved_collections').then(({ data, error: err }) => {
      if (!alive) return;
      if (err) setError(friendlyError(err)); else setList(data || []);
    });
    return () => { alive = false; };
  }, []);

  async function move(to) {
    if (busy) return;
    setBusy(true);
    const { error: err } = await supabase.from('post_bookmarks').update({ collection: to }).match({ profile_id: me.id, post_id: postId });
    setBusy(false);
    if (err) return showError(err);
    toast(to ? t('addedToCollection', { name: to }) : t('removedFromCollection'));
    onMoved(to);
    onClose();
  }

  return (
    <div className="modal-backdrop" onClick={onClose}>
      <div className="modal card" role="dialog" aria-modal="true" aria-label={t('addToCollection')} onClick={(e) => e.stopPropagation()}
        onKeyDown={(e) => { if (e.key === 'Escape') onClose(); }}>
        <h3>{t('addToCollection')}</h3>
        {error && <p className="error" role="alert">{error}</p>}
        <div className="collection-list">
          {list.map((c) => (
            <button type="button" key={c.name} className="btn" disabled={busy || c.name === current} onClick={() => move(c.name)}>
              <Icon name={c.name === current ? 'check' : 'bookmark'} size={18} /> <span className="grow">{c.name}</span> <span className="muted small">{t.num(c.posts)}</span>
            </button>
          ))}
        </div>
        <form className="row gap" onSubmit={(e) => { e.preventDefault(); if (name.trim()) move(name.trim()); }}>
          <input className="grow" autoFocus maxLength={40} value={name} onChange={(e) => setName(e.target.value)}
            placeholder={t('newCollection')} aria-label={t('newCollection')} />
          <button className="btn primary" disabled={busy || !name.trim()}>{t('save')}</button>
        </form>
        <div className="row end gap" style={{ marginTop: 12 }}>
          {current && <button type="button" className="btn" disabled={busy} onClick={() => move(null)}>{t('removeFromCollection')}</button>}
          <button type="button" className="btn" onClick={onClose}>{t('cancel')}</button>
        </div>
      </div>
    </div>
  );
}
