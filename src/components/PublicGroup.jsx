import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { fastPhoto } from '../lib/photoHost.js';
import { Avatar, LoadFailed } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import './publicPage.css';

// porch.bd/g/name, a group's page for people without an account (database update 195), and porch.bd/j/secret, a group chat's link. It tells what the group is, never who is
// in it or what they write, and making an account here leads straight back to the group.
function given(slug) {
  try {
    const d = JSON.parse(document.getElementById('porch-page').textContent); // put there by api/page.js
    return d.slug === slug ? d.group : undefined;
  } catch { return undefined; }
}

export default function PublicGroup({ slug, chat = false }) {
  const t = useT();
  const [group, setGroup] = useState(() => given(slug));
  const [error, setError] = useState(null);
  const [tries, setTries] = useState(0);
  useEffect(() => {
    if (group !== undefined) return undefined;
    let on = true;
    (chat ? supabase.rpc('public_chat_link', { p_code: slug }) : supabase.rpc('public_group', { p_slug: slug })).then(({ data, error: failed }) => {
      if (!on) return;
      if (failed) setError(failed); else setGroup(data || null);
    });
    return () => { on = false; };
  }, [slug, chat, group, tries]);

  if (error) return <div className="center-page"><LoadFailed error={error} onRetry={() => { setError(null); setTries(tries + 1); }} /></div>;
  if (group === undefined) return <div className="center-page muted">{t('loading')}</div>;
  const to = group ? `${chat ? 'j' : 'g'}:${slug}` : '';
  return (
    <div className="center-page">
      <div className="card narrow center pub-none pub-group">
        {chat && group ? <Avatar profile={{ display_name: group.name, avatar_url: group.avatar_url && fastPhoto(group.avatar_url) }} size={88} /> : group?.cover_url ? <img className="cover" src={fastPhoto(group.cover_url)} alt="" /> : group ? <span className="sign"><Icon name="friends" size={40} /></span> : <img src="/icon.svg" alt="" width="56" height="56" />}
        <h2>{group ? group.name : t('pub_noGroup')}</h2>
        {group && <p className="muted group-meta">{chat ? t('join_chat') : <><Icon name={group.private ? 'lock' : 'globe'} size={14} /> {t(group.private ? 'privateGroup' : 'publicGroup')}</>} · {t('membersCount', { n: group.members })}</p>}
        {group?.description && <p className="about">{group.description}</p>}
        <p className="muted small">{t(group ? group.private || group.approval ? 'pub_groupAsk' : 'pub_groupHint' : chat ? 'join_gone' : 'pub_noGroupHint')}</p>
        <a className="btn primary wide" href={group ? `/#/join/${to}` : '/#/join/'}>{t(group ? 'pub_groupJoin' : 'pub_joinPlain')}</a>
        <a className="btn wide" href={group ? `/#/signin/${to}` : '/#/'}>{t('pub_haveAccount')}</a>
        <p className="muted small"><a href="/#/download">{t('getAndroidApp')}</a> · <a href="/#/terms">{t('termsTitle')}</a> · <a href="/#/privacy">{t('privacyTitle')}</a></p>
      </div>
    </div>
  );
}
