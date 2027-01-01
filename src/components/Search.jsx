import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { historyKey, readHistory, saveHistory, searchPager } from '../lib/searchState.js';
import { Avatar, NameBadges, LoadFailed } from './Bits.jsx';
import { TrendingTags } from './TagPage.jsx';
import { Icon } from './Icons.jsx';

// One search for everything. The database does the searching and only returns
// what you're allowed to see (friends-only posts, private groups, blocks).
const KINDS = ['all', 'posts', 'people', 'pages', 'groups'];

export default function Search({ initial = '' }) {
  const { me } = useApp();
  const storage = historyKey(me.id, viewAs);
  return <ProfileSearch key={JSON.stringify([storage, initial])} initial={initial} storage={storage} />;
}

function ProfileSearch({ initial, storage }) {
  const t = useT();
  const [q, setQ] = useState(initial);
  const [kind, setKind] = useState('all');
  const [history, setHistory] = useState(() => readHistory(storage));
  const query = q.trim();
  function opened() {
    if (query) setHistory(saveHistory(storage, [query, ...history]));
  }

  return (
    <>
      <section className="card">
        <form className="search-arrive" onSubmit={(e) => { e.preventDefault(); opened(); }}>
          <input type="search" autoFocus value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('searchPlaceholder')} aria-label={t('search')} maxLength={80} />
        </form>
        <div className="row chip-row">
          {KINDS.map((k) => (
            <button key={k} className={`btn small ${kind === k ? 'primary' : ''}`} onClick={() => setKind(k)}>{t(`sk_${k}`)}</button>
          ))}
        </div>
      </section>

      {!q.trim() && <TrendingTags />}
      {/^#[^\s#]+$/u.test(q.trim()) && (
        <a className="card search-row" href={`#/tag/${encodeURIComponent(q.trim().slice(1).toLowerCase())}`} onClick={opened}>
          <strong>{q.trim()}</strong> <span className="muted small">{t('seeTaggedPosts')}</span>
        </a>
      )}
      {!q.trim() && (
        <section className="card">
          {history.length === 0 ? (
            <p className="muted small">{t('searchHelp')}</p>
          ) : (
            <>
              <div className="row between">
                <h3>{t('recentSearches')}</h3>
                <button className="btn small ghost" onClick={() => { setHistory(saveHistory(storage, [])); }}>{t('clear')}</button>
              </div>
              <div className="row wrap">
                {history.map((h) => (
                  <span key={h} className="history-chip">
                    <button className="btn small" onClick={() => setQ(h)}>{h}</button>
                    <button className="icon-btn small" aria-label={t('removeSearch', { q: h })} onClick={() => {
                      const next = history.filter((x) => x !== h);
                      setHistory(saveHistory(storage, next));
                    }}><Icon name="close" size={14} /></button>
                  </span>
                ))}
              </div>
            </>
          )}
        </section>
      )}

      {query && <Results key={JSON.stringify([query, kind])} query={query} kind={kind} opened={opened} />}
    </>
  );
}

function Results({ query, kind, opened }) {
  const t = useT();
  const [{ rows, more, busy, error }, setPage] = useState({ rows: null });
  const [pager] = useState(() => searchPager((offset, limit, signal) =>
    supabase.rpc('search_all', { p_query: query, p_kind: kind, p_limit: limit, p_offset: offset }).abortSignal(signal),
  setPage));
  useEffect(() => {
    const id = setTimeout(pager.load, 300);
    return () => { clearTimeout(id); pager.cancel(); };
  }, [pager]);

  const link = (r) => {
    const x = r.extra || {};
    if (r.kind === 'person' || r.kind === 'page') return `#/u/${x.username}`;
    if (r.kind === 'group') return `#/g/${x.slug}`;
    return `#/p/${r.id}`;
  };

  if (!rows) return error ? <LoadFailed error={error} onRetry={pager.load} /> : <p className="muted center">{t('loading')}</p>;
  return (
    <>
      {rows?.length === 0 && !busy && <p className="muted center">{t('noResults')}</p>}
      {rows?.length > 0 && (
        <section className="card search-results">
          {rows.map((r) => (
            <a key={r.kind + r.id} href={link(r)} className="search-row" onClick={opened}>
              {r.kind === 'post'
                ? <Avatar profile={{ id: r.extra?.author_id, display_name: r.title, avatar_url: r.extra?.avatar_url }} size={40} />
                : <Avatar profile={{ display_name: r.title, avatar_url: r.image_url }} size={40} />}
              <div className="grow">
                <div className="ellipsis">
                  <strong>{r.title}</strong> <NameBadges profile={{ verified: r.verified, is_bot: r.extra?.is_bot }} />
                  <span className="muted small"> {r.kind === 'group' ? (r.subtitle === 'private' ? t('privateGroup') : t('publicGroup')) : r.subtitle}</span>
                </div>
                {r.kind === 'group' && <div className="muted small">{t('membersCount', { n: r.extra?.members ?? 0 })}</div>}
                {r.body && <div className="small clamp-2">{r.body}</div>}
                {r.kind === 'post' && r.created_at && <div className="muted small">{t.ago(r.created_at)}</div>}
              </div>
              <span className="kind-tag">{t(`sr_${r.kind}`)}</span>
            </a>
          ))}
          {error ? <LoadFailed error={error} onRetry={pager.load} /> : more && <button className="btn wide" disabled={busy} onClick={pager.load}>{busy ? t('loading') : t('loadMore')}</button>}
        </section>
      )}
    </>
  );
}
