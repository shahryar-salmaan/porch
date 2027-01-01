import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { nameNow } from '../lib/util.js';
import { useT } from '../lib/i18n.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';

const seen = new Map(); // username -> Promise<profile | null>: asked once per person while the page is open
function load(name) {
  if (!seen.has(name)) {
    const get = (n) => supabase.from('profiles').select('id, username, display_name, avatar_url, verified, is_bot, is_page').eq('username', n).maybeSingle();
    seen.set(name, get(name).then(async (r) => { const now = r.data || r.error ? null : await nameNow(name); return now ? get(now) : r; })
      .then(({ data, error }) => { if (error) seen.delete(name); return data || null; }, () => { seen.delete(name); return null; }));
  }
  return seen.get(name);
}

/** A link to someone's profile, shown in a chat as the person. */
export function SharedProfileCard({ name }) {
  const t = useT();
  const [p, setP] = useState(undefined);
  useEffect(() => {
    let alive = true;
    load(name).then((got) => { if (alive) setP(got); });
    return () => { alive = false; };
  }, [name]);
  if (p === null) return <span className="shared-post gone"><Icon name="lock" size={16} /> {t('profileUnavailable')}</span>;
  return (
    <a className="shared-post shared-profile" href={`#/u/${encodeURIComponent(name)}`} onClick={(e) => e.stopPropagation()}>
      <Avatar profile={{ ...(p || { display_name: name }), id: null }} size={46} />
      <span className="grow">
        <strong className="ellipsis">{p?.display_name || name} {p && <NameBadges profile={p} />}</strong>
        <span className="muted small ellipsis">@{name}</span>
        <span className="shared-profile-go">{t(p?.is_page ? 'viewPage' : 'viewProfile')}</span>
      </span>
    </a>
  );
}
