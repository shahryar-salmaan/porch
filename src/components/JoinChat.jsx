import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { chatLink } from '../lib/publicPage.js';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { Avatar, LoadFailed } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import ListLoading from './ListLoading.jsx';

// The secret link of a group chat (database update 195): what opens when somebody signed in follows one, and its part of the
// group's info. The Android app has the same in GroupLink.kt.

export default function JoinChat({ code }) {
  const t = useT();
  const [group, setGroup] = useState(undefined);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const [asked, setAsked] = useState(false);
  const [tries, setTries] = useState(0);
  useEffect(() => {
    let on = true;
    supabase.rpc('public_chat_link', { p_code: code }).then(({ data, error: failed }) => { if (on) { setError(failed); if (!failed) setGroup(data || null); } });
    return () => { on = false; };
  }, [code, tries]);
  async function join() {
    setBusy(true);
    const { data, error: failed } = await supabase.rpc('join_group_link', { p_code: code });
    setBusy(false);
    if (failed) return showError(failed);
    if (data.state === 'in') window.location.replace(`#/c/${data.chat}`); else setAsked(true);
  }
  if (error) return <LoadFailed error={error} onRetry={() => setTries(tries + 1)} />;
  if (group === undefined) return <ListLoading />;
  return (
    <div className="card center join-chat">
      {group ? <Avatar profile={{ display_name: group.name, avatar_url: group.avatar_url }} size={88} /> : <Icon name="link" size={40} />}
      <h2>{group ? group.name : t('pub_noGroup')}</h2>
      {group && <p className="muted">{t('join_chat')} · {t('membersCount', { n: group.members })}</p>}
      <p className="muted small">{t(!group ? 'join_gone' : asked ? 'join_asked' : group.chat ? 'join_in' : group.approval ? 'join_asks' : 'join_hint')}</p>
      {group?.chat ? <a className="btn primary wide" href={`#/c/${group.chat}`}>{t('join_open')}</a>
        : group && !asked ? <button type="button" className="btn primary wide" disabled={busy} onClick={join}>{t(group.approval ? 'askToJoin' : 'join_go')}</button>
        : <a className="btn wide" href="#/chats">{t('join_back')}</a>}
    </div>
  );
}

/** In the group's info: everyone in it can share the link, an admin can stop it. */
export function GroupLinkRow({ chat, name, admin }) {
  const t = useT();
  const [code, setCode] = useState(undefined); // '' none yet, null stopped by an admin
  useEffect(() => {
    let on = true;
    supabase.rpc('group_link', { p_chat: chat }).then(({ data, error }) => { if (on && !error) setCode(data); });
    return () => { on = false; };
  }, [chat]);
  if (code === undefined || (code === null && !admin)) return null;
  async function share() {
    const { data, error } = await supabase.rpc('make_group_link', { p_chat: chat });
    if (error) return showError(error);
    setCode(data);
    const url = chatLink(data);
    try {
      if (navigator.share) await navigator.share({ title: name, url });
      else { await navigator.clipboard.writeText(url); toast(t('linkCopied')); }
    } catch (e) { if (e?.name !== 'AbortError') toast(url); }
  }
  async function stop() {
    if (!(await ask(t('link_stopAsk'), { confirm: t('link_stop') }))) return;
    const { error } = await supabase.rpc('stop_group_link', { p_chat: chat });
    if (error) return showError(error);
    setCode(null); toast(t('link_stopped'));
  }
  return (
    <div className="group-link">
      <button type="button" className="btn small" onClick={share}><Icon name="link" size={16} /> {t('groupShare')}</button>
      {admin && code && <button type="button" className="link-btn danger" onClick={stop}>{t('link_stop')}</button>}
      <small className="muted">{t('link_hint')}</small>
    </div>
  );
}
