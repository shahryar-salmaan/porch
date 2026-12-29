import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { Avatar, NameBadges, LoadFailed } from './Bits.jsx';
import { TrendingTags } from './TagPage.jsx';
import { Icon } from './Icons.jsx';

// One search for everything. The database does the searching and only returns
// what you're allowed to see (friends-only posts, private groups, blocks).
const KINDS = ['all', 'posts', 'people', 'pages', 'groups'];
const PAGE = 20;
const HISTORY_KEY = 'porch.searchHistory';

function loadHistory() {
  try { return JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]').slice(0, 10); } catch { return []; }
}
function remember(q) {
  const list = [q, ...loadHistory().filter((x) => x !== q)].slice(0, 10);
  localStorage.setItem(HISTORY_KEY, JSON.stringify(list));
}

export default function Search({ initial = '' }) {
  const t = useT();
  const [q, setQ] = useState(initial);
  const [kind, setKind] = useState('all');
  const [rows, setRows] = useState(null);
  const [more, setMore] = useState(false);
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(null);
  const [attempt, setAttempt] = useState(0);
  const [history, setHistory] = useState(loadHistory);

  useEffect(() => {
    const query = q.trim();
    setFailed(null);
    if (!query) { setRows(null); return; }
    let stale = false;
    const id = setTimeout(async () => {
      setBusy(true);
      const { data, error } = await supabase.rpc('search_all', { p_query: query, p_kind: kind, p_limit: PAGE, p_offset: 0 });
      if (stale) return;
      setBusy(false);
      if (error) { setRows(null); setFailed(error); return; }
      setRows(data || []);
      setMore((data || []).length === PAGE);
    }, 300);
    return () => { stale = true; clearTimeout(id); };
  }, [q, kind, attempt]);

  async function loadMore() {
    setBusy(true);
    const { data, error } = await supabase.rpc('search_all', { p_query: q.trim(), p_kind: kind, p_limit: PAGE, p_offset: rows.length });
    setBusy(false);
    if (error) return showError(error);
    const seen = new Set(rows.map((r) => r.kind + r.id));
    setRows([...rows, ...(data || []).filter((r) => !seen.has(r.kind + r.id))]);
    setMore((data || []).length === PAGE);
  }

  function opened() {
    if (q.trim()) { remember(q.trim()); setHistory(loadHistory()); }
  }

  const link = (r) => {
    const x = r.extra || {};
    if (r.kind === 'person' || r.kind === 'page') return `#/u/${x.username}`;
    if (r.kind === 'group') return `#/g/${x.slug}`;
    return `#/p/${r.id}`;
  };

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
                <button className="btn small ghost" onClick={() => { localStorage.removeItem(HISTORY_KEY); setHistory([]); }}>{t('clear')}</button>
              </div>
              <div className="row wrap">
                {history.map((h) => (
                  <span key={h} className="history-chip">
                    <button className="btn small" onClick={() => setQ(h)}>{h}</button>
                    <button className="icon-btn small" aria-label={t('removeSearch', { q: h })} onClick={() => {
                      const next = history.filter((x) => x !== h);
                      localStorage.setItem(HISTORY_KEY, JSON.stringify(next)); setHistory(next);
                    }}><Icon name="close" size={14} /></button>
                  </span>
                ))}
              </div>
            </>
          )}
        </section>
      )}

      {q.trim() && failed && <LoadFailed error={failed} onRetry={() => setAttempt((n) => n + 1)} />}
      {q.trim() && !failed && rows === null && <p className="muted center">{t('loading')}</p>}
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
          {more && <button className="btn wide" disabled={busy} onClick={loadMore}>{busy ? t('loading') : t('loadMore')}</button>}
        </section>
      )}
    </>
  );
}
