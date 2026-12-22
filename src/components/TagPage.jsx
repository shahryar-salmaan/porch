import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { PostList } from './Feed.jsx';

// Every post with one hashtag that you may see, newest first (#/tag/dhaka).
export default function TagPage({ tag }) {
  const t = useT();
  const clean = String(tag || '').replace(/^#/, '').toLowerCase();
  return (
    <>
      <section className="card">
        <h2 className="tag-title">#{clean}</h2>
        <p className="muted small">{t('tagPageSub')}</p>
      </section>
      <PostList key={clean} tag={clean} />
    </>
  );
}

// The tags most people used this week, for the Search page.
export function TrendingTags() {
  const t = useT();
  const [tags, setTags] = useState(null);
  useEffect(() => {
    let alive = true;
    supabase.rpc('trending_tags', { p_days: 7, p_limit: 12 }).then(({ data, error }) => {
      if (alive) setTags(error ? [] : data || []);
    });
    return () => { alive = false; };
  }, []);
  if (!tags?.length) return null;
  return (
    <section className="card">
      <h3>{t('trending')}</h3>
      <div className="row wrap">
        {tags.map((x) => (
          <a key={x.tag} className="btn small" href={`#/tag/${encodeURIComponent(x.tag)}`}>
            #{x.tag} <span className="muted small">{t('tagPeople', { n: x.people })}</span>
          </a>
        ))}
      </div>
    </section>
  );
}
