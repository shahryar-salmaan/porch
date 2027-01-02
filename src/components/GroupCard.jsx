import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { groupCardWords, shortGroupWord } from '../lib/groupCard.js';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';

// A link to a group or a group chat in a chat or a post, as a card. The Android app has the same in GroupCard.kt.

const kept = new Map(); // profile and link -> { facts, at }: asked once a minute at most
async function load(key, { type, id }) {
  const { data, error } = type === 'j' ? await supabase.rpc('public_chat_link', { p_code: id }) : await supabase.rpc('public_group', { p_slug: id });
  if (error) return kept.get(key); // a request that failed doesn't mean the link is gone
  const facts = data && (type === 'j' ? { name: data.name, picture: data.avatar_url, members: data.members, approval: data.approval, chat: data.chat || null }
    : { name: data.name, picture: data.cover_url, members: data.members, page: true });
  kept.set(key, { facts: facts || null, at: Date.now() });
  return kept.get(key);
}

export function GroupCard({ group, here = null, post = false, line = false }) {
  const t = useT();
  const { me } = useApp();
  const key = `${me?.id}:${group.type}:${group.id}`;
  const [got, setGot] = useState(() => kept.get(key));
  useEffect(() => {
    let on = true;
    const old = kept.get(key);
    setGot(old);
    if (!old || Date.now() - old.at > 60_000) load(key, group).then((now) => { if (on) setGot(now); }, () => {});
    return () => { on = false; };
  }, [key]);
  const g = got?.facts;
  if (got && !g) return <span className="shared-post gone group-card-gone"><Icon name="link" size={16} /> {t('gc_gone')}</span>;
  const name = g?.name || t('gc_group');
  const [under, go] = g ? groupCardWords(g, t, here) : [t('gc_group'), t('gc_open')];
  return (
    <span className={`group-card ${post ? 'in-post' : ''} ${line ? 'in-line' : ''}`}>
      <span className="group-card-top">
        <Avatar profile={{ display_name: name, avatar_url: g?.picture }} size={line ? 40 : 48} />
        <span className="grow"><strong className="ellipsis">{name}</strong><span className="muted small ellipsis">{under}</span></span>
      </span>
      {go && <a className={`btn small ${g && !g.chat && !g.page ? 'primary' : ''}`} href={g?.chat ? `#/c/${g.chat}` : `#/${group.type}/${group.id}`} onClick={(e) => e.stopPropagation()}>{line ? shortGroupWord(g, t) : go}</a>}
    </span>
  );
}
